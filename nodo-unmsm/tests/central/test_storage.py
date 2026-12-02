from concurrent.futures import ThreadPoolExecutor
from threading import Barrier

import pytest
from sqlalchemy import delete, func, select
from sqlalchemy.exc import OperationalError

from app import database
from app.models import CentralOutbox, MessageReception, ReceivedMessage
from app.repositories.central_outbox import LEASE_SECONDS, claim_batch, finish
from app.services.ingest import enqueue_batch


def test_ingest_retry_and_queue_are_atomic_and_idempotent(node):
    packet = node.packet()
    assert node.ingest(packet).json()["results"][0]["ack_scope"] == "ACK_NODE"
    packet["transit"]["hop_count"] = 1
    assert node.ingest(packet).json()["results"][0]["result"] == "ALREADY_PRESENT"
    row = node.row(packet["message"]["id"])
    assert row.state == "PENDING" and row.min_hop_count == 1
    assert row.ack_scope is row.central_receipt_id is None
    with node.sessions() as db:
        assert db.scalar(select(func.count()).select_from(CentralOutbox)) == 1
        assert db.scalar(select(func.count()).select_from(MessageReception)) == 2


def test_queue_failure_rolls_back_message_reception_and_ack(node, monkeypatch):
    def fail(*args):
        raise OperationalError(None, None, RuntimeError("Fallo de cola de prueba"))

    monkeypatch.setattr("app.services.ingest.enqueue_batch", fail)
    response = node.ingest(node.packet())
    assert response.status_code == 503 and "results" not in response.json()
    with node.sessions() as db:
        for model in (ReceivedMessage, MessageReception, CentralOutbox):
            assert db.scalar(select(func.count()).select_from(model)) == 0


def test_ingest_retries_a_deadlock_without_duplicating_reception(node, monkeypatch):
    class Deadlock(RuntimeError):
        sqlstate = "40P01"

    attempts = 0

    def fail_once(*args):
        nonlocal attempts
        attempts += 1
        if attempts == 1:
            raise OperationalError(None, None, Deadlock())
        return enqueue_batch(*args)

    monkeypatch.setattr("app.services.ingest.enqueue_batch", fail_once)
    response = node.ingest(node.packet())
    assert response.status_code == 200 and attempts == 2
    assert response.json()["results"][0]["ack_scope"] == "ACK_NODE"
    with node.sessions() as db:
        for model in (ReceivedMessage, MessageReception, CentralOutbox):
            assert db.scalar(select(func.count()).select_from(model)) == 1


def test_conflict_and_invalid_packet_never_replace_or_add_pending(node):
    packet = node.packet()
    node.ingest(packet)
    packet["message"]["payload"]["description"] = "Contenido distinto"
    assert node.ingest(packet).json()["results"][0]["reason"] == "ID_CONFLICT"
    invalid = node.packet()
    invalid["transit"]["hop_count"] = 9
    assert node.ingest(invalid).json()["results"][0]["reason"] == "HOP_LIMIT"
    with node.sessions() as db:
        assert db.scalar(select(func.count()).select_from(CentralOutbox)) == 1


def test_startup_backfill_is_repeatable_and_preserves_delivered_rows(node, monkeypatch):
    first, legacy, orphan = node.packet(), node.packet(), node.packet()
    node.ingest(first, legacy, orphan)
    node.worker().run_once()
    with node.sessions.begin() as db:
        db.execute(delete(CentralOutbox).where(CentralOutbox.message_id.in_([legacy["message"]["id"], orphan["message"]["id"]])))
        db.execute(delete(MessageReception).where(MessageReception.message_id == orphan["message"]["id"]))
    monkeypatch.setattr(database, "engine", node.engine)
    monkeypatch.setattr(database, "SessionLocal", node.sessions)
    database.initialize_database()
    database.initialize_database()
    assert node.row(first["message"]["id"]).state == "DELIVERED"
    assert node.row(legacy["message"]["id"]).state == "PENDING"
    assert node.row(orphan["message"]["id"]) is None


def test_lease_survives_restart_and_late_worker_cannot_overwrite_a_new_claim(node):
    packet = node.packet()
    node.ingest(packet)
    with node.sessions.begin() as db:
        first = claim_batch(db, node.now)
    node.engine.dispose()
    with node.sessions.begin() as db:
        assert not claim_batch(db, node.now).messages
    node.now += LEASE_SECONDS
    with node.sessions.begin() as db:
        second = claim_batch(db, node.now)
    assert second.messages[0].id == packet["message"]["id"]
    assert first.id != second.id
    with node.sessions.begin() as db:
        assert finish(db, first.id, packet["message"]["id"], state="DELIVERED") is False
    assert node.row(packet["message"]["id"]).lease_token == second.id


def test_two_workers_cannot_claim_the_same_pending_concurrently(node):
    node.ingest(node.packet())
    barrier = Barrier(2)

    def claim():
        barrier.wait(timeout=5)
        with node.sessions.begin() as db:
            return claim_batch(db, node.now)

    with ThreadPoolExecutor(max_workers=2) as executor:
        batches = list(executor.map(lambda _: claim(), range(2)))
    assert sum(len(batch.messages) for batch in batches) == 1


def test_accepted_reply_is_replayed_if_local_ack_commit_fails(node, monkeypatch):
    packet = node.packet()
    node.ingest(packet)
    worker = node.worker()
    original = finish

    def fail(*args, **kwargs):
        raise OperationalError(None, None, RuntimeError("Falló guardar el acuse"))

    monkeypatch.setattr("app.repositories.central_outbox.finish", fail)
    with pytest.raises(OperationalError):
        worker.run_once()
    assert node.row(packet["message"]["id"]).ack_scope is None
    monkeypatch.setattr("app.repositories.central_outbox.finish", original)
    node.now += LEASE_SECONDS
    assert worker.run_once().delivered == 1


def test_expiry_stops_propagation_without_deleting_accepted_data(node):
    packet = node.packet()
    node.ingest(packet)
    node.now += 3601
    assert node.worker().run_once().rejected == 1
    row = node.row(packet["message"]["id"])
    assert row.last_error == "EXPIRED" and row.ack_scope is None
    assert not node.requests
    with node.sessions() as db:
        assert db.get(ReceivedMessage, packet["message"]["id"]).message == packet["message"]
        assert db.scalar(select(func.count()).select_from(MessageReception)) == 1
