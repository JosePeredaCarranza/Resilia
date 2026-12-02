import time
from dataclasses import asdict, dataclass

from pydantic import ValidationError

from ..repositories import central_outbox as outbox
from ..schemas.central import CentralResult
from .central_client import CentralClient, CentralError
from .mobile_sent import update_receipt_revisions


@dataclass
class SyncRun:
    claimed: int = 0
    delivered: int = 0
    rejected: int = 0
    retrying: int = 0

    def as_dict(self):
        return asdict(self)


class CentralSynchronizer:
    def __init__(self, sessions, client: CentralClient, clock=time.time):
        self.sessions = sessions
        self.client = client
        self.clock = clock

    def run_once(self) -> SyncRun:
        now = int(self.clock())
        with self.sessions.begin() as db:
            expired = outbox.reject_expired(db, now)
        with self.sessions.begin() as db:
            batch = outbox.claim_batch(db, now)
        run = SyncRun(claimed=len(batch.messages), rejected=expired)
        if not batch.messages:
            return run
        try:
            response = self.client.send(batch.payload(self.client.config.node_id))
        except CentralError as error:
            with self.sessions.begin() as db:
                for message in sorted(batch.messages, key=lambda item: item.id):
                    run.retrying += outbox.retry(db, batch.id, message, int(self.clock()), str(error))
            return run

        indexes = {}
        duplicates = set()
        expected = {message.id for message in batch.messages}
        unknown = False
        for raw in response.results:
            message_id = raw.get("message_id") if isinstance(raw, dict) else None
            if not isinstance(message_id, str) or message_id not in expected:
                unknown = True
            elif message_id in indexes:
                duplicates.add(message_id)
            else:
                indexes[message_id] = raw

        with self.sessions.begin() as db:
            confirmed = []
            for message in sorted(batch.messages, key=lambda item: item.id):
                raw = indexes.get(message.id)
                if unknown:
                    error = "INVALID_RESPONSE"
                elif message.id in duplicates:
                    error = "DUPLICATE_RESULT"
                else:
                    error = "MISSING_RESULT"
                try:
                    if unknown or message.id in duplicates or raw is None:
                        raise ValueError()
                    result = CentralResult.model_validate(raw)
                except (ValueError, ValidationError):
                    if raw is not None and not unknown and message.id not in duplicates:
                        error = "INVALID_RESULT"
                    run.retrying += outbox.retry(db, batch.id, message, int(self.clock()), error)
                    continue
                if result.result == "REJECTED":
                    run.rejected += outbox.finish(db, batch.id, message.id, state="REJECTED", last_error=result.reason)
                else:
                    saved = outbox.finish(
                        db, batch.id, message.id, state="DELIVERED", last_error=None, ack_scope=result.ack_scope,
                        central_receiver_id=response.receiver_id, central_receipt_id=result.receipt_id,
                        central_accepted_at=result.accepted_at,
                    )
                    if saved:
                        run.delivered += 1
                        confirmed.append(message.id)
            update_receipt_revisions(db, confirmed)
        return run
