from sqlalchemy import inspect, text
from sqlalchemy.engine import Engine


def report_date_expression(dialect: str) -> str:
    if dialect == "postgresql":
        return "(received_messages.message ->> 'created_at')"
    return """json_extract(received_messages.message, '$."created_at"')"""


def add_report_indexes(engine: Engine) -> None:
    with engine.begin() as connection:
        expression = report_date_expression(connection.dialect.name).replace("received_messages.", "")
        connection.execute(text(
            f"CREATE INDEX IF NOT EXISTS ix_received_messages_date_id ON received_messages ({expression} DESC, id DESC)"
        ))
        connection.execute(text(
            "CREATE INDEX IF NOT EXISTS ix_message_receptions_latest ON message_receptions "
            "(message_id, accepted_at DESC, receipt_id DESC)"
        ))


def add_user_profile_fields(engine: Engine) -> None:
    """Upgrade existing node databases without changing any account or session IDs."""
    fields = (("public_identifier", 10), ("display_name", 150), ("phone", 24))
    with engine.begin() as connection:
        inspector = inspect(connection)
        columns = {column["name"] for column in inspector.get_columns("users")}
        if all(name in columns for name, _ in fields) and any(
            index["name"] == "ix_users_public_identifier" for index in inspector.get_indexes("users")
        ):
            return
        if connection.dialect.name == "postgresql":
            connection.execute(text("LOCK TABLE users IN ACCESS EXCLUSIVE MODE"))
            columns = {column["name"] for column in inspect(connection).get_columns("users")}
        for name, size in fields:
            if name not in columns:
                connection.execute(text(f"ALTER TABLE users ADD COLUMN {name} VARCHAR({size})"))
        connection.execute(text(
            "CREATE UNIQUE INDEX IF NOT EXISTS ix_users_public_identifier ON users (public_identifier)"
        ))


def remove_session_expiry(engine: Engine) -> None:
    """Preserve session tokens when upgrading the former one-hour schema."""
    with engine.begin() as connection:
        columns = inspect(connection).get_columns("auth_sessions")
        if not any(column["name"] == "expires_at" for column in columns):
            return
        if connection.dialect.name == "postgresql":
            statement = "ALTER TABLE auth_sessions DROP COLUMN IF EXISTS expires_at"
        elif connection.dialect.name == "sqlite":
            statement = "ALTER TABLE auth_sessions DROP COLUMN expires_at"
        else:
            raise RuntimeError("La migración de sesiones requiere PostgreSQL o SQLite")
        connection.execute(text(statement))
