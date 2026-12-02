import os

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, event, inspect, text
from sqlalchemy.engine import make_url
from sqlalchemy.orm import Session

from app.database import Base, get_db
from app.main import create_app
from app.migrations import add_user_profile_fields, remove_session_expiry
from app.models import AuthSession, User
from app.security import hash_token


@pytest.fixture(params=["sqlite", "postgresql"])
def legacy_database(request, tmp_path):
    if request.param == "sqlite":
        engine = create_engine(f"sqlite:///{tmp_path / 'legacy.db'}")
    else:
        url = os.getenv("RESILIA_TEST_DATABASE_URL")
        if not url:
            pytest.skip("RESILIA_TEST_DATABASE_URL no está configurada")
        if not (make_url(url).database or "").startswith("resilia_test_"):
            pytest.fail("Usar una base exclusiva de prueba con prefijo resilia_test_")
        engine = create_engine(url)
    Base.metadata.create_all(engine)
    with engine.begin() as connection:
        connection.execute(text("ALTER TABLE auth_sessions ADD COLUMN expires_at INTEGER NOT NULL DEFAULT 0"))
    with Session(engine) as db:
        user = User(username="cuenta-migracion", password_hash="no-se-utiliza-en-esta-prueba")
        db.add(user)
        db.flush()
        db.add(AuthSession(token_hash=hash_token("token-legacy"), user_id=user.id))
        db.commit()
    try:
        yield engine
    finally:
        Base.metadata.drop_all(engine)
        engine.dispose()


def test_migration_retains_expired_token_and_is_repeatable(legacy_database):
    engine = legacy_database

    remove_session_expiry(engine)
    remove_session_expiry(engine)

    assert "expires_at" not in {column["name"] for column in inspect(engine).get_columns("auth_sessions")}
    with Session(engine) as db:
        assert db.get(AuthSession, hash_token("token-legacy")) is not None
    app = create_app(init_database=False)

    def test_db():
        with Session(engine) as db:
            yield db

    app.dependency_overrides[get_db] = test_db
    with TestClient(app) as client:
        assert client.get("/v1/auth/me", headers={"Authorization": "Bearer token-legacy"}).status_code == 200


def test_new_session_can_be_stored_after_migration(legacy_database):
    engine = legacy_database
    remove_session_expiry(engine)

    with Session(engine) as db:
        old = db.get(AuthSession, hash_token("token-legacy"))
        db.add(AuthSession(token_hash=hash_token("token-nuevo"), user_id=old.user_id))
        db.commit()
    with Session(engine) as db:
        assert db.get(AuthSession, hash_token("token-nuevo")) is not None


def test_current_profile_schema_does_not_take_an_exclusive_lock(legacy_database):
    statements = []

    def record(connection, cursor, statement, parameters, context, executemany):
        statements.append(statement)

    event.listen(legacy_database, "before_cursor_execute", record)
    try:
        add_user_profile_fields(legacy_database)
    finally:
        event.remove(legacy_database, "before_cursor_execute", record)
    assert not any("LOCK TABLE users" in statement for statement in statements)


def test_profile_migration_keeps_legacy_account_and_session(legacy_database):
    engine = legacy_database
    with engine.begin() as connection:
        connection.execute(text("DROP INDEX ix_users_public_identifier"))
        for column in ("public_identifier", "display_name", "phone"):
            connection.execute(text(f"ALTER TABLE users DROP COLUMN {column}"))
    remove_session_expiry(engine)
    add_user_profile_fields(engine)
    add_user_profile_fields(engine)
    with Session(engine) as db:
        old_account_id = db.get(AuthSession, hash_token("token-legacy")).user_id
        assert db.get(User, old_account_id).public_identifier is None
    app = create_app(init_database=False)

    def test_db():
        with Session(engine) as db:
            yield db

    app.dependency_overrides[get_db] = test_db
    headers = {"Authorization": "Bearer token-legacy"}
    with TestClient(app) as client:
        response = client.get("/v1/auth/me", headers=headers)
        assert response.status_code == 200
        profile = response.json()
        assert profile["id"] == old_account_id
        assert profile["public_identifier"].startswith("RSL-")
        assert client.get("/v1/auth/me", headers=headers).json() == profile
