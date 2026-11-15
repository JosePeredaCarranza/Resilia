import hashlib
import time
from typing import Annotated

from fastapi import APIRouter, Depends, Header, HTTPException, status
from pydantic import BaseModel
from sqlalchemy import delete, func, select
from sqlalchemy.orm import Session

from .database import get_db
from .models import AuthSession, LoginFailure, User
from .security import hash_token, new_session_token, verify_password


router = APIRouter(prefix="/v1/auth", tags=["auth"])
FAILURE_WINDOW_SECONDS = 15 * 60
MAX_FAILURES = 5
GENERIC_LOGIN_ERROR = "Usuario o contraseña incorrectos"


class LoginRequest(BaseModel):
    username: str
    password: str


class UserResponse(BaseModel):
    id: str
    username: str
    role: str


class LoginResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    expires_in: None = None
    user: UserResponse


def user_response(user: User) -> UserResponse:
    return UserResponse(id=user.id, username=user.username, role=user.role)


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
    db.execute(delete(LoginFailure).where(LoginFailure.principal_hash == principal_hash))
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


def current_session(
    db: Annotated[Session, Depends(get_db)],
    authorization: Annotated[str | None, Header()] = None,
) -> AuthSession:
    token = bearer_token(authorization)
    session = db.get(AuthSession, hash_token(token))
    if session is None:
        raise unauthorized()
    user = db.get(User, session.user_id)
    if user is None or not user.is_active:
        raise unauthorized()
    return session


def current_user(
    session: Annotated[AuthSession, Depends(current_session)],
    db: Annotated[Session, Depends(get_db)],
) -> User:
    return db.get(User, session.user_id)


def require_roles(*allowed_roles: str):
    def check_role(user: Annotated[User, Depends(current_user)]) -> User:
        if user.role not in allowed_roles:
            raise HTTPException(status_code=403, detail="Acceso no autorizado")
        return user

    return check_role


@router.get("/me", response_model=UserResponse)
def me(user: Annotated[User, Depends(current_user)]) -> UserResponse:
    return user_response(user)


@router.post("/logout", status_code=204)
def logout(
    db: Annotated[Session, Depends(get_db)],
    authorization: Annotated[str | None, Header()] = None,
) -> None:
    token = bearer_token(authorization)
    db.execute(delete(AuthSession).where(AuthSession.token_hash == hash_token(token)))
    db.commit()
