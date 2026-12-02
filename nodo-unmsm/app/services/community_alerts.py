import asyncio
from contextlib import suppress
from threading import Lock
from datetime import UTC, datetime

from sqlalchemy import func, select
from sqlalchemy.orm import Session

from ..models import MessageReception, MobileCommunityAlert, ReceivedMessage
from ..schemas.mobile import CommunityAlert, CommunityAlertsPage
from .mobile_updates import cursor_for, cursor_position, publish_rows


COMMUNITY_TYPES = ("SOS", "INCIDENT")


class AlertChanges:
    def __init__(self):
        self.lock = Lock()
        self.revision = 0
        self.waiters = set()

    def snapshot(self) -> int:
        with self.lock:
            return self.revision

    def publish(self) -> None:
        with self.lock:
            self.revision += 1
            waiters = tuple(self.waiters)
        for loop, event in waiters:
            with suppress(RuntimeError):
                loop.call_soon_threadsafe(event.set)

    async def wait(self, revision: int, seconds: float) -> bool:
        event = asyncio.Event()
        entry = asyncio.get_running_loop(), event
        with self.lock:
            if self.revision != revision:
                return True
            self.waiters.add(entry)
        try:
            await asyncio.wait_for(event.wait(), timeout=seconds)
            return True
        except TimeoutError:
            return False
        finally:
            with self.lock:
                self.waiters.discard(entry)


alert_changes = AlertChanges()


def community_publication(message: dict, accepted_at: str) -> tuple:
    return MobileCommunityAlert, MobileCommunityAlert.report_id, {
        "report_id": message["id"], "kind": message["type"], "priority": message["priority"],
        "published_at": accepted_at, "expires_at": message["expires_at"],
    }


def backfill_community_alerts(db: Session) -> None:
    now = datetime.now(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")
    first_receipt = (
        select(func.min(MessageReception.accepted_at))
        .where(MessageReception.message_id == ReceivedMessage.id)
        .correlate(ReceivedMessage)
        .scalar_subquery()
    )
    rows = db.execute(select(ReceivedMessage.message, first_receipt).where(
        ReceivedMessage.message["type"].as_string().in_(COMMUNITY_TYPES),
        ReceivedMessage.message["expires_at"].as_string() > now,
        ~ReceivedMessage.id.in_(select(MobileCommunityAlert.report_id)),
        first_receipt.is_not(None),
    ).order_by(first_receipt, ReceivedMessage.id)).all()
    for start in range(0, len(rows), 200):
        publish_rows(db, [community_publication(message, accepted_at) for message, accepted_at in rows[start:start + 200]])


def community_alerts_page(db: Session, cursor: str | None, limit: int, user_id: str, now: str) -> CommunityAlertsPage:
    cursor_owner = f"community-alerts:{user_id}"
    after = cursor_position(cursor, cursor_owner)
    maximum = db.scalar(select(func.max(MobileCommunityAlert.sequence))) or 0
    if after > maximum:
        raise ValueError("Cursor posterior a las alertas disponibles")
    if after == maximum:
        return CommunityAlertsPage(items=[], next_cursor=cursor_for(after, cursor_owner), has_more=False)
    rows = db.scalars(select(MobileCommunityAlert).where(
        MobileCommunityAlert.sequence > after,
        MobileCommunityAlert.sequence <= maximum,
        MobileCommunityAlert.expires_at > now,
    ).order_by(MobileCommunityAlert.sequence).limit(limit + 1)).all()
    page = rows[:limit]
    items = [CommunityAlert(
        report_id=row.report_id,
        type=row.kind,
        priority=row.priority,
        published_at=row.published_at,
        expires_at=row.expires_at,
    ) for row in page]
    has_more = len(rows) > limit
    return CommunityAlertsPage(
        items=items,
        next_cursor=cursor_for(page[-1].sequence if has_more else maximum, cursor_owner),
        has_more=has_more,
    )
