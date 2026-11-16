import base64
import json

import pytest


def collect_pages(client, path, limit, filters=None):
    params = {"limit": limit, **(filters or {})}
    items = []
    for _ in range(20):
        response = client.get(path, params=params)
        assert response.status_code == 200, response.text
        data = response.json()
        items.extend(data["items"])
        if data["next_cursor"] is None:
            return items
        params["cursor"] = data["next_cursor"]
    pytest.fail("La paginación no terminó")


def test_report_pages_break_timestamp_ties_without_duplicates(report_node):
    node = report_node
    packets = [node.packet(id=f"00000000-0000-4000-8000-{index:012x}", minutes=-index // 3) for index in range(1, 8)]
    node.ingest(*packets)
    node.ingest(packets[0])
    rows = collect_pages(node.client, "/v1/reports", 2)
    expected = sorted((packet["message"] for packet in packets), key=lambda m: (m["created_at"], m["id"]), reverse=True)
    assert [row["message"] for row in rows] == expected
    assert len({row["message"]["id"] for row in rows}) == 7


def test_cursor_keeps_filters_and_accepts_a_different_page_size(report_node):
    node = report_node
    node.ingest(node.packet(), node.packet(), node.packet(kind="INCIDENT", priority="P2"))
    response = node.client.get("/v1/reports", params={"type": "SOS", "limit": 1})
    cursor = response.json()["next_cursor"]
    assert cursor
    assert node.client.get("/v1/reports", params={"type": "INCIDENT", "cursor": cursor}).status_code == 400
    assert node.client.get("/v1/reports", params={"cursor": cursor}).status_code == 400
    following = node.client.get("/v1/reports", params={"type": "SOS", "limit": 10, "cursor": cursor})
    assert following.status_code == 200
    assert len(following.json()["items"]) == 1
    assert following.json()["next_cursor"] is None


def test_newer_insert_does_not_repeat_previous_reports(report_node):
    node = report_node
    packets = [node.packet(minutes=-index) for index in (3, 2, 1)]
    node.ingest(*packets)
    first = node.client.get("/v1/reports", params={"limit": 1}).json()
    new_packet = node.packet(minutes=0)
    node.ingest(new_packet)
    remaining = node.client.get("/v1/reports", params={"cursor": first["next_cursor"]}).json()
    assert {row["message"]["id"] for row in remaining["items"]} == {packet["message"]["id"] for packet in packets[:2]}
    fresh = node.client.get("/v1/reports").json()
    assert fresh["items"][0]["message"]["id"] == new_packet["message"]["id"]


def test_reception_pages_and_cursor_scope(report_node):
    node = report_node
    packet, other = node.packet(), node.packet()
    node.ingest(packet, other)
    for _ in range(4):
        node.ingest(packet)
    path = f"/v1/reports/{packet['message']['id']}/receptions"
    items = collect_pages(node.client, path, 2)
    assert len({row["receipt_id"] for row in items}) == 5
    assert [(row["accepted_at"], row["receipt_id"]) for row in items] == sorted(
        ((row["accepted_at"], row["receipt_id"]) for row in items), reverse=True,
    )
    cursor = node.client.get(path, params={"limit": 1}).json()["next_cursor"]
    assert node.client.get(f"/v1/reports/{other['message']['id']}/receptions", params={"cursor": cursor}).status_code == 400
    assert node.client.get("/v1/reports", params={"cursor": cursor}).status_code == 400
    report_cursor = node.client.get("/v1/reports", params={"limit": 1}).json()["next_cursor"]
    assert node.client.get(path, params={"cursor": report_cursor}).status_code == 400


@pytest.mark.parametrize("cursor", ["!inválido", "a", "eyJ4IjoxfQ", "e30", "bm8tanNvbg"])
def test_malformed_cursors_are_controlled(report_node, cursor):
    assert report_node.client.get("/v1/reports", params={"cursor": cursor}).status_code == 400


def test_unknown_cursor_version_is_rejected(report_node):
    node = report_node
    node.ingest(node.packet(), node.packet())
    token = node.client.get("/v1/reports", params={"limit": 1}).json()["next_cursor"]
    value = json.loads(base64.urlsafe_b64decode(token + "=" * (-len(token) % 4)))
    value["version"] = 2
    token = base64.urlsafe_b64encode(json.dumps(value).encode()).decode().rstrip("=")
    assert node.client.get("/v1/reports", params={"cursor": token}).status_code == 400
