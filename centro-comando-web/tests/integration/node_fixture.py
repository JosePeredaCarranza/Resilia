import argparse
import json
import socket
import sys
from pathlib import Path

import uvicorn


parser = argparse.ArgumentParser()
parser.add_argument("--node-path", required=True)
parser.add_argument("--ready-file", required=True)
args = parser.parse_args()
sys.path.insert(0, str(Path(args.node_path).resolve()))

from app.database import SessionLocal, initialize_database
from app.main import create_app
from app.models import User
from app.security import hash_password


initialize_database()
with SessionLocal() as db:
    for username, role in [("operador-prueba", "OPERATOR"), ("miembro-prueba", "UNIVERSITY_USER")]:
        db.add(User(username=username, password_hash=hash_password("clave-de-prueba-integracion"), role=role))
    db.commit()

app = create_app()
with socket.socket() as listener:
    listener.bind(("127.0.0.1", 0))
    listener.listen(128)
    port = listener.getsockname()[1]
    Path(args.ready_file).write_text(json.dumps({"baseUrl": f"http://127.0.0.1:{port}"}), encoding="utf-8")
    server = uvicorn.Server(uvicorn.Config(app, log_level="error", access_log=False))
    server.run(sockets=[listener])
