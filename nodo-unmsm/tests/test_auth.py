import time

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker

from app.database import Base, get_db
from app.main import create_app
from app.models import AuthSession, User
from app.security import hash_password, hash_token


@pytest.fixture
def setup(tmp_path):
    engine = create_engine(
        f"sqlite:///{tmp_path / 'auth.db'}",
        connect_args={"check_same_thread": False},
    )
    Base.metadata.create_all(engine)
    local_session = sessionmaker(bind=engine, expire_on_commit=False)

    with local_session() as db:
        db.add(User(
            username="usuario@unmsm.edu.pe",
            password_hash=hash_password("clave-segura-de-prueba"),
            role="UNIVERSITY_USER",
        ))
        db.add(User(
            username="inactivo",
            password_hash=hash_password("clave-segura-de-prueba"),
            is_active=False,
        ))
        db.commit()

    app = create_app(init_database=False)

    def override_db():
        with local_session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    with TestClient(app) as client:
        yield client, local_session
    engine.dispose()


def test_login_me_and_logout(setup):
    client, local_session = setup
    response = client.post("/v1/auth/login", json={
        "username": "  USUARIO@UNMSM.EDU.PE ",
        "password": "clave-segura-de-prueba",
    })
    assert response.status_code == 200
    token = response.json()["access_token"]
    assert response.json()["user"]["role"] == "UNIVERSITY_USER"
    with local_session() as db:
        assert db.get(AuthSession, hash_token(token)) is not None

    headers = {"Authorization": f"Bearer {token}"}
    assert client.get("/v1/auth/me", headers=headers).json()["username"] == "usuario@unmsm.edu.pe"
    assert client.post("/v1/auth/logout", headers=headers).status_code == 204
    assert client.get("/v1/auth/me", headers=headers).status_code == 401


def test_invalid_and_inactive_accounts_have_same_response(setup):
    client, _ = setup
    responses = [
        client.post("/v1/auth/login", json={"username": name, "password": "incorrecta"})
        for name in ("usuario@unmsm.edu.pe", "desconocido", "inactivo")
    ]
    assert all(response.status_code == 401 for response in responses)
    assert len({response.json()["detail"] for response in responses}) == 1


def test_rate_limit_and_expired_token(setup):
    client, local_session = setup
    for _ in range(5):
        assert client.post("/v1/auth/login", json={
            "username": "desconocido",
            "password": "incorrecta",
        }).status_code == 401
    assert client.post("/v1/auth/login", json={
        "username": "desconocido",
        "password": "incorrecta",
    }).status_code == 429

    response = client.post("/v1/auth/login", json={
        "username": "usuario@unmsm.edu.pe",
        "password": "clave-segura-de-prueba",
    })
    token = response.json()["access_token"]
    with local_session() as db:
        auth_session = db.get(AuthSession, hash_token(token))
        auth_session.expires_at = int(time.time()) - 1
        db.commit()
    assert client.get("/v1/auth/me", headers={"Authorization": f"Bearer {token}"}).status_code == 401
