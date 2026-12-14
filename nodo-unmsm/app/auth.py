import hashlib
import re
import secrets
import time
from typing import Annotated

from fastapi import APIRouter, Depends, Header, HTTPException, status
from pydantic import BaseModel, ConfigDict, Field, field_validator
from sqlalchemy import delete, func, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from .database import get_db
from .models import AuthSession, BluetoothUploadGrant, LoginFailure, User
from .security import bluetooth_upload_key, hash_token, new_session_token, verify_password


router = APIRouter(prefix="/v1/auth", tags=["auth"])
FAILURE_WINDOW_SECONDS = 15 * 60
MAX_FAILURES = 5
GENERIC_LOGIN_ERROR = "Usuario o contraseña incorrectos"
IDENTIFIER_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"


class LoginRequest(BaseModel):
    username: str
    password: str


class UserResponse(BaseModel):
    id: str
    username: str
    role: str
    public_identifier: str
    display_name: str
    phone: str | None


class ProfileUpdate(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    display_name: str = Field(min_length=1, max_length=150)
    phone: str | None = Field(max_length=24)

    @field_validator("phone")
    @classmethod
    def validate_phone(cls, value: str | None) -> str | None:
        if not value:
            return None
        if not re.fullmatch(r"\+?[0-9 ().-]+", value) or not 7 <= sum(c.isdigit() for c in value) <= 15:
            raise ValueError("Número de teléfono inválido")
        return value


class LoginResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_in: None = None
    user: UserResponse


def user_response(user: User) -> UserResponse:
    return UserResponse(
        id=user.id,
        username=user.username,
        role=user.role,
        public_identifier=user.public_identifier,
        display_name=user.display_name or user.username,
        phone=user.phone,
    )


def ensure_public_identifier(db: Session, user: User) -> None:
    if user.public_identifier is not None:
        return
    for _ in range(8):
        code = "RSL-" + "".join(secrets.choice(IDENTIFIER_ALPHABET) for _ in range(6))
        try:
            with db.begin_nested():
                # Si llegan dos logins para la misma cuenta, solo el primero asigna el código.
                db.execute(
                    update(User)
                    .where(User.id == user.id, User.public_identifier.is_(None))
                    .values(public_identifier=code),
                    execution_options={"synchronize_session": False},
                )
        except IntegrityError:
            # El índice único resuelve las colisiones entre cuentas.
            continue
        db.refresh(user)
        return
    raise HTTPException(status_code=503, detail="No se pudo asignar el identificador")


def unauthorized() -> HTTPException:
    return HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Sesión no válida",
        headers={"WWW-Authenticate": "Bearer"},
    )


@router.post("/login", response_model=LoginResponse)
def login(payload: LoginRequest, db: Annotated[Session, Depends(get_db)]) -> LoginResponse:
    username = payload.username.strip().casefold()
    now = int(time.time())
    principal_hash = hashlib.sha256(username.encode("utf-8")).hexdigest()

    if not username or not payload.password:
        raise HTTPException(status_code=401, detail=GENERIC_LOGIN_ERROR)

    recent_failures = db.scalar(
        select(func.count(LoginFailure.id)).where(
            LoginFailure.principal_hash == principal_hash,
            LoginFailure.happened_at > now - FAILURE_WINDOW_SECONDS,
        )
    )
    if recent_failures is not None and recent_failures >= MAX_FAILURES:
        raise HTTPException(status_code=429, detail="Demasiados intentos. Intenta más tarde")

    user = db.scalar(select(User).where(User.username == username))
    valid_password = verify_password(payload.password, user.password_hash if user else None)
    if not user or not user.is_active or not valid_password:
        db.add(LoginFailure(principal_hash=principal_hash, happened_at=now))
        db.commit()
        raise HTTPException(status_code=401, detail=GENERIC_LOGIN_ERROR)

    token = new_session_token()
    db.add(AuthSession(
        token_hash=hash_token(token),
        user_id=user.id,
    ))
    db.flush()
    db.add(BluetoothUploadGrant(
        session_hash=hash_token(token), grant_hash=hash_token(bluetooth_upload_key(token)),
    ))
    db.execute(delete(LoginFailure).where(LoginFailure.principal_hash == principal_hash))
    ensure_public_identifier(db, user)
    db.commit()
    return LoginResponse(
        access_token=token,
        user=user_response(user),
    )


def bearer_token(authorization: str | None) -> str:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise unauthorized()
    token = authorization[7:].strip()
    if not token:
        raise unauthorized()
    return token


def current_user(
    db: Annotated[Session, Depends(get_db)],
    authorization: Annotated[str | None, Header()] = None,
) -> User:
    token = bearer_token(authorization)
    user = db.scalar(
        select(User)
        .join(AuthSession, AuthSession.user_id == User.id)
        .where(AuthSession.token_hash == hash_token(token))
    )
    if user is None or not user.is_active:
        raise unauthorized()
    return user


def require_roles(*allowed_roles: str):
    def check_role(user: Annotated[User, Depends(current_user)]) -> User:
        if user.role not in allowed_roles:
            raise HTTPException(status_code=403, detail="Acceso no autorizado")
        return user

    return check_role


@router.get("/me", response_model=UserResponse)
def me(user: Annotated[User, Depends(current_user)], db: Annotated[Session, Depends(get_db)]) -> UserResponse:
    # Permite actualizar una sesión creada antes de que existiera el código público.
    if user.public_identifier is None:
        ensure_public_identifier(db, user)
        db.commit()
    return user_response(user)


@router.put("/me", response_model=UserResponse)
def update_profile(
    payload: ProfileUpdate,
    user: Annotated[User, Depends(current_user)],
    db: Annotated[Session, Depends(get_db)],
) -> UserResponse:
    ensure_public_identifier(db, user)
    user.display_name = payload.display_name
    user.phone = payload.phone
    db.commit()
    return user_response(user)


@router.post("/logout", status_code=204)
def logout(
    db: Annotated[Session, Depends(get_db)],
    authorization: Annotated[str | None, Header()] = None,
) -> None:
    token = bearer_token(authorization)
    db.execute(delete(BluetoothUploadGrant).where(BluetoothUploadGrant.session_hash == hash_token(token)))
    db.execute(delete(AuthSession).where(AuthSession.token_hash == hash_token(token)))
    db.commit()
