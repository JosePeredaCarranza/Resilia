import json
import os
import time
from datetime import UTC, datetime
from uuid import uuid4

import httpx
import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.engine import make_url
from sqlalchemy.orm import Session, sessionmaker

from app.core.central_config import CentralConfig
from app.database import Base, get_db
from app.main import create_app
from app.models import AuthSession, CentralOutbox, User
from app.security import hash_token
from app.services.central_client import CentralClient
from app.services.central_sync import CentralSynchronizer


class Node:
    def __init__(self, engine):
        self.engine = engine
        self.sessions = sessionmaker(engine, expire_on_commit=False)
        self.now = int(time.time())
        self.clients = []
        self.requests = []

    def utc(self, offset=0):
        return datetime.fromtimestamp(self.now + offset, UTC).strftime("%Y-%m-%dT%H:%M:%SZ")

    def packet(self, priority="P1"):
        return {"message": {
            "protocol_version": 1, "id": str(uuid4()), "origin_id": "origen-prueba", "type": "SOS",
            "priority": priority, "created_at": self.utc(-60), "expires_at": self.utc(3600), "max_hops": 8,
            "payload": {"description": "SOS ficticio para pruebas de central"}, "signature": None,
        }, "transit": {"hop_count": 2}}

    def ingest(self, *packets):
        return self.api.post("/v1/messages/batch", json={
            "protocol_version": 1, "batch_id": str(uuid4()), "sender_id": "retransmisor-prueba", "messages": list(packets),
        })

    def result(self, id, result="ACCEPTED"):
        return {"message_id": id, "result": result, "ack_scope": "ACK_CENTRAL",
                "receipt_id": str(uuid4()), "accepted_at": self.utc()}

    def response(self, request, results=None):
        batch = json.loads(request.content)
        return httpx.Response(200, json={
            "protocol_version": 1, "batch_id": batch["batch_id"], "receiver_id": "central-prueba",
            "results": results if results is not None else [self.result(row["message"]["id"]) for row in batch["messages"]],
        })

    def worker(self, handler=None, config=None):
        def transport(request):
            self.requests.append(request)
            return handler(request) if handler else self.response(request)

        config = config or CentralConfig("http://127.0.0.1:1", "central-test-token", "central-prueba", "nodo-prueba")
        client = CentralClient(config, transport=httpx.MockTransport(transport))
        self.clients.append(client)
        return CentralSynchronizer(self.sessions, client, lambda: self.now)

    def row(self, message_id):
        with self.sessions() as db:
            return db.get(CentralOutbox, message_id)


BACKENDS = ["sqlite", "postgresql"] if os.getenv("RESILIA_TEST_DATABASE_URL") else ["sqlite"]


@pytest.fixture(params=BACKENDS)
def node(request, tmp_path):
    if request.param == "sqlite":
        engine = create_engine(f"sqlite:///{tmp_path / 'node.db'}", connect_args={"check_same_thread": False})
    else:
        url = make_url(os.environ["RESILIA_TEST_DATABASE_URL"])
        if url.get_backend_name() != "postgresql" or not (url.database or "").startswith("resilia_test_"):
            pytest.fail("Usar PostgreSQL exclusivo con prefijo resilia_test_")
        engine = create_engine(url)
    Base.metadata.create_all(engine)
    harness = Node(engine)
    with harness.sessions.begin() as db:
        user = User(username="miembro-prueba", password_hash="sin-login-en-este-fixture")
        db.add(user)
        db.flush()
        db.add(AuthSession(token_hash=hash_token("token-nodo-prueba"), user_id=user.id))
    app = create_app(init_database=False)

    def test_db():
        with Session(engine) as db:
            yield db

    app.dependency_overrides[get_db] = test_db
    try:
        with TestClient(app, headers={"Authorization": "Bearer token-nodo-prueba"}) as api:
            harness.api = api
            yield harness
    finally:
        for client in harness.clients:
            client.close()
        Base.metadata.drop_all(engine)
        engine.dispose()
