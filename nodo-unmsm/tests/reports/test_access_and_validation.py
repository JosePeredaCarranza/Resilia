from uuid import uuid4

import pytest
from sqlalchemy.exc import OperationalError

from app.repositories import reports


@pytest.mark.parametrize("username,status", [
    ("operator", 200), ("admin", 200), ("member", 403), ("brigadist", 403),
    ("external", 403), ("inactive", 401), ("revoked", 401),
])
def test_all_queries_require_an_active_operator_or_admin(report_node, username, status):
    node = report_node
    packet = node.packet()
    node.ingest(packet)
    message_id = packet["message"]["id"]
    for path in ("", "/summary", f"/{message_id}", f"/{message_id}/receptions"):
        assert node.client.get(f"/v1/reports{path}", headers=node.headers(username)).status_code == status
        assert node.client.get(f"/v1/reports{path}", headers={"Authorization": ""}).status_code == 401


def test_logged_out_token_cannot_read_reports(report_node):
    node = report_node
    assert node.client.post("/v1/auth/logout").status_code == 204
    assert node.client.get("/v1/reports").status_code == 401


@pytest.mark.parametrize("params", [
    {"type": "OTRO"}, {"priority": "P0"}, {"origin_id": ""}, {"origin_id": "x" * 129},
    {"created_from": "2026-02-30T12:00:00Z"}, {"created_to": "2026-01-01"},
    {"created_from": "2026-01-01T00:00:00+00:00"},
    {"created_from": "2026-01-02T00:00:00Z", "created_to": "2026-01-01T00:00:00Z"},
    {"attention_status": "RESOLVED"},
])
def test_invalid_filters_are_rejected_for_list_and_summary(report_node, params):
    for path in ("/v1/reports", "/v1/reports/summary"):
        assert report_node.client.get(path, params=params).status_code == 422


@pytest.mark.parametrize("params", [{"limit": 0}, {"limit": 101}, {"limit": "a"}, {"cursor": ""}, {"cursor": "x" * 2049}])
def test_invalid_pagination_is_rejected(report_node, params):
    node = report_node
    for path in ("/v1/reports", f"/v1/reports/{uuid4()}/receptions"):
        assert node.client.get(path, params=params).status_code == 422


@pytest.mark.parametrize("function,suffix", [
    ("list_reports", ""), ("summarize_reports", "/summary"),
    ("get_report", "/{id}"), ("list_receptions", "/{id}/receptions"),
])
def test_read_failure_is_controlled_and_does_not_expose_database_details(report_node, monkeypatch, function, suffix):
    node = report_node
    packet = node.packet()
    node.ingest(packet)

    def fail(*args, **kwargs):
        raise OperationalError("sentencia-privada", None, RuntimeError("detalle-privado"))

    monkeypatch.setattr(reports, function, fail)
    response = node.client.get("/v1/reports" + suffix.format(id=packet["message"]["id"]))
    assert response.status_code == 503
    assert response.json() == {"detail": "No se pudieron consultar los reportes"}
