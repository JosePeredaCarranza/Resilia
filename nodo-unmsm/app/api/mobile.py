from datetime import UTC, datetime
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Query
from starlette.concurrency import run_in_threadpool
from sqlalchemy import select
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from ..auth import current_user, require_roles
from ..core.central_config import CentralConfig
from ..core.central_grant import enabled as central_enabled, issue_grant
from ..database import get_db
from ..models import CentralOutbox, MessageReception, ReceivedMessage, User
from ..schemas.mobile import CommunityAlertsPage, MobileSentPage, MobileUpdatesPage, OwnMessageStatusPage, OwnMessageStatusRequest
from ..services.community_alerts import alert_changes, community_alerts_page
from ..services.mobile_sent import sent_page
from ..services.mobile_updates import cursor_position, updates_page
from ..services.institutional_signing import optional_signer
from .messages import node_id
from .institutional import nearby_enabled


router = APIRouter(tags=["sincronización móvil"], dependencies=[Depends(require_roles("UNIVERSITY_USER", "BRIGADIST", "OPERATOR", "ADMIN"))])
Database = Annotated[Session, Depends(get_db)]
Account = Annotated[User, Depends(current_user)]


@router.get("/v1/mobile/central-access")
def central_access(user: Account):
    try:
        config = CentralConfig.from_env()
        if not config.base_url.startswith("https://"):
            raise ValueError("La ruta directa requiere HTTPS")
        token, expires_at = issue_grant(user.id, config.receiver_id)
    except ValueError:
        raise HTTPException(status_code=404, detail="Ruta directa no configurada") from None
    return {"url": config.base_url, "receiver_id": config.receiver_id, "token": token, "expires_at": expires_at}


@router.get("/v1/sync/updates", response_model=MobileUpdatesPage)
def mobile_updates(db: Database, user: Account,
    cursor: Annotated[str | None, Query(max_length=1024)] = None,
    limit: Annotated[int, Query(ge=1, le=50)] = 50):
    try:
        after = cursor_position(cursor, user.id)
        now = datetime.now(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")
        return updates_page(db, after, limit, user.id, now)
    except ValueError as error:
        raise HTTPException(status_code=400, detail=str(error)) from None
    except SQLAlchemyError:
        raise HTTPException(status_code=503, detail="No se pudieron consultar las actualizaciones") from None


@router.get("/v1/sync/alerts", response_model=CommunityAlertsPage)
async def mobile_community_alerts(db: Database, user: Account,
    cursor: Annotated[str | None, Query(max_length=1024)] = None,
    limit: Annotated[int, Query(ge=1, le=50)] = 50,
    wait_ms: Annotated[int, Query(ge=0, le=5000)] = 0):
    user_id = user.id

    def read_page():
        try:
            now = datetime.now(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")
            return community_alerts_page(db, cursor, limit, user_id, now)
        finally:
            db.rollback()

    try:
        revision = alert_changes.snapshot()
        page = await run_in_threadpool(read_page)
        if wait_ms and cursor is not None and page.next_cursor == cursor and not page.items:
            if await alert_changes.wait(revision, wait_ms / 1000):
                return await run_in_threadpool(read_page)
        return page
    except ValueError as error:
        raise HTTPException(status_code=400, detail=str(error)) from None
    except SQLAlchemyError:
        raise HTTPException(status_code=503, detail="No se pudieron consultar las alertas") from None


@router.get("/v1/mobile/sent", response_model=MobileSentPage)
def mobile_sent(db: Database, user: Account,
    cursor: Annotated[str | None, Query(max_length=1024)] = None,
    limit: Annotated[int, Query(ge=1, le=50)] = 50):
    try:
        signer = optional_signer()
        return {**sent_page(db, cursor, limit, user.id, node_id), "central_route": central_enabled(), "photos": True,
                "trust_revision": signer.key_id if signer else None, "nearby_auth": bool(signer and nearby_enabled())}
    except ValueError as error:
        raise HTTPException(status_code=400, detail=str(error)) from None
    except SQLAlchemyError:
        raise HTTPException(status_code=503, detail="No se pudo consultar el historial de envíos") from None


@router.post("/v1/mobile/message-status", response_model=OwnMessageStatusPage, response_model_exclude_unset=True)
def own_message_status(payload: OwnMessageStatusRequest, db: Database, user: Account):
    try:
        latest_receipt_id = (
            select(MessageReception.receipt_id)
            .where(MessageReception.message_id == ReceivedMessage.id)
            .order_by(MessageReception.accepted_at.desc(), MessageReception.receipt_id.desc())
            .limit(1)
            .correlate(ReceivedMessage)
            .scalar_subquery()
        )
        rows = db.execute(
            select(ReceivedMessage.id, MessageReception, CentralOutbox)
            .select_from(ReceivedMessage)
            .outerjoin(MessageReception, MessageReception.receipt_id == latest_receipt_id)
            .outerjoin(CentralOutbox, CentralOutbox.message_id == ReceivedMessage.id)
            .where(
                ReceivedMessage.id.in_(set(payload.message_ids)),
                ReceivedMessage.message["origin_id"].as_string() == user.id,
            )
        )
        items = []
        signer = optional_signer()
        for message_id, reception, central in rows:
            confirmed = central and central.state == "DELIVERED" and central.ack_scope == "ACK_CENTRAL" and all((
                central.central_receiver_id, central.central_receipt_id, central.central_accepted_at,
            ))
            items.append({"message_id": message_id,
                "node": None if reception is None else {"scope": "ACK_NODE", "receiver_id": node_id,
                    "receipt_id": reception.receipt_id, "accepted_at": reception.accepted_at},
                "central": None if not confirmed else {"scope": "ACK_CENTRAL", "receiver_id": central.central_receiver_id,
                    "receipt_id": central.central_receipt_id, "accepted_at": central.central_accepted_at},
                "central_state": central.state if central else None, "central_reason": central.last_error if central else None,
            })
            if signer:
                items[-1]["proofs"] = [
                    proof for scope in ("node", "central") if (receipt := items[-1][scope])
                    if (proof := signer.receipt(node_id, message_id, receipt))
                ]
        return {"protocol_version": 1, "items": items}
    except SQLAlchemyError:
        raise HTTPException(status_code=503, detail="No se pudo consultar el estado de los mensajes") from None
