import pytest
from fastapi.testclient import TestClient

from app.main import create_app


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv(
        "RESILIA_CORS_ORIGINS",
        " http://localhost:3000, http://127.0.0.1:5173, http://localhost:3000 ",
    )
    with TestClient(create_app(init_database=False)) as test_client:
        yield test_client


def preflight(client, origin, method="POST", headers="authorization,content-type"):
    return client.options(
        "/v1/auth/login",
        headers={
            "Origin": origin,
            "Access-Control-Request-Method": method,
            "Access-Control-Request-Headers": headers,
        },
    )


@pytest.mark.parametrize("origin", ["http://localhost:3000", "http://127.0.0.1:5173"])
def test_configured_origin_can_preflight_json_and_bearer(client, origin):
    response = preflight(client, origin)

    assert response.status_code == 200
    assert response.headers["access-control-allow-origin"] == origin
    assert "POST" in response.headers["access-control-allow-methods"]
    allowed_headers = response.headers["access-control-allow-headers"].lower()
    assert "authorization" in allowed_headers
    assert "content-type" in allowed_headers
    assert "access-control-allow-credentials" not in response.headers


def test_allowed_origin_does_not_bypass_authentication(client):
    origin = "http://localhost:3000"

    response = client.get("/v1/auth/me", headers={"Origin": origin})

    assert response.status_code == 401
    assert response.headers["access-control-allow-origin"] == origin
    assert response.headers["www-authenticate"] == "Bearer"


@pytest.mark.parametrize(
    "origin",
    ["http://localhost:3001", "https://localhost:3000", "http://localhost.ejemplo:3000"],
)
def test_unconfigured_origins_are_not_authorized(client, origin):
    response = preflight(client, origin)

    assert response.status_code == 400
    assert "access-control-allow-origin" not in response.headers


def test_unconfigured_method_is_not_authorized(client):
    response = preflight(client, "http://localhost:3000", method="DELETE")

    assert response.status_code == 400


def test_unconfigured_header_is_not_authorized(client):
    response = preflight(client, "http://localhost:3000", headers="x-extra-header")

    assert response.status_code == 400


@pytest.mark.parametrize("configured_value", [None, "", "  ,  "])
def test_no_origins_are_enabled_without_configuration(monkeypatch, configured_value):
    if configured_value is None:
        monkeypatch.delenv("RESILIA_CORS_ORIGINS", raising=False)
    else:
        monkeypatch.setenv("RESILIA_CORS_ORIGINS", configured_value)
    with TestClient(create_app(init_database=False)) as client:
        response = preflight(client, "http://localhost:3000")

    assert response.status_code == 400
    assert "access-control-allow-origin" not in response.headers


def test_requests_without_origin_keep_authentication_behavior(client):
    response = client.get("/v1/auth/me")

    assert response.status_code == 401
    assert "access-control-allow-origin" not in response.headers


@pytest.mark.parametrize(
    "origin",
    [
        "*", "https://*.ejemplo.com", "localhost:3000", "ftp://localhost:3000",
        "http://localhost:3000/", "http://localhost:3000/ruta",
        "http://localhost:3000?consulta=1", "http://localhost:3000#fragmento",
        "http://usuario:clave@localhost:3000", "http://localhost:puerto",
    ],
)
def test_invalid_origin_configuration_fails_at_startup(monkeypatch, origin):
    monkeypatch.setenv("RESILIA_CORS_ORIGINS", origin)

    with pytest.raises(ValueError, match="RESILIA_CORS_ORIGINS"):
        create_app(init_database=False)
