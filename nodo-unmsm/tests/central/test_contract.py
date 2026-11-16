import httpx
import pytest

from app.core.central_config import CentralConfig


@pytest.mark.parametrize("url", [
    "", "http://central.example", "https://usuario:clave@central.example", "https://central.example?token=x",
    "https://central.example#x", "ftp://central.example", "https://central.example:invalido",
])
def test_invalid_configuration_does_not_enable_a_destination(url):
    with pytest.raises(ValueError):
        CentralConfig(url, "token-prueba", "central-prueba", "nodo-prueba")


def test_configuration_requires_token_and_distinct_identities_and_hides_token_in_repr(monkeypatch):
    for token, receiver, node in [("", "central", "nodo"), ("token\nmal", "central", "nodo"),
                                  ("token", "", "nodo"), ("token", "nodo", "nodo")]:
        with pytest.raises(ValueError):
            CentralConfig("https://central.example", token, receiver, node)
    monkeypatch.delenv("RESILIA_CENTRAL_URL", raising=False)
    with pytest.raises(ValueError):
        CentralConfig.from_env()
    assert "secreto-de-prueba" not in repr(CentralConfig("https://central.example", "secreto-de-prueba", "central", "nodo"))


@pytest.mark.parametrize("body", [
    b'{"protocol_version":1,"protocol_version":1}', b'not-json', b'{"results": [NaN]}', b"x" * (256 * 1024 + 1),
])
def test_corrupt_or_oversized_responses_leave_messages_pending(node, body):
    packet = node.packet()
    node.ingest(packet)
    assert node.worker(lambda request: httpx.Response(200, content=body)).run_once().retrying == 1
    assert node.row(packet["message"]["id"]).ack_scope is None


def test_cli_without_destination_stops_before_accessing_the_database(monkeypatch):
    from app import sync_central

    def forbidden():
        pytest.fail("No debe acceder a la base ni enviar sin configuración")

    monkeypatch.setenv("RESILIA_CENTRAL_URL", "")
    monkeypatch.setattr("sys.argv", ["sync_central", "--once"])
    monkeypatch.setattr(sync_central, "initialize_database", forbidden)
    with pytest.raises(SystemExit) as error:
        sync_central.main()
    assert error.value.code == 2


def test_cli_once_executes_one_batch_without_exposing_credentials(node, monkeypatch, capsys):
    import json
    from app import sync_central

    node.ingest(node.packet())
    client = node.worker().client
    monkeypatch.setattr("sys.argv", ["sync_central", "--once"])
    monkeypatch.setattr(sync_central.CentralConfig, "from_env", lambda: client.config)
    monkeypatch.setattr(sync_central, "initialize_database", lambda: None)
    monkeypatch.setattr(sync_central, "SessionLocal", node.sessions)
    monkeypatch.setattr(sync_central, "CentralClient", lambda config: client)
    sync_central.main()
    output = capsys.readouterr().out
    assert json.loads(output) == {"claimed": 1, "delivered": 1, "rejected": 0, "retrying": 0}
    assert "central-test-token" not in output
