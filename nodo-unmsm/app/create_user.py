import argparse
from getpass import getpass

from sqlalchemy import select

from .database import Base, SessionLocal, engine
from .models import User
from .security import hash_password


ROLES = ("UNIVERSITY_USER", "BRIGADIST", "OPERATOR", "ADMIN", "EXTERNAL")


def main() -> None:
    parser = argparse.ArgumentParser(description="Crear una cuenta RESILIA")
    parser.add_argument("username", help="Correo institucional o usuario")
    parser.add_argument("--role", choices=ROLES, default="UNIVERSITY_USER")
    args = parser.parse_args()

    username = args.username.strip().casefold()
    if not username:
        parser.error("El usuario no puede estar vacío")
    password = getpass("Contraseña: ")
    confirmation = getpass("Repite la contraseña: ")
    if not password or password != confirmation:
        parser.error("Las contraseñas no coinciden o están vacías")

    Base.metadata.create_all(bind=engine)
    with SessionLocal() as db:
        if db.scalar(select(User).where(User.username == username)):
            parser.error("Ese usuario ya existe")
        db.add(User(username=username, password_hash=hash_password(password), role=args.role))
        db.commit()
    print(f"Usuario {username} creado con rol {args.role}")


if __name__ == "__main__":
    main()
