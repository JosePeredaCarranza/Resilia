"""Identidad TLS privada del receptor. Solo la dirección y el certificado van al APK."""
import base64
from datetime import UTC, datetime, timedelta
import hashlib
from pathlib import Path
import socket
import ssl
from uuid import UUID

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

IDENTITY = Path.home() / "AppData/Local/Resilia/receptor/identidad.pem"
DIRECTORY = Path(__file__).resolve().parents[2] / "android/nodos.local"


def create_identity(path):
    key = ec.generate_private_key(ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Nodo RESILIA")])
    now = datetime.now(UTC)
    cert = (x509.CertificateBuilder()
            .subject_name(name).issuer_name(name).public_key(key.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - timedelta(days=1))
            .not_valid_after(now + timedelta(days=3650))
            .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
            .add_extension(x509.ExtendedKeyUsage([x509.oid.ExtendedKeyUsageOID.SERVER_AUTH]), critical=False)
            .sign(key, hashes.SHA256()))
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("xb") as pem:
        pem.write(key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                                    serialization.NoEncryption()))
        pem.write(cert.public_bytes(serialization.Encoding.PEM))


def public_certificate(path):
    return x509.load_pem_x509_certificate(path.read_bytes()).public_bytes(serialization.Encoding.DER)


def service_id(path):
    # UUID específico de esta instalación. Un anuncio por sí solo nunca acredita al Nodo.
    return UUID(bytes=hashlib.sha256(public_certificate(path)).digest()[:16], version=4)


def server_context(path):
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_3
    context.num_tickets = 0
    context.load_cert_chain(path)
    return context


def prepare():
    with socket.socket(socket.AF_BLUETOOTH, socket.SOCK_STREAM, socket.BTPROTO_RFCOMM) as radio:
        radio.bind(("00:00:00:00:00:00", 0xFFFFFFFF))
        address = radio.getsockname()[0].upper()
    if address == "00:00:00:00:00:00":
        raise SystemExit("Activa el adaptador Bluetooth de Windows.")
    if not IDENTITY.exists():
        create_identity(IDENTITY)
    server_context(IDENTITY)
    cert = base64.b64encode(public_certificate(IDENTITY)).decode("ascii")
    entries = DIRECTORY.read_text(encoding="ascii").splitlines() if DIRECTORY.exists() else []
    # Si se cambia de adaptador, se conserva la identidad y se actualiza solo su dirección.
    others = [e for e in entries if e and not e.startswith(address + " ") and not e.endswith(" " + cert)]
    DIRECTORY.write_text("\n".join([*others, f"{address} {cert}"]) + "\n", encoding="ascii")
    print("Identidad preparada. Compila Android con el directorio público de esta instalación.")


if __name__ == "__main__":
    prepare()
