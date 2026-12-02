from sqlalchemy import select
from sqlalchemy.orm import Session

from ..database import insert_for
from ..models import ReceivedMessage
from ..services.message_validation import ValidPacket


def store_messages(db: Session, packets: dict[int, ValidPacket]) -> dict[int, str]:
    if not packets:
        return {}
    first_by_id = {}
    for index, packet in packets.items():
        first_by_id.setdefault(packet.message["id"], (index, packet))
    ordered_ids = sorted(first_by_id)
    entries = []
    for message_id in ordered_ids:
        _, packet = first_by_id[message_id]
        entries.append(dict(
            id=message_id,
            message=packet.message,
            content_hash=packet.content_hash,
            canonical_content=packet.canonical_content,
            authenticity=packet.authenticity,
        ))
    inserted = set(db.scalars(insert_for(db, ReceivedMessage).values(entries)
        .on_conflict_do_nothing(index_elements=[ReceivedMessage.id])
        .returning(ReceivedMessage.id)))
    known = {
        message_id: (value.content_hash, value.canonical_content)
        for message_id, (_, value) in first_by_id.items() if message_id in inserted
    }
    missing = set(ordered_ids) - inserted
    if missing:
        known.update({
            key: (digest, content)
            for key, digest, content in db.execute(select(
                ReceivedMessage.id, ReceivedMessage.content_hash, ReceivedMessage.canonical_content,
            ).where(ReceivedMessage.id.in_(missing)))
        })
    results = {}
    for index, packet in packets.items():
        message_id = packet.message["id"]
        if (packet.content_hash, packet.canonical_content) != known[message_id]:
            results[index] = "ID_CONFLICT"
        else:
            results[index] = "ACCEPTED" if message_id in inserted and first_by_id[message_id][0] == index else "ALREADY_PRESENT"
    return results
