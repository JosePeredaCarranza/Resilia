from sqlalchemy import inspect, text
from sqlalchemy.engine import Engine


def add_user_profile_fields(engine: Engine) -> None:
    """Upgrade existing node databases without changing any account or session IDs."""
    with engine.begin() as connection:
        if connection.dialect.name == "postgresql":
            connection.execute(text("LOCK TABLE users IN ACCESS EXCLUSIVE MODE"))
        columns = {column["name"] for column in inspect(connection).get_columns("users")}
        for name, size in (("public_identifier", 10), ("display_name", 150), ("phone", 24)):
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
