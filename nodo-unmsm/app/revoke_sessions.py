import argparse

from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from .database import SessionLocal, initialize_database
from .models import AuthSession, BluetoothUploadGrant, User


def revoke_user_sessions(db: Session, username: str) -> int:
    user = db.scalar(select(User).where(User.username == username.strip().casefold()))
    if user is None:
        raise ValueError("Ese usuario no existe")
    sessions = select(AuthSession.token_hash).where(AuthSession.user_id == user.id)
    db.execute(delete(BluetoothUploadGrant).where(BluetoothUploadGrant.session_hash.in_(sessions)))
    result = db.execute(delete(AuthSession).where(AuthSession.user_id == user.id))
    db.commit()
    return result.rowcount


def main() -> None:
    parser = argparse.ArgumentParser(description="Revocar sesiones por solicitud del titular")
    parser.add_argument("username", help="Cuenta que solicita la revocación, por ejemplo por pérdida del teléfono")
    args = parser.parse_args()
    initialize_database()
    with SessionLocal() as db:
        try:
            count = revoke_user_sessions(db, args.username)
        except ValueError as error:
            parser.error(str(error))
    print(f"Sesiones revocadas: {count}")


if __name__ == "__main__":
    main()
