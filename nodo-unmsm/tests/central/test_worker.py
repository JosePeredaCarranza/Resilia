import json

import httpx
import pytest
from sqlalchemy import select

from app.models import ReceivedMessage
from app.schemas.messages import MAX_BATCH_BYTES


def test_delivery_preserves_message_and_does_not_resend_delivered_retry(node):
    packet = node.packet()
    node.ingest(packet)
    worker = node.worker()
    assert worker.run_once().delivered == 1
    row = node.row(packet["message"]["id"])
    assert row.ack_scope == "ACK_CENTRAL" and row.central_receiver_id == "central-prueba"
    assert row.central_receipt_id and row.central_accepted_at
    assert row.attempts == 1 and row.last_error is None and row.lease_until == 0
    payload = json.loads(node.requests[0].content)
    assert payload["sender_id"] == "nodo-prueba"
    assert payload["messages"] == [packet]
    assert node.requests[0].headers["Authorization"] == "Bearer central-test-token"
    node.ingest(packet)
    assert worker.run_once().claimed == 0
    with node.sessions() as db:
        assert db.get(ReceivedMessage, packet["message"]["id"]).message == packet["message"]


@pytest.mark.parametrize("status", [401, 403, 429, 500, 503, 307])
def test_http_errors_keep_pending_with_persistent_backoff(node, status):
    packet = node.packet()
    node.ingest(packet)
    worker = node.worker(lambda request: httpx.Response(status, headers={"Location": "https://otro-destino.example"}))
    assert worker.run_once().retrying == 1
    row = node.row(packet["message"]["id"])
    assert row.state == "PENDING" and row.last_error == f"HTTP_{status}" and row.ack_scope is None
    assert row.next_attempt_at == node.now + 5
    assert worker.run_once().claimed == 0
    node.now += 5
    assert worker.run_once().retrying == 1
    assert node.row(packet["message"]["id"]).next_attempt_at == node.now + 10
    assert len(node.requests) == 2
    assert all(request.url.host == "127.0.0.1" for request in node.requests)


@pytest.mark.parametrize("error", [httpx.ConnectError, httpx.ReadTimeout])
def test_network_failures_do_not_create_an_ack(node, error):
    packet = node.packet()
    node.ingest(packet)

    def fail(request):
        raise error("Fallo de prueba", request=request)

    assert node.worker(fail).run_once().retrying == 1
    assert node.row(packet["message"]["id"]).ack_scope is None


def test_partial_response_delivers_only_confirmed_message_and_retries_missing_one(node):
    first, second = node.packet(), node.packet()
    node.ingest(first, second)
    worker = node.worker(lambda request: node.response(request, [node.result(first["message"]["id"])]))
    result = worker.run_once()
    assert (result.delivered, result.retrying) == (1, 1)
    assert node.row(second["message"]["id"]).last_error == "MISSING_RESULT"
    assert node.row(second["message"]["id"]).ack_scope is None


def test_rejected_message_is_retained_with_reason_and_no_ack(node):
    packet = node.packet()
    node.ingest(packet)
    rejected = {"message_id": packet["message"]["id"], "result": "REJECTED", "reason": "UNAUTHORIZED"}
    worker = node.worker(lambda request: node.response(request, [rejected]))
    assert worker.run_once().rejected == 1
    row = node.row(packet["message"]["id"])
    assert row.state == "REJECTED" and row.last_error == "UNAUTHORIZED" and row.ack_scope is None
    assert worker.run_once().claimed == 0


@pytest.mark.parametrize("mutation", ["node_ack", "bad_date", "missing_receipt", "duplicate", "unknown_id", "wrong_batch", "wrong_receiver", "bare_200"])
def test_invalid_confirmations_never_become_central_ack(node, mutation):
    packet = node.packet()
    node.ingest(packet)
    id = packet["message"]["id"]

    def respond(request):
        item = node.result(id)
        if mutation == "node_ack": item["ack_scope"] = "ACK_NODE"
        if mutation == "bad_date": item["accepted_at"] = "2026-02-30T00:00:00Z"
        if mutation == "missing_receipt": del item["receipt_id"]
        if mutation == "unknown_id": item["message_id"] = "00000000-0000-4000-8000-000000000001"
        response = node.response(request, [item, item] if mutation == "duplicate" else [item])
        body = response.json()
        if mutation == "wrong_batch": body["batch_id"] = "00000000-0000-4000-8000-000000000001"
        if mutation == "wrong_receiver": body["receiver_id"] = "otro-nodo"
        if mutation == "bare_200": body = {"ok": True}
        return httpx.Response(200, json=body)

    assert node.worker(respond).run_once().retrying == 1
    assert node.row(id).ack_scope is None


def test_batch_limits_and_priority_are_preserved(node):
    packets = [node.packet("P5") for _ in range(50)]
    for packet in packets:
        packet["message"]["payload"]["description"] = "á" * 1800
    node.ingest(*packets)
    urgent = node.packet("P1")
    node.ingest(urgent)
    worker = node.worker()
    assert worker.run_once().delivered == 50
    first = node.requests[0].content
    batch = json.loads(first)
    assert len(first) <= MAX_BATCH_BYTES
    assert len(batch["messages"]) == 50
    assert batch["messages"][0]["message"]["id"] == urgent["message"]["id"]
    assert worker.run_once().delivered == 1
