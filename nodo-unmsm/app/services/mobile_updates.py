import base64
import json
import re

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..database import insert_for
from ..models import MessageReception, MobileSyncCounter, MobileSyncUpdate, ReceivedMessage


def publish_notice(db: Session, message_id: str) -> None:
    if db.scalar(select(MobileSyncUpdate.sequence).where(MobileSyncUpdate.message_id == message_id)) is not None:
        return
    db.execute(insert_for(db, MobileSyncUpdate).values(sequence=next_mobile_sequence(db), message_id=message_id)
        .on_conflict_do_nothing(index_elements=[MobileSyncUpdate.message_id]))


def next_mobile_sequence(db: Session) -> int:
    # El bloqueo del contador mantiene el orden de confirmación de las publicaciones.
    return db.execute(insert_for(db, MobileSyncCounter).values(id=1, value=1).on_conflict_do_update(
        index_elements=[MobileSyncCounter.id], set_={"value": MobileSyncCounter.value + 1},
    ).returning(MobileSyncCounter.value)).scalar_one()


def backfill_mobile_updates(db: Session) -> None:
    messages = db.scalars(select(ReceivedMessage.id).where(
        ReceivedMessage.message["type"].as_string() == "NOTICE",
        ~ReceivedMessage.id.in_(select(MobileSyncUpdate.message_id)),
    ).order_by(ReceivedMessage.id)).all()
    for message_id in messages:
        publish_notice(db, message_id)


def cursor_for(after: int, user_id: str) -> str:
    body = json.dumps({"v": 1, "after": after, "account": user_id}, separators=(",", ":"))
    return base64.urlsafe_b64encode(body.encode()).decode().rstrip("=")


def cursor_position(token: str | None, user_id: str) -> int:
    if token is None:
        return 0
    try:
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,1024}", token):
            raise ValueError()
        value = json.loads(base64.urlsafe_b64decode(token + "=" * (-len(token) % 4)))
        if (not isinstance(value, dict) or type(value.get("v")) is not int or value["v"] != 1 or value.get("account") != user_id
                or type(value.get("after")) is not int or not 0 <= value["after"] <= 2**63 - 1):
            raise ValueError()
        return value["after"]
    except (ValueError, TypeError):
        raise ValueError("Cursor de actualizaciones inválido") from None


def updates_page(db: Session, after: int, limit: int, user_id: str, now: str) -> dict:
    if after > 0:
        maximum = db.scalar(select(func.max(MobileSyncUpdate.sequence))) or 0
        if after > maximum:
            raise ValueError("Cursor posterior a los datos disponibles; reiniciar la descarga sin cursor")
    minimum_hops = (
        select(func.min(MessageReception.hop_count))
        .where(MessageReception.message_id == MobileSyncUpdate.message_id)
        .correlate(MobileSyncUpdate)
        .scalar_subquery()
    )
    rows = db.execute(select(MobileSyncUpdate.sequence, ReceivedMessage, minimum_hops)
        .join(ReceivedMessage, ReceivedMessage.id == MobileSyncUpdate.message_id)
        .where(MobileSyncUpdate.sequence > after).order_by(MobileSyncUpdate.sequence).limit(limit + 1)).all()
    page = rows[:limit]
    items = []
    for _, stored, hops in page:
        if stored.message["expires_at"] <= now:
            continue
        if hops is not None:
            items.append({"message": stored.message, "transit": {"hop_count": hops}})
    position = page[-1][0] if page else after
    return {"protocol_version": 1, "items": items, "next_cursor": cursor_for(position, user_id), "has_more": len(rows) > limit}
