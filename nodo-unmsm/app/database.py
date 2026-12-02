from sqlalchemy import create_engine
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker

from .core.config import database_url
from .migrations import add_report_indexes, add_user_profile_fields, remove_session_expiry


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


def insert_for(db: Session, model: type[Base]):
    insert = sqlite_insert if db.get_bind().dialect.name == "sqlite" else postgres_insert
    return insert(model)


def initialize_database() -> None:
    Base.metadata.create_all(bind=engine)
    remove_session_expiry(engine)
    add_user_profile_fields(engine)
    add_report_indexes(engine)
    from .repositories.central_outbox import backfill
    from .services.community_alerts import backfill_community_alerts
    from .services.mobile_updates import backfill_mobile_updates

    with SessionLocal.begin() as db:
        backfill(db)
        backfill_mobile_updates(db)
        backfill_community_alerts(db)


def get_db():
    with SessionLocal() as db:
        yield db
