import base64
import json
import re
from collections import defaultdict

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..database import insert_for
from ..models import MessageReception, MobileSyncCounter, MobileSyncUpdate, ReceivedMessage


def publish_notice(db: Session, message_id: str) -> None:
    publish_rows(db, [(MobileSyncUpdate, MobileSyncUpdate.message_id, {"message_id": message_id})])


def publish_rows(db: Session, publications: list[tuple]) -> set[type]:
    ids_by_column = defaultdict(set)
    for _, key, values in publications:
        ids_by_column[key].add(values[key.key])
    existing = {
        key: set(db.scalars(select(key).where(key.in_(ids))))
        for key, ids in ids_by_column.items()
    }
    pending = []
    for model, key, values in publications:
        identifier = values[key.key]
        if identifier in existing[key]:
            continue
        existing[key].add(identifier)
        pending.append((model, key, values))
    if not pending:
        return set()
    first = reserve_mobile_sequences(db, len(pending))
    rows = defaultdict(list)
    for sequence, (model, key, values) in enumerate(pending, start=first):
        rows[model, key].append(dict(values, sequence=sequence))
    for (model, key), values in rows.items():
        db.execute(insert_for(db, model).values(values).on_conflict_do_nothing(index_elements=[key]))
    return {model for model, _ in rows}


def reserve_mobile_sequences(db: Session, size: int) -> int:
    # El bloqueo del contador mantiene el orden de confirmación de las publicaciones.
    end = db.execute(insert_for(db, MobileSyncCounter).values(id=1, value=size).on_conflict_do_update(
        index_elements=[MobileSyncCounter.id], set_={"value": MobileSyncCounter.value + size},
    ).returning(MobileSyncCounter.value)).scalar_one()
    return end - size + 1


def backfill_mobile_updates(db: Session) -> None:
    messages = db.scalars(select(ReceivedMessage.id).where(
        ReceivedMessage.message["type"].as_string() == "NOTICE",
        ~ReceivedMessage.id.in_(select(MobileSyncUpdate.message_id)),
    ).order_by(ReceivedMessage.id)).all()
    for start in range(0, len(messages), 200):
        publish_rows(db, [
            (MobileSyncUpdate, MobileSyncUpdate.message_id, {"message_id": message_id})
            for message_id in messages[start:start + 200]
        ])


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
    if after == maximum:
        return {"protocol_version": 1, "items": [], "next_cursor": cursor_for(after, user_id), "has_more": False}
    minimum_hops = (
        select(func.min(MessageReception.hop_count))
        .where(MessageReception.message_id == MobileSyncUpdate.message_id)
        .correlate(MobileSyncUpdate)
        .scalar_subquery()
    )
    rows = db.execute(select(MobileSyncUpdate.sequence, ReceivedMessage, minimum_hops)
        .join(ReceivedMessage, ReceivedMessage.id == MobileSyncUpdate.message_id)
        .where(MobileSyncUpdate.sequence > after, MobileSyncUpdate.sequence <= maximum,
               ReceivedMessage.message["expires_at"].as_string() > now, minimum_hops.is_not(None))
        .order_by(MobileSyncUpdate.sequence).limit(limit + 1)).all()
    page = rows[:limit]
    items = [{"message": stored.message, "transit": {"hop_count": hops}} for _, stored, hops in page]
    has_more = len(rows) > limit
    position = page[-1][0] if has_more else maximum
    return {"protocol_version": 1, "items": items, "next_cursor": cursor_for(position, user_id), "has_more": has_more}
