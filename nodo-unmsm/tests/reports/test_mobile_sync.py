from concurrent.futures import ThreadPoolExecutor
from datetime import timedelta
from threading import Event
from uuid import uuid4

import pytest
from sqlalchemy import delete, func, select
from sqlalchemy.orm import Session

from app.models import CentralOutbox, MobileSyncCounter, MobileSyncUpdate
from app.services.mobile_updates import cursor_for, publish_notice


def test_mobile_feed_paginates_immutable_notices_and_keeps_cursor_after_restart(report_node):
    node = report_node
    notices = [node.packet(kind="NOTICE", priority="P3") for _ in range(3)]
    node.ingest(*notices, node.packet())
    node.ingest(notices[0])
    first = node.client.get("/v1/sync/updates", params={"limit": 2}).json()
    assert first["has_more"] is True
    assert [item["message"] for item in first["items"]] == [item["message"] for item in notices[:2]]
    node.engine.dispose()
    with node.connect() as restarted:
        second = restarted.get("/v1/sync/updates", params={"cursor": first["next_cursor"]}).json()
    assert second["has_more"] is False
    assert second["items"][0]["message"] == notices[2]["message"]
    assert second["items"][0]["transit"] == {"hop_count": 0}
    assert node.client.get("/v1/sync/updates", params={"cursor": second["next_cursor"]}).json()["items"] == []
    with Session(node.engine) as db:
        assert db.scalar(select(func.count()).select_from(MobileSyncUpdate)) == 3


def test_cursor_is_bound_to_account_and_accepts_no_forged_future_position(report_node):
    node = report_node
    cursor = node.client.get("/v1/sync/updates").json()["next_cursor"]
    assert node.client.get("/v1/sync/updates", params={"cursor": cursor}, headers=node.headers("member")).status_code == 400
    account = node.client.get("/v1/auth/me").json()["id"]
    for token in ("invalid!", "a", cursor_for(100, account)):
        assert node.client.get("/v1/sync/updates", params={"cursor": token}).status_code == 400
    assert node.client.get("/v1/sync/updates", params={"limit": 51}).status_code == 422


def test_expired_notice_advances_cursor_without_returning_expired_content(report_node, monkeypatch):
    node = report_node
    expired = node.packet(kind="NOTICE", minutes=-180)
    expired["message"]["expires_at"] = node.timestamp(-60)

    class BeforeExpiry:
        @staticmethod
        def now(tz):
            return node.now - timedelta(hours=2)

    with monkeypatch.context() as patch:
        patch.setattr("app.services.ingest.datetime", BeforeExpiry)
        node.ingest(expired)
    current = node.packet(kind="NOTICE")
    node.ingest(current)
    first = node.client.get("/v1/sync/updates", params={"limit": 1}).json()
    assert [item["message"]["id"] for item in first["items"]] == [current["message"]["id"]]
    assert first["has_more"] is False
    second = node.client.get("/v1/sync/updates", params={"cursor": first["next_cursor"]}).json()
    assert second["items"] == [] and second["next_cursor"] == first["next_cursor"]


def test_status_only_discloses_current_account_messages_and_real_confirmations(report_node):
    node = report_node
    owner = node.client.get("/v1/auth/me", headers=node.headers("member")).json()["id"]
    packet = node.packet(origin=owner)
    node.ingest(packet)
    payload = {"protocol_version": 1, "message_ids": [packet["message"]["id"], str(uuid4())]}
    assert node.client.post("/v1/mobile/message-status", json=payload).json()["items"] == []
    own = node.client.post("/v1/mobile/message-status", json=payload, headers=node.headers("member")).json()["items"][0]
    assert own["node"]["scope"] == "ACK_NODE" and own["node"]["receipt_id"]
    assert own["central"] is None and own["central_state"] == "PENDING"
    with Session(node.engine) as db:
        central = db.get(CentralOutbox, packet["message"]["id"])
        central.state, central.ack_scope = "DELIVERED", "ACK_CENTRAL"
        central.central_receiver_id, central.central_receipt_id = "central-prueba", str(uuid4())
        central.central_accepted_at = node.timestamp()
        db.commit()
    confirmed = node.client.post("/v1/mobile/message-status", json=payload, headers=node.headers("member")).json()["items"][0]
    assert confirmed["central"]["scope"] == "ACK_CENTRAL"
    assert confirmed["central"]["receiver_id"] == "central-prueba"


@pytest.mark.parametrize("name,status", [("member", 200), ("brigadist", 200), ("operator", 200),
                                        ("external", 403), ("inactive", 401), ("revoked", 401)])
def test_mobile_routes_require_an_active_internal_account(report_node, name, status):
    client = report_node.client
    assert client.get("/v1/sync/updates", headers=report_node.headers(name)).status_code == status
    assert client.get("/v1/mobile/sent", headers=report_node.headers(name)).status_code == status
    assert client.post("/v1/mobile/message-status", json={"protocol_version": 1, "message_ids": []},
                       headers=report_node.headers(name)).status_code == status


def test_sent_history_requires_authenticated_ownership_and_survives_restart(report_node):
    node = report_node
    member = node.headers("member")
    owner = node.client.get("/v1/auth/me", headers=member).json()["id"]
    first = node.packet(origin=owner)
    second = node.packet(kind="CHECK_IN", origin=owner, priority="P3")
    relayed = node.packet(origin=owner)
    relayed["transit"]["hop_count"] = 1
    spoofed_origin = node.packet(origin=owner)
    node.ingest(spoofed_origin)
    node.ingest(first)  # Recibido antes por otro usuario; el titular después acredita su propia copia.
    response = node.client.post("/v1/messages/batch", headers=member, json={
        "protocol_version": 1, "batch_id": str(uuid4()), "sender_id": "device-owner",
        "messages": [first, second, relayed, first],
    })
    assert response.status_code == 200, response.text
    assert all(item["result"] != "REJECTED" for item in response.json()["results"])

    initial = node.client.get("/v1/mobile/sent", headers=member, params={"limit": 1}).json()
    assert initial["has_more"] is True
    assert initial["items"][0]["packet"] == first
    assert initial["items"][0]["node"]["receipt_id"] == response.json()["results"][0]["receipt_id"]
    assert node.client.get("/v1/mobile/sent").json()["items"] == []
    cursor = initial["next_cursor"]
    assert node.client.get("/v1/mobile/sent", params={"cursor": cursor}).status_code == 400
    node.engine.dispose()
    with node.connect() as restarted:
        page = restarted.get("/v1/mobile/sent", headers=member, params={"cursor": cursor}).json()
    assert [item["packet"] for item in page["items"]] == [second]
    assert page["has_more"] is False


def test_feed_sequence_is_committed_in_order_under_concurrent_publishers(report_node):
    node = report_node
    packets = [node.packet(kind="NOTICE") for _ in range(2)]
    node.ingest(*packets)
    with Session(node.engine) as db:
        db.execute(delete(MobileSyncUpdate))
        db.execute(delete(MobileSyncCounter))
        db.commit()
    allocated, release = Event(), Event()

    def first():
        with Session(node.engine) as db, db.begin():
            publish_notice(db, packets[0]["message"]["id"])
            allocated.set()
            assert release.wait(5)

    def second():
        with Session(node.engine) as db, db.begin():
            publish_notice(db, packets[1]["message"]["id"])

    with ThreadPoolExecutor(max_workers=2) as executor:
        one = executor.submit(first)
        assert allocated.wait(5)
        two = executor.submit(second)
        try:
            assert node.client.get("/v1/sync/updates").json()["items"] == []
        finally:
            release.set()
        one.result(timeout=10)
        two.result(timeout=10)
    first_page = node.client.get("/v1/sync/updates", params={"limit": 1}).json()
    last_page = node.client.get("/v1/sync/updates", params={"cursor": first_page["next_cursor"]}).json()
    assert [item["message"]["id"] for item in first_page["items"] + last_page["items"]] == [p["message"]["id"] for p in packets]
