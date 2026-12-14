import hashlib
import json
import struct
import socket
import ssl
from concurrent.futures import ThreadPoolExecutor

import pytest

from windows import identidad, receptor


class Link:
    def __init__(self, body, length=None):
        grant = hashlib.sha256(b"resilia:bt-upload:v1:test-only").digest()
        self.request = struct.pack("!4s32sI", b"RSL1", grant, len(body) if length is None else length) + body
        self.response = b""

    def settimeout(self, timeout):
        assert 0 < timeout <= 10

    def recv(self, n):
        size = min(n, 3)
        part, self.request = self.request[:size], self.request[size:]
        return part

    def sendall(self, data):
        self.response += data


def test_fragmented_frames_forward_only_the_node_reply(monkeypatch):
    body = '{"description":"Prueba · Perú"}'.encode()
    reply = json.dumps({"results": [{"result": "REJECTED"}]}).encode()

    def forward(port, grant, payload):
        assert port == 18551 and body == payload
        assert grant.hex() == "1508ab77ca9ea8d18092d7bc0cbe10f15fd4b818ed60aa21819a03bf2db55580"
        return reply

    monkeypatch.setattr(receptor, "send_to_node", forward)
    link = Link(body)
    receptor.handle(link, 18551)
    assert link.response == struct.pack("!I", len(reply)) + reply


@pytest.mark.parametrize("size", [0, 3, 262145, 0xFFFFFFFF])
def test_invalid_or_incomplete_frames_are_not_forwarded(monkeypatch, size):
    monkeypatch.setattr(receptor, "send_to_node", lambda *_: pytest.fail("invalid request reached the Node"))
    link = Link(b"{}", length=size)
    with pytest.raises((ConnectionError, ValueError)):
        receptor.handle(link, 18551)
    assert link.response == b""


def test_node_failure_cannot_generate_an_ack(monkeypatch):
    def unavailable(*_):
        raise ConnectionError("unavailable")

    monkeypatch.setattr(receptor, "send_to_node", unavailable)
    link = Link(b"{}")
    with pytest.raises(ConnectionError):
        receptor.handle(link, 18551)
    assert not link.response


def test_cleartext_never_reaches_node(tmp_path, monkeypatch):
    key = tmp_path / "server.pem"
    identidad.create_identity(key)
    monkeypatch.setattr(receptor, "send_to_node", lambda *_: pytest.fail("lote sin cifrar"))
    left, right = socket.socketpair()
    with left, right:
        left.sendall(Link(b"{}").request)
        with pytest.raises(ssl.SSLError):
            receptor.handle_secure(right, 18551, identidad.server_context(key))


def test_tls_batch_and_reply_match_original_payload(tmp_path, monkeypatch):
    key = tmp_path / "server.pem"
    identidad.create_identity(key)
    identity = identidad.service_id(key)
    assert identity.version == 4
    with pytest.raises(FileExistsError):
        identidad.create_identity(key)
    assert identidad.service_id(key) == identity
    client = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    client.load_verify_locations(cadata=identidad.public_certificate(key))
    body = b"a" * receptor.MAX_BATCH
    reply = b'{"results":[{"result":"ACCEPTED"}]}'

    def forward(port, grant, packet):
        assert (port, packet) == (18551, body)
        return reply

    monkeypatch.setattr(receptor, "send_to_node", forward)
    left, right = socket.socketpair()
    with left, right, ThreadPoolExecutor(max_workers=1) as worker:
        result = worker.submit(receptor.handle_secure, right, 18551, identidad.server_context(key))
        left.settimeout(5)
        with client.wrap_socket(left, server_hostname="Nodo RESILIA") as link:
            assert link.version() == "TLSv1.3"
            link.sendall(Link(body).request)
            with link.makefile("rb") as response:
                assert response.read(4) == struct.pack("!I", len(reply))
                assert response.read(len(reply)) == reply
        assert result.result(timeout=5) == 1
