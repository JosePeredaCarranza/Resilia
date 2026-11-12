import uuid

from typing import Any

from sqlalchemy import JSON, Boolean, ForeignKey, Index, Integer, LargeBinary, String
from sqlalchemy.orm import Mapped, mapped_column

from .database import Base


class User(Base):
    __tablename__ = "users"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    username: Mapped[str] = mapped_column(String(150), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    role: Mapped[str] = mapped_column(String(32), default="UNIVERSITY_USER")
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)


class AuthSession(Base):
    __tablename__ = "auth_sessions"

    token_hash: Mapped[str] = mapped_column(String(64), primary_key=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id"), index=True)
    expires_at: Mapped[int] = mapped_column(Integer)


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
