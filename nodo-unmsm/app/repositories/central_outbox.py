from dataclasses import dataclass
from datetime import UTC, datetime
from typing import Any
from uuid import uuid4

from sqlalchemy import case, func, select, update
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.orm import Session

from ..models import CentralOutbox, MessageReception, ReceivedMessage


LEASE_SECONDS = 120


def utc_string(timestamp: int) -> str:
    return datetime.fromtimestamp(timestamp, UTC).isoformat(timespec="seconds").replace("+00:00", "Z")


def enqueue(db: Session, message_id: str, hop_count: int, accepted_at: str) -> None:
    insert = sqlite_insert if db.get_bind().dialect.name == "sqlite" else postgres_insert
    db.execute(insert(CentralOutbox).values(
        message_id=message_id, min_hop_count=hop_count, enqueued_at=accepted_at,
    ).on_conflict_do_update(
        index_elements=[CentralOutbox.message_id],
        set_={"min_hop_count": case((CentralOutbox.min_hop_count > hop_count, hop_count), else_=CentralOutbox.min_hop_count)},
    ))


def backfill(db: Session) -> None:
    """Recupera aceptados anteriores con recepción, sin reabrir filas ya procesadas."""
    source = select(
        ReceivedMessage.id, func.min(MessageReception.hop_count), func.min(MessageReception.accepted_at),
    ).join(MessageReception, MessageReception.message_id == ReceivedMessage.id)
    source = source.outerjoin(CentralOutbox, CentralOutbox.message_id == ReceivedMessage.id)
    source = source.where(CentralOutbox.message_id.is_(None)).group_by(ReceivedMessage.id)
    insert = sqlite_insert if db.get_bind().dialect.name == "sqlite" else postgres_insert
    db.execute(insert(CentralOutbox).from_select(
        ["message_id", "min_hop_count", "enqueued_at"], source,
    ).on_conflict_do_nothing(index_elements=[CentralOutbox.message_id]))


@dataclass(frozen=True)
class ClaimedMessage:
    id: str
    packet: dict[str, Any]
    attempts: int


@dataclass(frozen=True)
class ClaimedBatch:
    id: str
    messages: list[ClaimedMessage]

    def payload(self, node_id: str) -> dict:
        return {"protocol_version": 1, "batch_id": self.id, "sender_id": node_id,
                "messages": [item.packet for item in self.messages]}


def claim_batch(db: Session, now: int) -> ClaimedBatch:
    batch_id = str(uuid4())
    eligible = (
        CentralOutbox.state == "PENDING", CentralOutbox.next_attempt_at <= now,
        CentralOutbox.lease_until <= now,
    )
    query = select(CentralOutbox.message_id).join(ReceivedMessage).where(*eligible)
    query = query.order_by(ReceivedMessage.message["priority"].as_string(), CentralOutbox.enqueued_at, CentralOutbox.message_id)
    candidates = db.scalars(query.limit(50)).all()
    messages = []
    for message_id in candidates:
        claimed = db.execute(update(CentralOutbox).where(CentralOutbox.message_id == message_id, *eligible).values(
            lease_token=batch_id, lease_until=now + LEASE_SECONDS, attempts=CentralOutbox.attempts + 1,
        ).returning(CentralOutbox.min_hop_count, CentralOutbox.attempts)).first()
        if claimed is not None:
            message = db.get(ReceivedMessage, message_id).message
            messages.append(ClaimedMessage(message_id, {"message": message, "transit": {"hop_count": claimed[0]}}, claimed[1]))
    return ClaimedBatch(batch_id, messages)


def reject_expired(db: Session, now: int) -> int:
    expired = select(ReceivedMessage.id).where(ReceivedMessage.message["expires_at"].as_string() <= utc_string(now))
    result = db.execute(update(CentralOutbox).where(
        CentralOutbox.state == "PENDING", CentralOutbox.lease_until <= now, CentralOutbox.message_id.in_(expired),
    ).values(state="REJECTED", last_error="EXPIRED", lease_token=None, lease_until=0))
    return result.rowcount


def finish(db: Session, batch_id: str, message_id: str, **values) -> bool:
    result = db.execute(update(CentralOutbox).where(
        CentralOutbox.message_id == message_id, CentralOutbox.state == "PENDING", CentralOutbox.lease_token == batch_id,
    ).values(lease_token=None, lease_until=0, **values))
    return result.rowcount == 1


def retry(db: Session, batch_id: str, message: ClaimedMessage, now: int, error: str) -> bool:
    delay = min(300, 5 * 2 ** min(message.attempts - 1, 6))
    return finish(db, batch_id, message.id, next_attempt_at=now + delay, last_error=error)
