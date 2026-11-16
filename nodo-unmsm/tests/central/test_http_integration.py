import json
import socket
import sqlite3
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from uuid import uuid4

import rfc8785

from app.core.central_config import CentralConfig
from app.services.central_client import CentralClient
from app.services.central_sync import CentralSynchronizer


def test_lost_http_response_and_worker_restart_do_not_duplicate_central_message(node, tmp_path):
    database = tmp_path / "test-central.db"
    with sqlite3.connect(database) as db:
        db.execute("CREATE TABLE messages (id TEXT PRIMARY KEY, body BLOB NOT NULL, receipt_id TEXT NOT NULL)")
    state = {"lose_response": True, "calls": 0}

    class CentralFixture(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_POST(self):
            assert self.path == "/central/v1/messages/batch"
            assert self.headers["Authorization"] == "Bearer central-test-token"
            batch = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            state["calls"] += 1
            results = []
            with sqlite3.connect(database) as db:
                for packet in batch["messages"]:
                    message = packet["message"]
                    stored = db.execute("SELECT body, receipt_id FROM messages WHERE id=?", (message["id"],)).fetchone()
                    if stored:
                        assert stored[0] == rfc8785.dumps(message)
                        receipt, result = stored[1], "ALREADY_PRESENT"
                    else:
                        receipt, result = str(uuid4()), "ACCEPTED"
                        db.execute("INSERT INTO messages VALUES (?, ?, ?)", (message["id"], rfc8785.dumps(message), receipt))
                    results.append({"message_id": message["id"], "result": result, "ack_scope": "ACK_CENTRAL",
                                    "receipt_id": receipt, "accepted_at": node.utc()})
            # El commit real ocurre antes de simular la respuesta perdida.
            if state["lose_response"]:
                state["lose_response"] = False
                self.connection.shutdown(socket.SHUT_RDWR)
                self.connection.close()
                return
            body = json.dumps({"protocol_version": 1, "batch_id": batch["batch_id"],
                               "receiver_id": "central-prueba", "results": results}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    server = ThreadingHTTPServer(("127.0.0.1", 0), CentralFixture)
    thread = Thread(target=server.serve_forever, daemon=True)
    thread.start()
    config = CentralConfig(f"http://127.0.0.1:{server.server_port}/central", "central-test-token", "central-prueba", "nodo-prueba")
    packet = node.packet()
    node.ingest(packet)
    try:
        first_client = CentralClient(config)
        try:
            assert CentralSynchronizer(node.sessions, first_client, lambda: node.now).run_once().retrying == 1
        finally:
            first_client.close()
        assert node.row(packet["message"]["id"]).ack_scope is None
        node.engine.dispose()
        node.now += 5
        restarted_client = CentralClient(config)
        try:
            assert CentralSynchronizer(node.sessions, restarted_client, lambda: node.now).run_once().delivered == 1
        finally:
            restarted_client.close()
        row = node.row(packet["message"]["id"])
        assert row.attempts == 2 and row.ack_scope == "ACK_CENTRAL"
        with sqlite3.connect(database) as db:
            assert db.execute("SELECT COUNT(*) FROM messages").fetchone()[0] == 1
            assert db.execute("SELECT receipt_id FROM messages").fetchone()[0] == row.central_receipt_id
        assert state["calls"] == 2
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)
