import time
import re

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker

from app.database import Base, get_db
from app.main import create_app
from app.models import AuthSession, User
from app.security import bluetooth_upload_key, hash_password, hash_token
from app.revoke_sessions import revoke_user_sessions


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


def test_bluetooth_grant_only_allows_upload_and_ends_with_session(setup):
    client, _ = setup
    token = client.post("/v1/auth/login", json={
        "username": "usuario@unmsm.edu.pe", "password": "clave-segura-de-prueba",
    }).json()["access_token"]
    grant = bluetooth_upload_key(token)
    headers = {"Authorization": f"Bluetooth {grant}"}
    batch = {"protocol_version": 1, "batch_id": "72ebba67-b724-4015-bfe4-b9d1c892499b",
             "sender_id": "android", "messages": [{"malformed": True}]}
    url = "/v1/messages/batch"
    assert client.post(url, headers=headers, json=batch).status_code == 200
    assert client.get("/v1/auth/me", headers=headers).status_code == 401
    assert client.get("/v1/reports", headers=headers).status_code == 401
    assert client.get("/v1/auth/me", headers={"Authorization": f"Bearer {grant}"}).status_code == 401
    assert client.post(url, headers={"Authorization": f"Bluetooth {token}"}, json=batch).status_code == 401
    assert client.post("/v1/auth/logout", headers={"Authorization": f"Bearer {token}"}).status_code == 204
    assert client.post(url, headers=headers, json=batch).status_code == 401


def test_login_me_and_logout(setup):
    client, local_session = setup
    response = client.post("/v1/auth/login", json={
        "username": "  USUARIO@UNMSM.EDU.PE ",
        "password": "clave-segura-de-prueba",
    })
    assert response.status_code == 200
    token = response.json()["access_token"]
    assert response.json()["user"]["role"] == "UNIVERSITY_USER"
    assert re.fullmatch(r"RSL-[2-9A-HJ-NP-Z]{6}", response.json()["user"]["public_identifier"])
    assert response.json()["user"]["display_name"] == "usuario@unmsm.edu.pe"
    assert response.json()["user"]["phone"] is None
    assert response.json()["expires_in"] is None
    with local_session() as db:
        assert db.get(AuthSession, hash_token(token)) is not None

    headers = {"Authorization": f"Bearer {token}"}
    assert client.get("/v1/auth/me", headers=headers).json()["username"] == "usuario@unmsm.edu.pe"
    assert client.post("/v1/auth/logout", headers=headers).status_code == 204
    assert client.post("/v1/auth/logout", headers=headers).status_code == 204
    assert client.get("/v1/auth/me", headers=headers).status_code == 401


def test_saved_profile_is_returned_by_a_new_login(setup):
    client, _ = setup
    credentials = {"username": "usuario@unmsm.edu.pe", "password": "clave-segura-de-prueba"}
    first = client.post("/v1/auth/login", json=credentials).json()
    headers = {"Authorization": f"Bearer {first['access_token']}"}
    changes = {"display_name": "  Renzo Ccente  ", "phone": "+51 987-654-321"}
    assert client.put("/v1/auth/me", json=changes).status_code == 401
    assert client.put("/v1/auth/me", headers=headers, json={**changes, "role": "ADMIN"}).status_code == 422
    assert client.put("/v1/auth/me", headers=headers, json={**changes, "phone": "teléfono"}).status_code == 422
    saved = client.put("/v1/auth/me", headers=headers, json=changes)
    assert saved.status_code == 200
    expected = {**first["user"], "display_name": "Renzo Ccente", "phone": "+51 987-654-321"}
    assert saved.json() == expected
    assert client.post("/v1/auth/login", json=credentials).json()["user"] == expected
    cleared = client.put("/v1/auth/me", headers=headers, json={"display_name": "Renzo Ccente", "phone": None})
    assert cleared.json() == {**expected, "phone": None}


def test_first_login_retries_public_identifier_collision(setup, monkeypatch):
    client, local_session = setup
    with local_session.begin() as db:
        db.add(User(username="otra-cuenta", password_hash="sin-login", public_identifier="RSL-222222"))
    choices = iter("222222333333")
    monkeypatch.setattr("app.auth.secrets.choice", lambda _: next(choices))
    response = client.post("/v1/auth/login", json={
        "username": "usuario@unmsm.edu.pe", "password": "clave-segura-de-prueba",
    })
    assert response.status_code == 200
    assert response.json()["user"]["public_identifier"] == "RSL-333333"


def test_logout_requires_bearer_but_does_not_reveal_token_existence(setup):
    client, _ = setup
    assert client.post("/v1/auth/logout").status_code == 401
    assert client.post("/v1/auth/logout", headers={"Authorization": "Bearer token-ya-revocado"}).status_code == 204


def test_invalid_and_inactive_accounts_have_same_response(setup):
    client, _ = setup
    responses = [
        client.post("/v1/auth/login", json={"username": name, "password": "incorrecta"})
        for name in ("usuario@unmsm.edu.pe", "desconocido", "inactivo")
    ]
    assert all(response.status_code == 401 for response in responses)
    assert len({response.json()["detail"] for response in responses}) == 1


def test_login_rate_limit(setup):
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


def test_session_survives_long_inactivity(setup, monkeypatch):
    client, _ = setup
    response = client.post("/v1/auth/login", json={
        "username": "usuario@unmsm.edu.pe",
        "password": "clave-segura-de-prueba",
    })
    token = response.json()["access_token"]
    future = time.time() + 10 * 365 * 24 * 60 * 60
    monkeypatch.setattr("app.auth.time.time", lambda: future)
    assert client.get("/v1/auth/me", headers={"Authorization": f"Bearer {token}"}).status_code == 200


def test_manual_revocation_preserves_account_and_rejects_old_tokens(setup):
    client, local_session = setup
    credentials = {"username": "usuario@unmsm.edu.pe", "password": "clave-segura-de-prueba"}
    tokens = [client.post("/v1/auth/login", json=credentials).json()["access_token"] for _ in range(2)]

    with local_session() as db:
        assert revoke_user_sessions(db, " USUARIO@UNMSM.EDU.PE ") == 2
    for token in tokens:
        assert client.get("/v1/auth/me", headers={"Authorization": f"Bearer {token}"}).status_code == 401
    assert client.post("/v1/auth/login", json=credentials).status_code == 200


def test_manual_revocation_rejects_unknown_user_without_deleting_sessions(setup):
    client, local_session = setup
    token = client.post("/v1/auth/login", json={
        "username": "usuario@unmsm.edu.pe", "password": "clave-segura-de-prueba",
    }).json()["access_token"]
    with local_session() as db:
        with pytest.raises(ValueError, match="no existe"):
            revoke_user_sessions(db, "desconocido")
    assert client.get("/v1/auth/me", headers={"Authorization": f"Bearer {token}"}).status_code == 200
