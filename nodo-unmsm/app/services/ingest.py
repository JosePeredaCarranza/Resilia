from datetime import UTC, datetime
from uuid import uuid4

from sqlalchemy.orm import Session

from ..models import MessageReception
from ..repositories.central_outbox import enqueue
from ..repositories.messages import store_message
from ..schemas.messages import BatchResult, MessageBatch, MessageResult, packet_message_id
from .message_validation import validate_packet
from .mobile_sent import publish_sent_message
from .mobile_updates import publish_notice


def ingest_batch(db: Session, batch: MessageBatch, receiver_id: str, uploader_id: str) -> BatchResult:
    now = datetime.now(UTC)
    accepted_at = now.isoformat(timespec="seconds").replace("+00:00", "Z")
    results = []

    for raw_packet in batch.messages:
        packet = validate_packet(raw_packet, now)
        if isinstance(packet, str):
            results.append(MessageResult(
                message_id=packet_message_id(raw_packet), result="REJECTED", reason=packet,
            ))
            continue

        message_id = packet.message["id"]
        result = store_message(db, packet)
        if result == "ID_CONFLICT":
            results.append(MessageResult(message_id=message_id, result="REJECTED", reason=result))
            continue

        receipt_id = str(uuid4())
        db.add(MessageReception(
            receipt_id=receipt_id,
            message_id=message_id,
            batch_id=batch.batch_id,
            sender_id=batch.sender_id,
            hop_count=packet.hop_count,
            accepted_at=accepted_at,
        ))
        enqueue(db, message_id, packet.hop_count, accepted_at)
        if packet.message["type"] == "NOTICE":
            publish_notice(db, message_id)
        elif (packet.message["type"] in {"SOS", "INCIDENT", "CHECK_IN"}
              and packet.message["origin_id"] == uploader_id and packet.hop_count == 0):
            publish_sent_message(db, message_id, uploader_id, receipt_id)
        results.append(MessageResult(
            message_id=message_id,
            result=result,
            ack_scope="ACK_NODE",
            receipt_id=receipt_id,
            accepted_at=accepted_at,
        ))

    db.commit()
    return BatchResult(batch_id=batch.batch_id, receiver_id=receiver_id, results=results)
