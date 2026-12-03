import base64
from datetime import UTC, datetime, timedelta
import hashlib
import os
from pathlib import Path

from cryptography.hazmat.primitives.serialization import load_pem_private_key
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
import rfc8785


def encode(value: bytes) -> str:
    return base64.urlsafe_b64encode(value).decode("ascii").rstrip("=")


def now_utc() -> str:
    return datetime.now(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")


class InstitutionalSigner:
    def __init__(self, key: Ed25519PrivateKey):
        self._key = key
        self.raw_public_key = key.public_key().public_bytes_raw()
        self.key_id = "nodo-" + hashlib.sha256(self.raw_public_key).hexdigest()

    @classmethod
    def configured(cls) -> "InstitutionalSigner | None":
        file = os.getenv("RESILIA_SIGNING_KEY_FILE", "").strip()
        if not file:
            return None
        key = load_pem_private_key(Path(file).read_bytes(), password=None)
        if not isinstance(key, Ed25519PrivateKey):
            raise ValueError("Se requiere una clave Ed25519")
        return cls(key)

    def public_entry(self) -> dict:
        return {
            "keyId": self.key_id,
            "rawPublicKeyBase64Url": encode(self.raw_public_key),
            "issuerRole": "NODE_INSTITUTIONAL",
            "allowedTypes": ["NOTICE", "DELIVERY_RECEIPT"],
            "allowedReceiptScopes": ["ACK_NODE", "ACK_CENTRAL"],
            "revoked": False,
        }

    def sign(self, message: dict) -> dict:
        return {**message, "signature": {
            "algorithm": "Ed25519", "key_id": self.key_id,
            "value": encode(self._key.sign(rfc8785.dumps(message))),
        }}

    def peer_certificate(self, peer_id: str, public_key: str) -> dict:
        certificate = {"peer_id": peer_id, "public_key": public_key, "key_id": self.key_id,
                       "issued_at": int(datetime.now(UTC).timestamp())}
        signed = b"resilia-peer-certificate-v1\n" + rfc8785.dumps(certificate)
        return {**certificate, "signature": encode(self._key.sign(signed))}

    def receipt(self, origin: str, report_id: str, receipt: dict) -> dict | None:
        accepted = datetime.fromisoformat(receipt["accepted_at"])
        expiry = accepted + timedelta(days=30)
        if expiry <= datetime.now(UTC):
            return None
        message = self.sign(dict(
            protocol_version=1, id=receipt["receipt_id"], origin_id=origin,
            type="DELIVERY_RECEIPT", priority="P3", created_at=receipt["accepted_at"],
            expires_at=expiry.isoformat(timespec="seconds").replace("+00:00", "Z"),
            max_hops=1, payload={"message_id": report_id, **receipt},
        ))
        return {"message": message, "transit": {"hop_count": 1}}


def optional_signer() -> InstitutionalSigner | None:
    try:
        return InstitutionalSigner.configured()
    except (ValueError, OSError):
        return None
