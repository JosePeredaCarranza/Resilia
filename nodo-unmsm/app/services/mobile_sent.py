from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..database import insert_for
from ..models import MessageReception, MobileSentMessage, ReceivedMessage
from .mobile_updates import cursor_for, cursor_position, next_mobile_sequence


def publish_sent_message(db: Session, message_id: str, owner_id: str, receipt_id: str) -> None:
    if db.scalar(select(MobileSentMessage.sequence).where(MobileSentMessage.message_id == message_id)) is not None:
        return
    # La recepción debe existir antes de enlazar el acuse.
    db.flush()
    db.execute(insert_for(db, MobileSentMessage).values(
        sequence=next_mobile_sequence(db), owner_id=owner_id, message_id=message_id, receipt_id=receipt_id,
    ).on_conflict_do_nothing(index_elements=[MobileSentMessage.message_id]))


def sent_page(db: Session, cursor: str | None, limit: int, owner_id: str, node_id: str) -> dict:
    stream = f"sent:{owner_id}"
    after = cursor_position(cursor, stream)
    if after > 0:
        maximum = db.scalar(select(func.max(MobileSentMessage.sequence))
            .where(MobileSentMessage.owner_id == owner_id)) or 0
        if after > maximum:
            raise ValueError("Cursor posterior al historial disponible")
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
    }
