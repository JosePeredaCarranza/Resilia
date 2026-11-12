from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, func, select
from sqlalchemy.exc import OperationalError
from sqlalchemy.orm import Session

from app.database import Base, get_db
from app.main import create_app
from app.models import AuthSession, MessageReception, ReceivedMessage, User
from app.security import hash_token


@pytest.fixture
def node(tmp_path):
    engine = create_engine(f"sqlite:///{tmp_path / 'messages.db'}")
    Base.metadata.create_all(engine)
    expires_at = int(datetime.now(UTC).timestamp()) + 3600
    with Session(engine) as db:
        for username, role in [("miembro", "UNIVERSITY_USER"), ("externo", "EXTERNAL")]:
            user = User(username=username, password_hash="sin-login-en-esta-prueba", role=role)
            db.add(user)
            db.flush()
            db.add(AuthSession(
                token_hash=hash_token(f"token-de-prueba-{username}"),
                user_id=user.id,
                expires_at=expires_at,
            ))
        db.commit()

    app = create_app(init_database=False)

    def test_db():
        with Session(engine) as db:
            yield db

    app.dependency_overrides[get_db] = test_db
    try:
        with TestClient(app, headers={"Authorization": "Bearer token-de-prueba-miembro"}) as client:
            yield client, engine
    finally:
        engine.dispose()


def utc_string(value):
    return value.isoformat(timespec="seconds").replace("+00:00", "Z")


def sos_packet(now=None):
    now = now or datetime.now(UTC)
    return {
        "message": {
            "protocol_version": 1,
            "id": str(uuid4()),
            "origin_id": "android-origen",
            "type": "SOS",
            "priority": "P1",
            "created_at": utc_string(now - timedelta(minutes=1)),
            "expires_at": utc_string(now + timedelta(hours=1)),
            "max_hops": 8,
            "payload": {"description": "SOS ficticio de prueba", "building": "Pabellón A"},
            "signature": None,
        },
        "transit": {"hop_count": 0},
    }


def batch_of(*packets):
    return {
        "protocol_version": 1,
        "batch_id": str(uuid4()),
        "sender_id": "android-retransmisor",
        "messages": list(packets),
    }


def test_accepts_sos_and_deduplicates_reordered_retry_at_hop_limit(node):
    client, engine = node
    packet = sos_packet()
    batch = batch_of(packet)

    first = client.post("/v1/messages/batch", json=batch)
    assert first.status_code == 200
    assert first.json()["batch_id"] == batch["batch_id"]
    result = first.json()["results"][0]
    assert result["result"] == "ACCEPTED"
    assert result["ack_scope"] == "ACK_NODE"

    message_id = packet["message"]["id"]
    packet["message"] = dict(reversed(list(packet["message"].items())))
    packet["transit"]["hop_count"] = 8
    retry = client.post("/v1/messages/batch", json=batch)
    assert retry.status_code == 200
    assert retry.json()["results"][0]["result"] == "ALREADY_PRESENT"
    assert retry.json()["results"][0]["ack_scope"] == "ACK_NODE"

    with Session(engine) as db:
        stored = db.get(ReceivedMessage, message_id)
        assert stored.message["payload"]["building"] == "Pabellón A"
        assert stored.authenticity == "UNVERIFIED"
        assert db.scalar(select(func.count()).select_from(ReceivedMessage)) == 1
        receptions = db.scalars(select(MessageReception)).all()
        assert {reception.hop_count for reception in receptions} == {0, 8}
        assert result["receipt_id"] in {reception.receipt_id for reception in receptions}


def test_rejects_same_id_with_different_content(node):
    client, engine = node
    packet = sos_packet()
    first = client.post("/v1/messages/batch", json=batch_of(packet))
    assert first.json()["results"][0]["result"] == "ACCEPTED"

    packet["message"]["payload"]["description"] = "Otro contenido"
    retry = client.post("/v1/messages/batch", json=batch_of(packet))
    assert retry.status_code == 200
    assert retry.json()["results"] == [{
        "message_id": packet["message"]["id"], "result": "REJECTED", "reason": "ID_CONFLICT",
    }]

    with Session(engine) as db:
        stored = db.get(ReceivedMessage, packet["message"]["id"])
        assert stored.message["payload"]["description"] == "SOS ficticio de prueba"
        assert db.scalar(select(func.count()).select_from(MessageReception)) == 1


def test_valid_and_invalid_packets_receive_independent_results(node):
    client, engine = node
    expired = sos_packet(datetime.now(UTC) - timedelta(days=1))
    incompatible = sos_packet()
    incompatible["message"]["protocol_version"] = 2
    too_many_hops = sos_packet()
    too_many_hops["transit"]["hop_count"] = 9
    missing_description = sos_packet()
    del missing_description["message"]["payload"]["description"]
    invalid_id = sos_packet()
    invalid_id["message"]["id"] += "\n"
    too_large = sos_packet()
    too_large["message"]["payload"]["description"] = "a" * 4096
    bad_signature = sos_packet()
    bad_signature["message"]["signature"] = {"algorithm": "Ed25519", "key_id": "prueba", "value": "abc"}

    response = client.post("/v1/messages/batch", json=batch_of(
        sos_packet(), expired, incompatible, too_many_hops, missing_description, invalid_id,
        too_large, bad_signature,
    ))
    assert response.status_code == 200
    accepted, *rejected = response.json()["results"]
    assert accepted["result"] == "ACCEPTED"
    assert [result["reason"] for result in rejected] == [
        "EXPIRED", "UNSUPPORTED_VERSION", "HOP_LIMIT", "INVALID_FORMAT",
        "INVALID_FORMAT", "PAYLOAD_TOO_LARGE", "INVALID_SIGNATURE",
    ]
    assert all("ack_scope" not in result for result in rejected)
    with Session(engine) as db:
        assert db.scalar(select(func.count()).select_from(ReceivedMessage)) == 1


def test_rejects_invalid_envelopes_and_large_body(node):
    client, _ = node
    assert client.post("/v1/messages/batch", json=batch_of(*[sos_packet()] * 51)).status_code == 422
    assert client.post(
        "/v1/messages/batch", content=b" " * (256 * 1024 + 1),
        headers={"Content-Type": "application/json"},
    ).status_code == 413
    assert client.post(
        "/v1/messages/batch", content=b'{"protocol_version":1,"protocol_version":2}',
        headers={"Content-Type": "application/json"},
    ).status_code == 400


def test_requires_active_internal_account(node):
    client, _ = node
    batch = batch_of(sos_packet())
    assert client.post("/v1/messages/batch", json=batch, headers={"Authorization": ""}).status_code == 401
    assert client.post(
        "/v1/messages/batch", json=batch, headers={"Authorization": "Bearer token-de-prueba-externo"},
    ).status_code == 403


def test_storage_failure_returns_no_ack_and_rolls_back(node, monkeypatch):
    client, engine = node

    def fail_commit(_):
        raise OperationalError(None, None, RuntimeError("Fallo simulado de almacenamiento"))

    monkeypatch.setattr(Session, "commit", fail_commit)
    response = client.post("/v1/messages/batch", json=batch_of(sos_packet()))
    assert response.status_code == 503
    assert "results" not in response.json()
    with Session(engine) as db:
        assert db.scalar(select(func.count()).select_from(ReceivedMessage)) == 0
