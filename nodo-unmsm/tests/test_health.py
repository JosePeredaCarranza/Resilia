import sqlite3

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import Session

from app.database import get_db
from app.main import create_app


def unavailable_connection():
    raise sqlite3.OperationalError("Base de datos no disponible")


@pytest.mark.parametrize(
    ("creator", "status_code", "body"),
    [
        (None, 200, {"status": "ok", "database": "connected"}),
        (unavailable_connection, 503, {"status": "unavailable", "database": "unavailable"}),
    ],
)
def test_health_reports_database_availability(creator, status_code, body):
    options = {"creator": creator} if creator else {}
    engine = create_engine("sqlite://", **options)
    app = create_app(init_database=False)

    def test_db():
        with Session(engine) as session:
            yield session

    app.dependency_overrides[get_db] = test_db

    try:
        with TestClient(app) as client:
            response = client.get("/salud")
        assert response.status_code == status_code
        assert response.json() == body
    finally:
        engine.dispose()
