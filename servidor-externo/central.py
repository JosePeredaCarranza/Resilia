from contextlib import asynccontextmanager
from datetime import UTC, datetime
import hashlib
import hmac
import os
from typing import Annotated
from uuid import uuid4

from fastapi import Depends, FastAPI, Header, HTTPException
from sqlalchemy import ForeignKey, String, create_engine, select
from sqlalchemy.engine import make_url
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session, mapped_column

from app.api.messages import read_batch
from app.core.central_grant import grant_owner
from app.database import Base, insert_for
from app.models import ReceivedMessage
from app.repositories.messages import store_messages
from app.schemas.messages import UUID4_PATTERN, MessageBatch, packet_message_id
from app.services.message_validation import validate_packet


class Delivery(Base):
    __tablename__ = "central_deliveries"
    message_id = mapped_column(ForeignKey("received_messages.id"), primary_key=True)
    receipt_id = mapped_column(String(36), nullable=False)
    accepted_at = mapped_column(String(20), nullable=False)


def create_app(database_url: str, receiver: str, node_token: str) -> FastAPI:
    url = make_url(database_url)
    if not receiver.strip() or len(receiver) > 128 or len(node_token.encode()) < 32:
        raise ValueError("Configura una identidad central y un token del Nodo de al menos 32 bytes")
    options = {"check_same_thread": False} if url.get_backend_name() == "sqlite" else {"connect_timeout": 3}
    engine = create_engine(url, connect_args=options, pool_pre_ping=True)
    node_digest = hashlib.sha256(node_token.encode()).digest()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        Base.metadata.create_all(engine, tables=[ReceivedMessage.__table__, Delivery.__table__])
        try:
            yield
        finally:
            engine.dispose()

    app = FastAPI(title="Servidor externo RESILIA", lifespan=lifespan)

    def authorized_owner(authorization: Annotated[str | None, Header()] = None) -> str | None:
        scheme, _, token = (authorization or "").partition(" ")
        if scheme.lower() == "bearer" and token and len(token) <= 1024:
            if hmac.compare_digest(hashlib.sha256(token.encode()).digest(), node_digest):
                return None
            owner = grant_owner(token, receiver, UUID4_PATTERN)
            if owner is not None:
                return owner
        raise HTTPException(status_code=401, detail="Credencial central inválida", headers={"WWW-Authenticate": "Bearer"})

    @app.post("/v1/messages/batch")
    def receive(owner: Annotated[str | None, Depends(authorized_owner)],
                batch: Annotated[MessageBatch, Depends(read_batch)]):
        try:
            with Session(engine) as db, db.begin():
                return ingest(db, receiver, batch, owner)
        except SQLAlchemyError:
            raise HTTPException(status_code=503, detail="No se pudo almacenar el lote") from None

    return app


def ingest(db: Session, receiver: str, batch: MessageBatch, owner: str | None) -> dict:
    now = datetime.now(UTC)
    accepted_at = now.isoformat(timespec="seconds").replace("+00:00", "Z")
    valid = {}
    rejected = {}
    for index, raw in enumerate(batch.messages):
        packet = validate_packet(raw, now)
        if isinstance(packet, str):
            rejected[index] = packet
        elif owner and (packet.message["origin_id"] != owner or packet.hop_count != 0
                        or packet.message["type"] not in {"SOS", "INCIDENT", "CHECK_IN"}):
            rejected[index] = "UNAUTHORIZED"
        else:
            valid[index] = packet

    results = store_messages(db, valid)
    ids = sorted({valid[i].message["id"] for i, result in results.items() if result != "ID_CONFLICT"})
    if ids:
        rows = [{"message_id": key, "receipt_id": str(uuid4()), "accepted_at": accepted_at} for key in ids]
        db.execute(insert_for(db, Delivery).values(rows).on_conflict_do_nothing(index_elements=[Delivery.message_id]))
    receipts = {row.message_id: row for row in db.scalars(select(Delivery).where(Delivery.message_id.in_(ids)))}

    items = []
    for index, raw in enumerate(batch.messages):
        key = packet_message_id(raw)
        reason = rejected.get(index)
        if reason or results[index] == "ID_CONFLICT":
            items.append({"message_id": key, "result": "REJECTED", "reason": reason or "ID_CONFLICT"})
        else:
            receipt = receipts[key]
            items.append({"message_id": key, "result": results[index], "ack_scope": "ACK_CENTRAL",
                          "receipt_id": receipt.receipt_id, "accepted_at": receipt.accepted_at})
    return {"protocol_version": 1, "batch_id": batch.batch_id, "receiver_id": receiver, "results": items}


def from_environment() -> FastAPI:
    return create_app(
        os.environ["RESILIA_CENTRAL_DATABASE_URL"],
        os.environ["RESILIA_CENTRAL_RECEIVER_ID"],
        os.environ["RESILIA_CENTRAL_TOKEN"],
    )
