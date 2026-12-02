from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..database import insert_for
from ..models import MessageReception, MobileReceiptRevision, MobileSentMessage, ReceivedMessage, User
from .mobile_updates import cursor_for, cursor_position


def sent_publication(message_id: str, owner_id: str, receipt_id: str) -> tuple:
    return MobileSentMessage, MobileSentMessage.message_id, {
        "message_id": message_id, "owner_id": owner_id, "receipt_id": receipt_id,
    }


def update_receipt_revisions(db: Session, message_ids: list[str]) -> None:
    if not message_ids:
        return
    origin = ReceivedMessage.message["origin_id"].as_string()
    owners = db.scalars(select(User.id).join(ReceivedMessage, User.id == origin)
        .where(ReceivedMessage.id.in_(message_ids)).distinct().order_by(User.id)).all()
    if owners:
        statement = insert_for(db, MobileReceiptRevision).values([
            {"owner_id": owner, "revision": str(uuid4())} for owner in owners
        ])
        db.execute(statement.on_conflict_do_update(
            index_elements=[MobileReceiptRevision.owner_id],
            set_={"revision": statement.excluded.revision},
        ))


def sent_page(db: Session, cursor: str | None, limit: int, owner_id: str, node_id: str) -> dict:
    stream = f"sent:{owner_id}"
    after = cursor_position(cursor, stream)
    revision = db.scalar(select(MobileReceiptRevision.revision).where(MobileReceiptRevision.owner_id == owner_id)) or "0"
    if after > 0:
        maximum = db.scalar(select(func.max(MobileSentMessage.sequence))
            .where(MobileSentMessage.owner_id == owner_id)) or 0
        if after > maximum:
            raise ValueError("Cursor posterior al historial disponible")
        if after == maximum:
            return {"protocol_version": 1, "items": [], "next_cursor": cursor_for(after, stream),
                    "has_more": False, "receipt_revision": revision}
    rows = db.execute(select(MobileSentMessage.sequence, ReceivedMessage.message, MessageReception)
        .join(ReceivedMessage, ReceivedMessage.id == MobileSentMessage.message_id)
        .join(MessageReception, MessageReception.receipt_id == MobileSentMessage.receipt_id)
        .where(MobileSentMessage.owner_id == owner_id, MobileSentMessage.sequence > after)
        .order_by(MobileSentMessage.sequence).limit(limit + 1)).all()
    page = rows[:limit]
    return {
        "protocol_version": 1,
        "items": [{
            "packet": {"message": message, "transit": {"hop_count": receipt.hop_count}},
            "node": {"scope": "ACK_NODE", "receiver_id": node_id,
                     "receipt_id": receipt.receipt_id, "accepted_at": receipt.accepted_at},
        } for _, message, receipt in page],
        "next_cursor": cursor_for(page[-1][0] if page else after, stream),
        "has_more": len(rows) > limit,
        "receipt_revision": revision,
    }
from uuid import uuid4
