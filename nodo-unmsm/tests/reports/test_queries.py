import base64
from datetime import timedelta
from uuid import uuid4

import pytest
from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.models import MessageReception, ReceivedMessage, User
from app.security import hash_password


def test_login_ingest_and_read_after_application_restart(report_node):
    node = report_node
    with Session(node.engine) as db:
        db.scalar(select(User).where(User.username == "operator")).password_hash = hash_password("clave-de-prueba")
        db.commit()
    login = node.client.post("/v1/auth/login", json={"username": "operator", "password": "clave-de-prueba"})
    assert login.status_code == 200
    headers = {"Authorization": f"Bearer {login.json()['access_token']}"}
    packet = node.packet()
    node.ingest(packet)

    with node.connect() as restarted:
        response = restarted.get("/v1/reports", headers=headers)
        assert response.status_code == 200
        assert response.json()["next_cursor"] is None
        item = response.json()["items"][0]
        assert item["message"] == packet["message"]
        assert item["ack_node"] is True
        assert item["reception_count"] == 1


def test_retry_is_one_report_with_real_receptions_and_unchanged_message(report_node):
    node = report_node
    packet = node.packet()
    packet["message"]["signature"] = {
        "algorithm": "Ed25519", "key_id": "clave-desconocida",
        "value": base64.urlsafe_b64encode(b"x" * 64).decode().rstrip("="),
    }
    first = node.ingest(packet)
    packet["transit"]["hop_count"] = 3
    second = node.ingest(packet, sender_id="otro-retransmisor")
    message_id = packet["message"]["id"]
    detail = node.client.get(f"/v1/reports/{message_id}").json()
    assert detail["message"] == packet["message"]
    assert detail["authenticity"] == "UNVERIFIED_KEY"
    assert node.client.get("/v1/reports/summary").json()["by_authenticity"] == {"UNVERIFIED_KEY": 1}
    assert detail["reception_count"] == 2
    assert detail["min_hop_count"] == 0
    assert detail["first_received_at"] <= detail["last_received_at"]
    assert "ack_central" not in detail and "attention_status" not in detail
    assert len(node.client.get("/v1/reports").json()["items"]) == 1

    rows = node.client.get(f"/v1/reports/{message_id}/receptions").json()["items"]
    assert {row["receipt_id"] for row in rows} == {
        first["results"][0]["receipt_id"], second["results"][0]["receipt_id"],
    }
    assert {row["sender_id"] for row in rows} == {"retransmisor-prueba", "otro-retransmisor"}
    assert {row["hop_count"] for row in rows} == {0, 3}
    assert all(row["ack_scope"] == "ACK_NODE" for row in rows)


def test_filters_and_summary_count_messages_not_retries(report_node):
    node = report_node
    first = node.packet(minutes=-4)
    second = node.packet(kind="INCIDENT", priority="P2", minutes=-3)
    third = node.packet(kind="NOTICE", priority="P3", origin="otro-origen", minutes=-2)
    fourth = node.packet(kind="CHECK_IN", priority="P4", minutes=-1)
    node.ingest(first, second, third, fourth)
    node.ingest(first)
    summary = node.client.get("/v1/reports/summary").json()
    assert summary["total_reports"] == 4
    assert summary["total_receptions"] == 5
    assert summary["by_type"] == {
        "SOS": 1, "INCIDENT": 1, "NOTICE": 1, "REPORT_CONFIRMATION": 0,
        "DELIVERY_RECEIPT": 0, "CHECK_IN": 1,
    }
    assert summary["by_priority"] == {"P1": 1, "P2": 1, "P3": 1, "P4": 1, "P5": 0}
    assert summary["by_authenticity"] == {"UNVERIFIED": 4}

    filters = {
        "type": "INCIDENT", "priority": "P2", "origin_id": "android-prueba",
        "created_from": node.timestamp(-3), "created_to": node.timestamp(-3),
    }
    items = node.client.get("/v1/reports", params=filters).json()["items"]
    assert [row["message"]["id"] for row in items] == [second["message"]["id"]]
    filtered_summary = node.client.get("/v1/reports/summary", params=filters).json()
    assert filtered_summary["total_reports"] == filtered_summary["total_receptions"] == 1
    assert node.client.get("/v1/reports", params={"origin_id": "otro-origen"}).json()["items"][0]["message"] == third["message"]
    assert node.client.get("/v1/reports/summary", params={"priority": "P5"}).json()["total_reports"] == 0


def test_empty_database_missing_and_invalid_ids(report_node):
    client = report_node.client
    assert client.get("/v1/reports").json() == {"items": [], "next_cursor": None}
    summary = client.get("/v1/reports/summary").json()
    assert summary["total_reports"] == summary["total_receptions"] == 0
    assert not any(summary["by_type"].values())
    for suffix in ("", "/receptions"):
        assert client.get(f"/v1/reports/{uuid4()}{suffix}").status_code == 404
        assert client.get(f"/v1/reports/id-invalido{suffix}").status_code == 422


@pytest.mark.parametrize("params,indexes", [
    ({"type": "SOS"}, [0, 2]), ({"priority": "P2"}, [1, 2]),
    ({"origin_id": "otro-origen"}, [2]), ({"origin_id": "%"}, []),
    ({"created_from": "FROM"}, [1, 2]), ({"created_to": "TO"}, [0, 1]),
])
def test_each_filter_also_applies_independently_to_summary(report_node, params, indexes):
    node = report_node
    packets = [node.packet(minutes=-3), node.packet(kind="INCIDENT", priority="P2", minutes=-2),
               node.packet(priority="P2", origin="otro-origen", minutes=-1)]
    node.ingest(*packets)
    params = {key: node.timestamp(-2) if value in ("FROM", "TO") else value for key, value in params.items()}
    response = node.client.get("/v1/reports", params=params)
    assert response.status_code == 200
    assert {row["message"]["id"] for row in response.json()["items"]} == {packets[index]["message"]["id"] for index in indexes}
    assert node.client.get("/v1/reports/summary", params=params).json()["total_reports"] == len(indexes)


def test_report_remains_queryable_after_message_expiry(report_node, monkeypatch):
    node = report_node
    packet = node.packet(minutes=-180)
    packet["message"]["expires_at"] = node.timestamp(-60)

    class BeforeExpiry:
        @staticmethod
        def now(tz):
            return node.now - timedelta(hours=2)

    with monkeypatch.context() as patch:
        patch.setattr("app.services.ingest.datetime", BeforeExpiry)
        node.ingest(packet)
    # La lectura actual conserva el mensaje original que se aceptó antes de vencer.
    assert node.client.get("/v1/reports").json()["items"][0]["message"] == packet["message"]


def test_ack_requires_a_stored_reception_and_reads_do_not_change_data(report_node):
    node = report_node
    packet = node.packet()
    node.ingest(packet)
    message_id = packet["message"]["id"]
    with Session(node.engine) as db:
        db.execute(delete(MessageReception))
        db.commit()
    detail = node.client.get(f"/v1/reports/{message_id}").json()
    assert detail["ack_node"] is False
    assert detail["reception_count"] == 0
    assert detail["first_received_at"] is detail["last_received_at"] is detail["min_hop_count"] is None
    assert node.client.get(f"/v1/reports/{message_id}/receptions").json() == {"items": [], "next_cursor": None}
    with Session(node.engine) as db:
        assert db.get(ReceivedMessage, message_id).message == packet["message"]
