from datetime import UTC, datetime, timedelta
from io import BytesIO
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from PIL import Image
from pydantic import BaseModel, ConfigDict, UUID4
from sqlalchemy import delete, select, update
from sqlalchemy.orm import Session
from starlette.concurrency import run_in_threadpool

from ..auth import require_roles
from ..database import SessionLocal, get_db, insert_for
from ..models import IncidentPhoto, MobileSentMessage, ReceivedMessage, ReportAttention, ReportAttentionEvent, User


router = APIRouter(prefix="/v1/reports", tags=["atención y adjuntos"])
Database = Annotated[Session, Depends(get_db)]
Member = Annotated[User, Depends(require_roles("UNIVERSITY_USER", "BRIGADIST", "OPERATOR", "ADMIN"))]
Operator = Annotated[User, Depends(require_roles("OPERATOR", "ADMIN"))]
MAX_PHOTO_BYTES = 1024 * 1024
AttentionState = Literal["RECIBIDO", "EN_ATENCION", "RESUELTO"]
TRANSITIONS = {"RECIBIDO": "EN_ATENCION", "EN_ATENCION": "RESUELTO"}


def utc(value: datetime) -> str:
    return value.isoformat(timespec="seconds").replace("+00:00", "Z")


def purge_expired_photos() -> None:
    with SessionLocal.begin() as db:
        db.execute(delete(IncidentPhoto).where(IncidentPhoto.expires_at <= utc(datetime.now(UTC))))


def report_for(db: Session, key: str, user: User, *, upload: bool = False) -> ReceivedMessage:
    report = db.get(ReceivedMessage, key)
    if report is None:
        raise HTTPException(404, "Reporte no encontrado")
    if (upload or user.role not in {"OPERATOR", "ADMIN"}) and report.message["origin_id"] != user.id:
        raise HTTPException(404, "Reporte no encontrado")
    return report


def normalize_photo(contents: bytes) -> bytes:
    try:
        with Image.open(BytesIO(contents), formats=["JPEG"]) as image:
            if image.width > 1600 or image.height > 1600:
                raise ValueError("Dimensiones excedidas")
            output = BytesIO()
            pixels = image.convert("RGB")
            pixels.info.clear()
            pixels.save(output, format="JPEG", quality=80)
            result = output.getvalue()
            if len(result) > MAX_PHOTO_BYTES:
                raise ValueError("Imagen demasiado grande")
            return result
    except (OSError, ValueError, Image.DecompressionBombError):
        raise HTTPException(422, "Foto JPEG inválida") from None


@router.put("/{report_id}/photo", status_code=204)
async def save_photo(report_id: UUID4, user: Member, request: Request, db: Database) -> Response:
    if request.headers.get("content-type", "").partition(";")[0].strip().lower() != "image/jpeg":
        raise HTTPException(415, "Se requiere image/jpeg")
    contents = bytearray()
    async for chunk in request.stream():
        if len(contents) + len(chunk) > MAX_PHOTO_BYTES:
            raise HTTPException(413, "La foto supera 1 MiB")
        contents.extend(chunk)
    jpeg = await run_in_threadpool(normalize_photo, bytes(contents))
    now = datetime.now(UTC)

    def persist() -> None:
        key = str(report_id)
        report = report_for(db, key, user, upload=True)
        publication = db.scalar(select(MobileSentMessage.message_id).where(
            MobileSentMessage.message_id == key, MobileSentMessage.owner_id == user.id,
        ))
        if report.message["type"] != "INCIDENT" or publication is None:
            raise HTTPException(404, "Incidente no encontrado")
        expiry = datetime.fromisoformat(report.message["created_at"]) + timedelta(days=30)
        if expiry <= now:
            raise HTTPException(410, "Terminó la retención de adjuntos")
        db.execute(delete(IncidentPhoto).where(IncidentPhoto.expires_at <= utc(now)))
        row = insert_for(db, IncidentPhoto).values(report_id=key, jpeg=jpeg, expires_at=utc(expiry))
        db.execute(row.on_conflict_do_update(index_elements=[IncidentPhoto.report_id],
                                            set_={"jpeg": row.excluded.jpeg, "expires_at": row.excluded.expires_at}))
        db.commit()

    await run_in_threadpool(persist)
    return Response(status_code=204)


@router.get("/{report_id}/photo")
def photo(report_id: UUID4, user: Member, db: Database) -> Response:
    key = str(report_id)
    report_for(db, key, user)
    row = db.get(IncidentPhoto, key)
    if row is None or row.expires_at <= utc(datetime.now(UTC)):
        raise HTTPException(404, "Foto no disponible")
    return Response(row.jpeg, media_type="image/jpeg",
                    headers={"Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff"})


class AttentionChange(BaseModel):
    model_config = ConfigDict(extra="forbid")
    previous: AttentionState
    state: AttentionState
    confirm: bool = False


@router.get("/{report_id}/attention")
def attention(report_id: UUID4, user: Member, db: Database):
    key = str(report_id)
    report = report_for(db, key, user)
    if report.message["type"] not in {"SOS", "INCIDENT"}:
        raise HTTPException(404, "Reporte sin estado de atención")
    current = db.get(ReportAttention, key)
    return {"state": current.state if current else "RECIBIDO", "updated_at": current.updated_at if current else None}


@router.put("/{report_id}/attention")
def change_attention(report_id: UUID4, change: AttentionChange, user: Operator, db: Database):
    key = str(report_id)
    report = report_for(db, key, user)
    if report.message["type"] not in {"SOS", "INCIDENT"}:
        raise HTTPException(404, "Reporte sin estado de atención")
    if TRANSITIONS.get(change.previous) != change.state or (change.state == "RESUELTO" and not change.confirm):
        raise HTTPException(422, "Transición de atención inválida")
    now = utc(datetime.now(UTC))
    db.execute(insert_for(db, ReportAttention).values(report_id=key, state="RECIBIDO", updated_at=now)
               .on_conflict_do_nothing(index_elements=[ReportAttention.report_id]))
    changed = db.execute(update(ReportAttention).where(ReportAttention.report_id == key,
                         ReportAttention.state == change.previous).values(state=change.state, updated_at=now))
    if changed.rowcount != 1:
        db.rollback()
        raise HTTPException(409, "El estado de atención ya cambió")
    db.add(ReportAttentionEvent(report_id=key, operator_id=user.id, state=change.state, happened_at=now))
    db.commit()
    return {"state": change.state, "updated_at": now}
