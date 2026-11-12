from sqlalchemy import create_engine
from sqlalchemy.orm import DeclarativeBase, sessionmaker

from .core.config import database_url


url = database_url()
backend = url.get_backend_name()
connect_args = {}
if backend == "sqlite":
    connect_args["check_same_thread"] = False
elif backend == "postgresql":
    connect_args["connect_timeout"] = 3

engine = create_engine(url, connect_args=connect_args, pool_pre_ping=True)
SessionLocal = sessionmaker(bind=engine, expire_on_commit=False)


class Base(DeclarativeBase):
    pass


def get_db():
    with SessionLocal() as db:
        yield db
