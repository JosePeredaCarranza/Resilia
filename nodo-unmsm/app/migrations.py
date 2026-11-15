from sqlalchemy import inspect, text
from sqlalchemy.engine import Engine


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
