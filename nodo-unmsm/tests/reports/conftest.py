import os
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.engine import make_url
from sqlalchemy.orm import Session

from app.database import Base, get_db
from app.main import create_app
from app.models import AuthSession, User
from app.security import hash_token


class ReportNode:
    def __init__(self, engine):
        self.engine = engine
        self.now = datetime.now(UTC).replace(microsecond=0)
        self.client = None

    def connect(self):
        app = create_app(init_database=False)

        def test_db():
            with Session(self.engine) as db:
                yield db

        app.dependency_overrides[get_db] = test_db
        return TestClient(app, headers=self.headers("operator"))

    @staticmethod
    def headers(username):
        return {"Authorization": f"Bearer reports-test-{username}"}

    def timestamp(self, minutes=0):
        return (self.now + timedelta(minutes=minutes)).strftime("%Y-%m-%dT%H:%M:%SZ")

    def packet(self, kind="SOS", priority="P1", origin="android-prueba", minutes=-1, id=None):
        payload = {"description": "Mensaje ficticio para pruebas", "building": "Pabellón A"}
        if kind == "NOTICE":
            payload["title"] = "Aviso de prueba"
        if kind == "CHECK_IN":
            payload["condition"] = "A salvo"
        return {
            "message": {
                "protocol_version": 1, "id": id or str(uuid4()), "origin_id": origin,
                "type": kind, "priority": priority, "created_at": self.timestamp(minutes),
                "expires_at": self.timestamp(60), "max_hops": 8, "payload": payload,
                "signature": None,
            },
            "transit": {"hop_count": 0},
        }

    def ingest(self, *packets, sender_id="retransmisor-prueba"):
        response = self.client.post("/v1/messages/batch", json={
            "protocol_version": 1, "batch_id": str(uuid4()), "sender_id": sender_id,
            "messages": list(packets),
        })
        assert response.status_code == 200, response.text
        assert all(row["result"] in ("ACCEPTED", "ALREADY_PRESENT") for row in response.json()["results"])
        return response.json()


BACKENDS = ["sqlite", "postgresql"] if os.getenv("RESILIA_TEST_DATABASE_URL") else ["sqlite"]


@pytest.fixture(params=BACKENDS)
def report_node(request, tmp_path):
    if request.param == "sqlite":
        engine = create_engine(f"sqlite:///{tmp_path / 'reports.db'}", connect_args={"check_same_thread": False})
    else:
        url = make_url(os.environ["RESILIA_TEST_DATABASE_URL"])
        if url.get_backend_name() != "postgresql" or not (url.database or "").startswith("resilia_test_"):
            pytest.fail("Usar PostgreSQL exclusivo de prueba con prefijo resilia_test_")
        engine = create_engine(url)
    Base.metadata.create_all(engine)
    try:
        with Session(engine) as db:
            for name, role, active in [
                ("operator", "OPERATOR", True), ("admin", "ADMIN", True),
                ("member", "UNIVERSITY_USER", True), ("brigadist", "BRIGADIST", True),
                ("external", "EXTERNAL", True), ("inactive", "OPERATOR", False),
            ]:
                user = User(username=name, password_hash="no-login-en-este-fixture", role=role, is_active=active)
                db.add(user)
                db.flush()
                db.add(AuthSession(token_hash=hash_token(f"reports-test-{name}"), user_id=user.id))
            db.commit()
        node = ReportNode(engine)
        with node.connect() as client:
            node.client = client
            yield node
    finally:
        Base.metadata.drop_all(engine)
        engine.dispose()
