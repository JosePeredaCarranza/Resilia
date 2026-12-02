from datetime import UTC, datetime
from uuid import uuid4

from sqlalchemy import insert
from sqlalchemy.orm import Session

from ..models import MessageReception, MobileCommunityAlert, MobileSyncUpdate
from ..repositories.central_outbox import enqueue_batch
from ..repositories.messages import store_messages
from ..schemas.messages import BatchResult, MessageBatch, MessageResult, packet_message_id
from .community_alerts import COMMUNITY_TYPES, alert_changes, community_publication
from .message_validation import validate_packet
from .mobile_sent import sent_publication, update_receipt_revisions
from .mobile_updates import publish_rows


def ingest_batch(db: Session, batch: MessageBatch, receiver_id: str, uploader_id: str) -> BatchResult:
    now = datetime.now(UTC)
    accepted_at = now.isoformat(timespec="seconds").replace("+00:00", "Z")
    results = {}
    valid_packets = {}

    for index, raw_packet in enumerate(batch.messages):
        packet = validate_packet(raw_packet, now)
        if isinstance(packet, str):
            results[index] = MessageResult(
                message_id=packet_message_id(raw_packet), result="REJECTED", reason=packet,
            )
            continue
        valid_packets[index] = packet

    # Los lotes de distintos teléfonos pueden incluir los mismos UUID en otro orden.
    receptions = []
    minimum_hops = {}
    publications = []
    for index, result in store_messages(db, valid_packets).items():
        packet = valid_packets[index]
        message_id = packet.message["id"]
        if result == "ID_CONFLICT":
            results[index] = MessageResult(message_id=message_id, result="REJECTED", reason=result)
            continue

        receipt_id = str(uuid4())
        receptions.append(dict(
            receipt_id=receipt_id,
            message_id=message_id,
            batch_id=batch.batch_id,
            sender_id=batch.sender_id,
            hop_count=packet.hop_count,
            accepted_at=accepted_at,
        ))
        minimum_hops[message_id] = min(minimum_hops.get(message_id, packet.hop_count), packet.hop_count)
        results[index] = MessageResult(
            message_id=message_id,
            result=result,
            ack_scope="ACK_NODE",
            receipt_id=receipt_id,
            accepted_at=accepted_at,
        )

        if packet.message["type"] in COMMUNITY_TYPES:
            publications.append(community_publication(packet.message, accepted_at))
        if packet.message["type"] == "NOTICE":
            publications.append((MobileSyncUpdate, MobileSyncUpdate.message_id, {"message_id": message_id}))
        elif (packet.message["type"] in {"SOS", "INCIDENT", "CHECK_IN"}
              and packet.message["origin_id"] == uploader_id and packet.hop_count == 0):
            publications.append(sent_publication(message_id, uploader_id, receipt_id))

    published = set()
    if receptions:
        db.execute(insert(MessageReception), receptions)
        enqueue_batch(db, minimum_hops, accepted_at)
        # El contador de publicación se bloquea después de escribir y reservar las filas por UUID.
        published = publish_rows(db, publications)
        update_receipt_revisions(db, list(minimum_hops))
    db.commit()
    if MobileCommunityAlert in published:
        alert_changes.publish()
    return BatchResult(batch_id=batch.batch_id, receiver_id=receiver_id,
                       results=[results[index] for index in range(len(batch.messages))])
