from typing import Literal

from sqlalchemy.orm import Session

from ..database import insert_for
from ..models import ReceivedMessage
from ..services.message_validation import ValidPacket


def store_message(
    db: Session, packet: ValidPacket,
) -> Literal["ACCEPTED", "ALREADY_PRESENT", "ID_CONFLICT"]:
    message_id = packet.message["id"]
    statement = (
        insert_for(db, ReceivedMessage)
        .values(
            id=message_id,
            message=packet.message,
            content_hash=packet.content_hash,
            canonical_content=packet.canonical_content,
            authenticity=packet.authenticity,
        )
        .on_conflict_do_nothing(index_elements=[ReceivedMessage.id])
        .returning(ReceivedMessage.id)
    )
    if db.execute(statement).scalar_one_or_none() is not None:
        return "ACCEPTED"

    stored = db.get(ReceivedMessage, message_id)
    if stored.content_hash == packet.content_hash and stored.canonical_content == packet.canonical_content:
        return "ALREADY_PRESENT"
    return "ID_CONFLICT"
