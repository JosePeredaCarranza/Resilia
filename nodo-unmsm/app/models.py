import uuid

from typing import Any

from sqlalchemy import JSON, BigInteger, Boolean, ForeignKey, Index, Integer, LargeBinary, String
from sqlalchemy.orm import Mapped, mapped_column

from .database import Base


class User(Base):
    __tablename__ = "users"
    __table_args__ = (Index("ix_users_public_identifier", "public_identifier", unique=True),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    username: Mapped[str] = mapped_column(String(150), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    role: Mapped[str] = mapped_column(String(32), default="UNIVERSITY_USER")
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    public_identifier: Mapped[str | None] = mapped_column(String(10))
    display_name: Mapped[str | None] = mapped_column(String(150))
    phone: Mapped[str | None] = mapped_column(String(24))


class AuthSession(Base):
    __tablename__ = "auth_sessions"

    token_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)


class BluetoothUploadGrant(Base):
    """Credencial para entregar lotes. Caduca con la sesión original."""

    __tablename__ = "bluetooth_upload_grants"
    grant_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    session_hash: Mapped[str] = mapped_column(
        ForeignKey("auth_sessions.token_hash", ondelete="CASCADE"), unique=True,
    )


class LoginFailure(Base):
    __tablename__ = "login_failures"
    __table_args__ = (Index("ix_login_failures_principal_time", "principal_hash", "happened_at"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    principal_hash: Mapped[str] = mapped_column(String(64))
    happened_at: Mapped[int] = mapped_column(Integer)


class ReceivedMessage(Base):
    __tablename__ = "received_messages"

    id: Mapped[str] = mapped_column(String(36), primary_key=True)
    message: Mapped[dict[str, Any]] = mapped_column(JSON)
    content_hash: Mapped[str] = mapped_column(String(64))
    canonical_content: Mapped[bytes] = mapped_column(LargeBinary)
    authenticity: Mapped[str] = mapped_column(String(16))


class MessageReception(Base):
    __tablename__ = "message_receptions"

    receipt_id: Mapped[str] = mapped_column(String(36), primary_key=True)
    message_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), index=True)
    batch_id: Mapped[str] = mapped_column(String(36))
    sender_id: Mapped[str] = mapped_column(String(128))
    hop_count: Mapped[int] = mapped_column(Integer)
    accepted_at: Mapped[str] = mapped_column(String(20))


class CentralOutbox(Base):
    __tablename__ = "central_outbox"
    __table_args__ = (Index("ix_central_outbox_pending", "state", "next_attempt_at", "lease_until"),)

    message_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), primary_key=True)
    min_hop_count: Mapped[int] = mapped_column(Integer)
    enqueued_at: Mapped[str] = mapped_column(String(20))
    state: Mapped[str] = mapped_column(String(16), default="PENDING")
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    next_attempt_at: Mapped[int] = mapped_column(BigInteger, default=0)
    lease_until: Mapped[int] = mapped_column(BigInteger, default=0)
    lease_token: Mapped[str | None] = mapped_column(String(36))
    last_error: Mapped[str | None] = mapped_column(String(64))
    ack_scope: Mapped[str | None] = mapped_column(String(16))
    central_receiver_id: Mapped[str | None] = mapped_column(String(128))
    central_receipt_id: Mapped[str | None] = mapped_column(String(36))
    central_accepted_at: Mapped[str | None] = mapped_column(String(20))


class MobileSyncCounter(Base):
    __tablename__ = "mobile_sync_counter"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    value: Mapped[int] = mapped_column(BigInteger)


class MobileSyncUpdate(Base):
    __tablename__ = "mobile_sync_updates"
    sequence: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=False)
    message_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), unique=True)


class MobileCommunityAlert(Base):
    __tablename__ = "mobile_community_alerts"

    sequence: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=False)
    report_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), unique=True)
    kind: Mapped[str] = mapped_column(String(16))
    priority: Mapped[str] = mapped_column(String(2))
    published_at: Mapped[str] = mapped_column(String(20))
    expires_at: Mapped[str] = mapped_column(String(20))


class MobileSentMessage(Base):
    __tablename__ = "mobile_sent_messages"
    __table_args__ = (Index("ix_mobile_sent_owner_sequence", "owner_id", "sequence"),)
    sequence: Mapped[int] = mapped_column(BigInteger, primary_key=True, autoincrement=False)
    owner_id: Mapped[str] = mapped_column(ForeignKey("users.id"))
    message_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), unique=True)
    receipt_id: Mapped[str] = mapped_column(ForeignKey("message_receptions.receipt_id"))


class MobileReceiptRevision(Base):
    __tablename__ = "mobile_receipt_revisions"

    owner_id: Mapped[str] = mapped_column(ForeignKey("users.id"), primary_key=True)
    revision: Mapped[str] = mapped_column(String(36))


class IncidentPhoto(Base):
    __tablename__ = "incident_photos"
    report_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), primary_key=True)
    jpeg: Mapped[bytes] = mapped_column(LargeBinary)
    expires_at: Mapped[str] = mapped_column(String(20), index=True)


class ReportAttention(Base):
    __tablename__ = "report_attention"
    report_id: Mapped[str] = mapped_column(ForeignKey("received_messages.id"), primary_key=True)
    state: Mapped[str] = mapped_column(String(20))
    updated_at: Mapped[str] = mapped_column(String(20))


class ReportAttentionEvent(Base):
    __tablename__ = "report_attention_events"
    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    report_id: Mapped[str] = mapped_column(ForeignKey("report_attention.report_id"), index=True)
    operator_id: Mapped[str] = mapped_column(ForeignKey("users.id"))
    state: Mapped[str] = mapped_column(String(20))
    happened_at: Mapped[str] = mapped_column(String(20))
