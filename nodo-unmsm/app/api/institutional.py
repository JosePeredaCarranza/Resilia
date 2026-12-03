from dataclasses import replace
from datetime import UTC, datetime, timedelta
import base64
import hashlib
import os
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, HTTPException
from cryptography.hazmat.primitives.asymmetric.ec import EllipticCurvePublicKey, SECP256R1
from cryptography.hazmat.primitives.serialization import load_der_public_key
from pydantic import BaseModel, ConfigDict, Field, UUID4
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from ..auth import require_roles
from ..database import get_db
from ..models import MessageReception, User
from ..repositories.messages import store_messages
from ..services.institutional_signing import encode, optional_signer
from ..services.message_validation import validate_packet
from ..services.mobile_updates import publish_notice
from .messages import node_id


router = APIRouter(tags=["avisos institucionales"])
operator = require_roles("OPERATOR", "ADMIN")
member = require_roles("UNIVERSITY_USER", "BRIGADIST", "OPERATOR", "ADMIN")


class NoticeRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    title: str = Field(min_length=1, max_length=160)
    description: str = Field(min_length=1, max_length=800)
    related_message_id: UUID4 | None = None
    hours: int = Field(default=24, ge=1, le=72)


class PeerRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    peer_id: UUID4
    public_key: str = Field(pattern=r"^[A-Za-z0-9_-]{1,160}$")


def nearby_enabled() -> bool:
    return os.getenv("RESILIA_AUTHENTICATE_NEARBY", "").lower() == "true"


@router.post("/v1/mobile/peer-certificate", dependencies=[Depends(member)])
def peer_certificate(payload: PeerRequest):
    signer = optional_signer()
    if signer is None or not nearby_enabled():
        raise HTTPException(404, "Autenticación institucional de Nearby sin configurar")
    try:
        decoded = base64.urlsafe_b64decode(payload.public_key + "=" * (-len(payload.public_key) % 4))
        key = load_der_public_key(decoded)
        if not isinstance(key, EllipticCurvePublicKey) or not isinstance(key.curve, SECP256R1):
            raise ValueError("Se requiere P-256")
        if encode(decoded) != payload.public_key:
            raise ValueError("Codificación inválida")
        if UUID(bytes=hashlib.sha256(decoded).digest()[:16], version=4) != payload.peer_id:
            raise ValueError("El identificador debe corresponder a la clave")
    except ValueError:
        raise HTTPException(422, "Clave de dispositivo inválida") from None
    return signer.peer_certificate(str(payload.peer_id), payload.public_key)


@router.get("/v1/mobile/trusted-keys", dependencies=[Depends(member)])
def trusted_keys():
    signer = optional_signer()
    if signer is None:
        raise HTTPException(status_code=404, detail="Firma institucional sin configurar")
    return {"revision": signer.key_id, "keys": [signer.public_entry()]}


@router.post("/v1/notices", status_code=201)
def publish(payload: NoticeRequest, user: Annotated[User, Depends(operator)], db: Annotated[Session, Depends(get_db)]):
    signer = optional_signer()
    if signer is None:
        raise HTTPException(status_code=503, detail="Firma institucional sin configurar")
    now = datetime.now(UTC).replace(microsecond=0)
    created = now.isoformat().replace("+00:00", "Z")
    message_id = str(uuid4())
    message = signer.sign(dict(
        protocol_version=1, id=message_id, origin_id=node_id, type="NOTICE", priority="P2",
        created_at=created, expires_at=(now + timedelta(hours=payload.hours)).isoformat().replace("+00:00", "Z"),
        max_hops=8, payload=dict(title=payload.title, description=payload.description,
                                 related_message_id=str(payload.related_message_id) if payload.related_message_id else None),
    ))
    packet = {"message": message, "transit": {"hop_count": 0}}
    validated = validate_packet(packet, now)
    if isinstance(validated, str):
        raise HTTPException(status_code=422, detail=validated)
    try:
        store_messages(db, {0: replace(validated, authenticity="VERIFIED")})
        db.add(MessageReception(
            receipt_id=str(uuid4()), message_id=message_id, batch_id=str(uuid4()), sender_id=user.id,
            hop_count=0, accepted_at=created,
        ))
        publish_notice(db, message_id)
        db.commit()
    except SQLAlchemyError:
        db.rollback()
        raise HTTPException(status_code=503, detail="No se pudo publicar el aviso") from None
    return packet
