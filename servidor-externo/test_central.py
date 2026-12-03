from datetime import UTC, datetime, timedelta
from uuid import uuid4

from fastapi.testclient import TestClient

from app.core.central_grant import issue_grant
from central import create_app


def test_direct_mobile_receipt_survives_restart_and_relay_reuses_it(tmp_path, monkeypatch):
    monkeypatch.setenv("RESILIA_CENTRAL_MOBILE_KEY", "test-only-credential-for-direct-upload")
    url = f"sqlite:///{tmp_path / 'central.db'}"
    receiver, node_token = "central-prueba", "test-only-token-for-the-node-ingress"
    owner = str(uuid4())
    grant, _ = issue_grant(owner, receiver)
    now = datetime.now(UTC).replace(microsecond=0)
    message = {
        "protocol_version": 1, "id": str(uuid4()), "origin_id": owner, "type": "SOS", "priority": "P1",
        "created_at": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "expires_at": (now + timedelta(hours=1)).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "max_hops": 8, "payload": {"description": "Prueba"}, "signature": None,
    }
    batch = {"protocol_version": 1, "batch_id": str(uuid4()), "sender_id": "android-qa",
             "messages": [{"message": message, "transit": {"hop_count": 0}}]}

    with TestClient(create_app(url, receiver, node_token)) as client:
        assert client.post("/v1/messages/batch", json=batch).status_code == 401
        other_grant, _ = issue_grant(str(uuid4()), receiver)
        rejected = client.post("/v1/messages/batch", json=batch, headers={"Authorization": f"Bearer {other_grant}"})
        assert rejected.json()["results"][0]["reason"] == "UNAUTHORIZED"
        accepted = client.post("/v1/messages/batch", json=batch, headers={"Authorization": f"Bearer {grant}"})
        assert accepted.status_code == 200, accepted.text
        receipt = accepted.json()["results"][0]
        assert receipt["result"] == "ACCEPTED" and receipt["ack_scope"] == "ACK_CENTRAL"

    with TestClient(create_app(url, receiver, node_token)) as client:
        batch["batch_id"] = str(uuid4())
        batch["messages"][0]["transit"]["hop_count"] = 1
        replay = client.post("/v1/messages/batch", json=batch, headers={"Authorization": f"Bearer {node_token}"})
        assert replay.json()["results"][0] == {**receipt, "result": "ALREADY_PRESENT"}
