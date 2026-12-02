import base64
import binascii
import hashlib
from dataclasses import dataclass
from datetime import datetime
from typing import Any

import rfc8785

from ..schemas.messages import MAX_MESSAGE_BYTES, PACKET_VALIDATOR, packet_message_id


@dataclass(frozen=True)
class ValidPacket:
    message: dict[str, Any]
    hop_count: int
    content_hash: str
    canonical_content: bytes
    authenticity: str


def valid_signature_encoding(value: str) -> bool:
    try:
        signature = base64.urlsafe_b64decode(value + "=" * (-len(value) % 4))
    except binascii.Error:
        return False
    return len(signature) == 64 and base64.urlsafe_b64encode(signature).decode().rstrip("=") == value


def validate_packet(packet: object, now: datetime) -> ValidPacket | str:
    message = packet.get("message") if isinstance(packet, dict) else None
    version = message.get("protocol_version") if isinstance(message, dict) else None
    if type(version) is int and version != 1:
        return "UNSUPPORTED_VERSION"

    error = next(PACKET_VALIDATOR.iter_errors(packet), None)
    if error:
        if tuple(error.absolute_path)[:2] == ("message", "signature"):
            return "INVALID_SIGNATURE"
        return "INVALID_FORMAT"

    if packet_message_id(packet) is None:
        return "INVALID_FORMAT"

    try:
        created_at = datetime.fromisoformat(message["created_at"])
        expires_at = datetime.fromisoformat(message["expires_at"])
        canonical_content = rfc8785.dumps({
            key: value for key, value in message.items() if key != "signature"
        })
        signature_field = rfc8785.dumps({"signature": message["signature"]})
        # Al unir dos objetos canónicos se quitan dos llaves y se agrega una coma.
        message_size = len(canonical_content) + len(signature_field) - 1
    except (ValueError, RecursionError):
        return "INVALID_FORMAT"

    if message_size > MAX_MESSAGE_BYTES:
        return "PAYLOAD_TOO_LARGE"
    if expires_at <= created_at:
        return "INVALID_FORMAT"
    if expires_at <= now:
        return "EXPIRED"
    hop_count = packet["transit"]["hop_count"]
    if hop_count > message["max_hops"]:
        return "HOP_LIMIT"

    signature = message["signature"]
    if signature is not None and not valid_signature_encoding(signature["value"]):
        return "INVALID_SIGNATURE"
    if message["type"] == "DELIVERY_RECEIPT":
        return "UNAUTHORIZED"

    return ValidPacket(
        message=message,
        hop_count=hop_count,
        content_hash=hashlib.sha256(canonical_content).hexdigest(),
        canonical_content=canonical_content,
        authenticity="UNVERIFIED" if signature is None else "UNVERIFIED_KEY",
    )
