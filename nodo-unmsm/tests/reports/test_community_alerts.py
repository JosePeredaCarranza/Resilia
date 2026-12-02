from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, datetime
from threading import Barrier, Event

import pytest
from sqlalchemy import delete, update
from sqlalchemy.orm import Session

from app.models import MobileCommunityAlert
from app.services.community_alerts import alert_changes, backfill_community_alerts


ALERTS = "/v1/sync/alerts"


def test_relay_reaches_an_isolated_account_without_disclosing_the_report(report_node):
    node = report_node
    sos = node.packet(origin="author-under-test")
    sos["transit"]["hop_count"] = 2
    sos["message"]["payload"]["location"] = {"lat": -12.0, "lon": -77.0}
    incident = node.packet(kind="INCIDENT", priority="P2")
    check_in = node.packet(kind="CHECK_IN", priority="P4")
    notice = node.packet(kind="NOTICE", priority="P3")
    node.ingest(sos, incident, check_in, notice)
    node.ingest(sos)

    member = node.headers("member")
    page = node.client.get(ALERTS, headers=member, params={"limit": 1}).json()
    assert page["has_more"]
    alert = page["items"][0]
    assert set(alert) == {"report_id", "type", "priority", "published_at", "expires_at"}
    assert (alert["report_id"], alert["type"]) == (sos["message"]["id"], "SOS")
    parameters = {"cursor": page["next_cursor"]}
    last = node.client.get(ALERTS, headers=member, params=parameters).json()
    assert [item["report_id"] for item in last["items"]] == [incident["message"]["id"]]
    assert not last["has_more"]
    assert node.client.get(ALERTS, headers=node.headers("brigadist"), params=parameters).status_code == 400
    assert node.client.get("/v1/sync/updates", headers=member, params=parameters).status_code == 400
    assert [item["message"]["type"] for item in node.client.get("/v1/sync/updates", headers=member).json()["items"]] == ["NOTICE"]
    assert node.client.get(ALERTS, headers=node.headers("external")).status_code == 403
    assert node.client.get(ALERTS, headers={**member, "Authorization": "Bearer invalid"}).status_code == 401


def test_backfills_existing_unexpired_reports_without_republishing(report_node):
    node = report_node
    live = node.packet()
    node.ingest(live)
    with Session(node.engine) as db:
        db.execute(delete(MobileCommunityAlert))
        backfill_community_alerts(db)
        backfill_community_alerts(db)
        db.commit()
    alerts = node.client.get(ALERTS).json()["items"]
    assert [item["report_id"] for item in alerts] == [live["message"]["id"]]
    assert datetime.fromisoformat(alerts[0]["expires_at"]) > datetime.now(UTC)


def test_skips_expired_alerts_and_picks_up_new_publications_after_the_tail(report_node):
    node = report_node
    expired = [node.packet() for _ in range(30)]
    first = node.packet()
    second = node.packet()
    node.ingest(*expired[:15], first, *expired[15:], second)
    with Session(node.engine) as db:
        db.execute(update(MobileCommunityAlert).where(
            MobileCommunityAlert.report_id.in_([packet["message"]["id"] for packet in expired])
        ).values(expires_at=node.timestamp(-1)))
        db.commit()

    page = node.client.get(ALERTS, params={"limit": 1}).json()
    assert [item["report_id"] for item in page["items"]] == [first["message"]["id"]]
    assert page["has_more"]
    last = node.client.get(ALERTS, params={"cursor": page["next_cursor"]}).json()
    assert [item["report_id"] for item in last["items"]] == [second["message"]["id"]]
    assert not last["has_more"]

    new = node.packet()
    node.ingest(new)
    next_page = node.client.get(ALERTS, params={"cursor": last["next_cursor"]}).json()
    assert [item["report_id"] for item in next_page["items"]] == [new["message"]["id"]]


def test_concurrent_relays_accept_overlapping_batches_in_reverse_order(report_node):
    node = report_node
    if node.engine.dialect.name != "postgresql":
        pytest.skip("Los bloqueos por fila se validan con PostgreSQL")
    first, second = node.packet(), node.packet()
    ready = Barrier(2, timeout=5)

    def upload(packets):
        ready.wait()
        return node.ingest(*packets)["results"]

    with ThreadPoolExecutor(max_workers=2) as executor:
        uploaded = executor.submit(upload, [first, second])
        relayed = executor.submit(upload, [second, first])
        initial_rows, relay_rows = uploaded.result(timeout=10), relayed.result(timeout=10)
    ids = [first["message"]["id"], second["message"]["id"]]
    assert [row["message_id"] for row in initial_rows] == ids
    assert [row["message_id"] for row in relay_rows] == list(reversed(ids))
    assert sorted(row["result"] for row in initial_rows + relay_rows) == ["ACCEPTED"] * 2 + ["ALREADY_PRESENT"] * 2
    assert {item["report_id"] for item in node.client.get(ALERTS).json()["items"]} == set(ids)


def test_waiting_alert_reader_wakes_after_commit(report_node, monkeypatch):
    node = report_node
    cursor = node.client.get(ALERTS).json()["next_cursor"]
    waiting = Event()
    original_wait = alert_changes.wait

    async def wait(revision, seconds):
        waiting.set()
        return await original_wait(revision, seconds)

    monkeypatch.setattr(alert_changes, "wait", wait)
    alert = node.packet()
    with ThreadPoolExecutor(max_workers=1) as executor:
        read = executor.submit(node.client.get, ALERTS, params={"cursor": cursor, "wait_ms": 5000})
        assert waiting.wait(timeout=5)
        node.ingest(alert)
        result = read.result(timeout=3)
    assert result.status_code == 200
    assert [item["report_id"] for item in result.json()["items"]] == [alert["message"]["id"]]


def test_sent_revision_notifies_only_the_owner_of_the_reception(report_node):
    node = report_node
    sent = "/v1/mobile/sent"
    owner = node.headers("member")
    origin = node.client.get("/v1/auth/me", headers=owner).json()["id"]
    item = node.packet(origin=origin)
    initial = node.client.get(sent, headers=owner).json()["receipt_revision"]
    node.ingest(item)
    first = node.client.get(sent, headers=owner).json()["receipt_revision"]
    node.ingest(item)
    later = node.client.get(sent, headers=owner).json()["receipt_revision"]
    assert len({initial, first, later}) == 3
    assert node.client.get(sent, headers=node.headers("brigadist")).json()["receipt_revision"] == "0"
