import json
import os
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import ValidationError
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from ..auth import require_roles
from ..database import get_db
from ..models import User
from ..schemas.messages import MAX_BATCH_BYTES, BatchResult, MessageBatch
from ..services.ingest import ingest_batch


router = APIRouter(prefix="/v1/messages", tags=["mensajes"])
node_id = os.getenv("RESILIA_NODE_ID", "resilia-unmsm-01")
node_member = require_roles("UNIVERSITY_USER", "BRIGADIST", "OPERATOR", "ADMIN")


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("Clave JSON repetida")
        result[key] = value
    return result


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
    _: Annotated[User, Depends(node_member)],
    batch: Annotated[MessageBatch, Depends(read_batch)],
    db: Annotated[Session, Depends(get_db)],
) -> BatchResult:
    try:
        return ingest_batch(db, batch, node_id)
    except SQLAlchemyError:
        db.rollback()
        raise HTTPException(status_code=503, detail="No se pudo almacenar el lote") from None
