"""Entrega lotes Bluetooth al Nodo local. Nunca almacena credenciales ni mensajes."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing, contextmanager
import http.client
import json
import socket
import subprocess
import struct
import threading
import time
from pathlib import Path

if __package__:
    from .rfcomm import listen
    from .identidad import IDENTITY, server_context, service_id
else:
    from rfcomm import listen
    from identidad import IDENTITY, server_context, service_id

MAX_BATCH = 256 * 1024
MAX_REPLY = 512 * 1024
MAGIC = b"RSL1"


def read_exact(conn, size, deadline):
    data = bytearray()
    while len(data) < size:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise TimeoutError
        conn.settimeout(remaining)
        chunk = conn.recv(size - len(data))
        if not chunk:
            raise ConnectionError("Lote incompleto")
        data.extend(chunk)
    return bytes(data)


def send_to_node(port, grant, body):
    # El teléfono no puede elegir el destino, los encabezados ni la ruta HTTP.
    with closing(http.client.HTTPConnection("127.0.0.1", port, timeout=5)) as node:
        node.request("POST", "/v1/messages/batch", body, {
            "Content-Type": "application/json", "Authorization": "Bluetooth " + grant.hex(),
        })
        with node.getresponse() as response:
            if response.status != 200:
                raise ConnectionError(f"Nodo HTTP {response.status}")
            reply = response.read(MAX_REPLY + 1)
            if not 0 < len(reply) <= MAX_REPLY:
                raise ValueError("Respuesta inválida")
            return reply


def handle(conn, port):
    """Devuelve exclusivamente el resultado que el Nodo emite después de persistir."""
    deadline = time.monotonic() + 10
    header = read_exact(conn, 40, deadline)
    magic, grant, size = struct.unpack("!4s32sI", header)
    if magic != MAGIC or not 0 < size <= MAX_BATCH:
        raise ValueError("Cabecera inválida")
    body = read_exact(conn, size, deadline)
    reply = send_to_node(port, grant, body)
    conn.settimeout(5)
    conn.sendall(struct.pack("!I", len(reply)) + reply)
    return len(json.loads(reply)["results"])


def handle_secure(conn, port, tls):
    """Nunca procesa un lote sin completar el intercambio TLS."""
    conn.settimeout(5)
    with tls.wrap_socket(conn, server_side=True) as protected:
        return handle(protected, port)


@contextmanager
def announce(uuid):
    publisher = subprocess.Popen(
        ["powershell.exe", "-NoProfile", "-NonInteractive", "-File",
         str(Path(__file__).with_name("anunciar.ps1")), "-Servicio", str(uuid)],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE, creationflags=subprocess.CREATE_NO_WINDOW,
    )
    try:
        state = publisher.stdout.readline().strip()
        if state == b"Started":
            print("Anuncio de proximidad BLE activo.", flush=True)
        else:
            print("Anuncio BLE no disponible. Android puede buscar el servicio por su dirección.", flush=True)
        yield
    finally:
        publisher.stdin.close()
        try:
            publisher.wait(timeout=4)
        except subprocess.TimeoutExpired:
            publisher.terminate()
            publisher.wait()
        publisher.stdout.close()


def serve(listener, port, tls):
    slots = threading.BoundedSemaphore(6)

    def receive(conn):
        try:
            with conn:
                count = handle_secure(conn, port, tls)
                print(f"Nodo respondió al lote de {count} mensaje(s).", flush=True)
        except (OSError, ValueError, http.client.HTTPException, KeyError) as exc:
            print(f"Entrega interrumpida ({type(exc).__name__}). Se reintentará en Android.", flush=True)
        finally:
            slots.release()

    with ThreadPoolExecutor(max_workers=6) as workers:
        while True:
            try:
                conn, _ = listener.accept()
            except (TimeoutError, ConnectionAbortedError, ConnectionResetError):
                continue
            except OSError as error:
                # Una desconexión del cliente no debe detener al resto de la comunidad.
                if getattr(error, "winerror", None) == 10064:
                    continue
                raise
            if slots.acquire(blocking=False):
                workers.submit(receive, conn)
            else:
                conn.close()


def main():
    parser = argparse.ArgumentParser(description="Recibir reportes RESILIA por Bluetooth en Windows")
    parser.add_argument("--puerto", type=int, default=8000, help="Puerto local del Nodo")
    parser.add_argument("--verificar", action="store_true", help="Comprobar el Nodo y el registro SDP y salir")
    args = parser.parse_args()
    with closing(http.client.HTTPConnection("127.0.0.1", args.puerto, timeout=4)) as node:
        node.request("GET", "/salud")
        with node.getresponse() as response:
            if response.status != 200 or json.loads(response.read(1024))["database"] != "connected":
                raise SystemExit("El Nodo o su base de datos no están disponibles.")
    if not IDENTITY.exists():
        raise SystemExit("Primero ejecuta python windows/identidad.py y compila la app.")
    tls = server_context(IDENTITY)
    uuid = service_id(IDENTITY)
    with listen(uuid) as listener, announce(uuid):
        print(f"RESILIA en {socket.gethostname()} · Bluetooth con TLS 1.3, canal {listener.getsockname()[1]} "
              f"· Nodo local {args.puerto}.", flush=True)
        if not args.verificar:
            serve(listener, args.puerto, tls)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
