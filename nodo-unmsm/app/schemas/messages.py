import json
import re
from pathlib import Path
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field
from jsonschema import Draft202012Validator


SCHEMA_PATH = (
    Path(__file__).resolve().parents[3] / "docs" / "protocols" / "resilia-packet-v1.schema.json"
)
PACKET_SCHEMA = json.loads(SCHEMA_PATH.read_text(encoding="utf-8"))
PACKET_VALIDATOR = Draft202012Validator(PACKET_SCHEMA)
UUID4_PATTERN = PACKET_SCHEMA["$defs"]["uuid"]["pattern"]
MAX_BATCH_BYTES = 256 * 1024
MAX_MESSAGE_BYTES = 4 * 1024


class MessageBatch(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    protocol_version: int
    batch_id: Annotated[str, Field(pattern=UUID4_PATTERN)]
    sender_id: Annotated[str, Field(min_length=1, max_length=128)]
    messages: Annotated[list[object], Field(max_length=50)]


class MessageResult(BaseModel):
    message_id: str | None = None
    result: Literal["ACCEPTED", "ALREADY_PRESENT", "REJECTED"]
    reason: str | None = None
    ack_scope: Literal["ACK_NODE"] | None = None
    receipt_id: str | None = None
    accepted_at: str | None = None


class BatchResult(BaseModel):
    protocol_version: Literal[1] = 1
    batch_id: str
    receiver_id: str
    results: list[MessageResult]


def packet_message_id(packet: object) -> str | None:
    message = packet.get("message") if isinstance(packet, dict) else None
    message_id = message.get("id") if isinstance(message, dict) else None
    if isinstance(message_id, str) and re.fullmatch(UUID4_PATTERN, message_id):
        return message_id
    return None
