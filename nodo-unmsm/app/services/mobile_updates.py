import base64
import json
import re

from sqlalchemy import func, select
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.orm import Session

from ..models import MessageReception, MobileSyncCounter, MobileSyncUpdate, ReceivedMessage


def publish_notice(db: Session, message_id: str) -> None:
    if db.scalar(select(MobileSyncUpdate.sequence).where(MobileSyncUpdate.message_id == message_id)) is not None:
        return
    insert = sqlite_insert if db.get_bind().dialect.name == "sqlite" else postgres_insert
    # El contador queda bloqueado hasta el commit de la recepción: nunca se publica
    # una secuencia mayor antes de que termine una recepción con secuencia menor.
    sequence = db.scalar(insert(MobileSyncCounter).values(id=1, value=1).on_conflict_do_update(
        index_elements=[MobileSyncCounter.id], set_={"value": MobileSyncCounter.value + 1},
    ).returning(MobileSyncCounter.value))
    db.execute(insert(MobileSyncUpdate).values(sequence=sequence, message_id=message_id)
        .on_conflict_do_nothing(index_elements=[MobileSyncUpdate.message_id]))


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
    maximum = db.scalar(select(func.max(MobileSyncUpdate.sequence))) or 0
    if after > maximum:
        raise ValueError("Cursor posterior a los datos disponibles; reiniciar la descarga sin cursor")
    rows = db.execute(select(MobileSyncUpdate.sequence, ReceivedMessage)
        .join(ReceivedMessage, ReceivedMessage.id == MobileSyncUpdate.message_id)
        .where(MobileSyncUpdate.sequence > after).order_by(MobileSyncUpdate.sequence).limit(limit + 1)).all()
    page = rows[:limit]
    items = []
    for sequence, stored in page:
        if stored.message["expires_at"] <= now:
            continue
        hops = db.scalar(select(func.min(MessageReception.hop_count)).where(MessageReception.message_id == stored.id))
        if hops is not None:
            items.append({"message": stored.message, "transit": {"hop_count": hops}})
    position = page[-1][0] if page else after
    return {"protocol_version": 1, "items": items, "next_cursor": cursor_for(position, user_id), "has_more": len(rows) > limit}
