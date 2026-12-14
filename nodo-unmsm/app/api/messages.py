import json
import os
import random
import time
from typing import Annotated

from fastapi import APIRouter, Depends, Header, HTTPException, Request
from pydantic import ValidationError
from sqlalchemy import select, text
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from ..auth import current_user, unauthorized
from ..core.json_objects import unique_object
from ..database import get_db
from ..models import AuthSession, BluetoothUploadGrant, User
from ..security import hash_token
from ..schemas.messages import MAX_BATCH_BYTES, BatchResult, MessageBatch
from ..services.ingest import ingest_batch


router = APIRouter(prefix="/v1/messages", tags=["mensajes"])
node_id = os.getenv("RESILIA_NODE_ID", "resilia-unmsm-01")


def node_member(
    db: Annotated[Session, Depends(get_db)],
    authorization: Annotated[str | None, Header()] = None,
) -> User:
    """Solo este endpoint acepta el permiso de entrega. Se comprueba la sesión en cada lote."""
    if authorization and authorization.startswith("Bluetooth "):
        grant = authorization.removeprefix("Bluetooth ")
        user = db.scalar(
            select(User).join(AuthSession, AuthSession.user_id == User.id)
            .join(BluetoothUploadGrant, BluetoothUploadGrant.session_hash == AuthSession.token_hash)
            .where(BluetoothUploadGrant.grant_hash == hash_token(grant))
        )
        if user is None or not user.is_active:
            raise unauthorized()
    else:
        user = current_user(db, authorization)
    if user.role not in {"UNIVERSITY_USER", "BRIGADIST", "OPERATOR", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Acceso no autorizado")
    return user


def reject_non_json_number(value):
    raise ValueError(f"Número JSON no válido: {value}")


async def read_batch(request: Request) -> MessageBatch:
    media_type = request.headers.get("content-type", "").partition(";")[0].strip().lower()
    if media_type != "application/json":
        raise HTTPException(status_code=415, detail="Se requiere application/json")

    body = bytearray()
    async for chunk in request.stream():
        if len(body) + len(chunk) > MAX_BATCH_BYTES:
            raise HTTPException(status_code=413, detail="PAYLOAD_TOO_LARGE")
        body.extend(chunk)

    try:
        data = json.loads(
            body.decode("utf-8"),
            object_pairs_hook=unique_object,
            parse_constant=reject_non_json_number,
        )
    except (ValueError, RecursionError):
        raise HTTPException(status_code=400, detail="INVALID_FORMAT") from None

    try:
        batch = MessageBatch.model_validate(data)
    except ValidationError:
        raise HTTPException(status_code=422, detail="INVALID_FORMAT") from None
    if batch.protocol_version != 1:
        raise HTTPException(status_code=422, detail="UNSUPPORTED_VERSION")
    return batch


@router.post(
    "/batch",
    response_model=BatchResult,
    response_model_exclude_none=True,
    openapi_extra={
        "requestBody": {
            "required": True,
            "content": {"application/json": {"schema": MessageBatch.model_json_schema()}},
        },
    },
)
def receive_batch(
    user: Annotated[User, Depends(node_member)],
    batch: Annotated[MessageBatch, Depends(read_batch)],
    db: Annotated[Session, Depends(get_db)],
) -> BatchResult:
    uploader_id = user.id
    postgres = db.get_bind().dialect.name == "postgresql"
    for attempt in range(2):
        try:
            if postgres:
                db.execute(text("SET LOCAL lock_timeout = '3s'"))
                db.execute(text("SET LOCAL statement_timeout = '8s'"))
            return ingest_batch(db, batch, node_id, uploader_id)
        except SQLAlchemyError as error:
            db.rollback()
            sqlstate = getattr(getattr(error, "orig", None), "sqlstate", None)
            if attempt or sqlstate not in {"40P01", "40001", "55P03"}:
                raise HTTPException(status_code=503, detail="No se pudo almacenar el lote") from None
            time.sleep(random.uniform(0.025, 0.075))
    raise AssertionError("Número de intentos agotado")
