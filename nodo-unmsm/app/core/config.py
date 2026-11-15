import os
from urllib.parse import urlsplit

from sqlalchemy.engine import URL, make_url


def cors_origins() -> list[str]:
    origins = []
    error_message = "RESILIA_CORS_ORIGINS debe contener orígenes HTTP(S) exactos, sin rutas ni comodines"
    for value in os.getenv("RESILIA_CORS_ORIGINS", "").split(","):
        origin = value.strip()
        if not origin:
            continue
        try:
            url = urlsplit(origin)
            url.port  # Validate the port when one is present.
        except ValueError:
            raise ValueError(error_message) from None
        if (
            url.scheme not in ("http", "https") or not url.hostname or
            url.username is not None or url.password is not None or
            url.path or url.query or url.fragment or "*" in origin
        ):
            raise ValueError(error_message)
        if origin not in origins:
            origins.append(origin)
    return origins


def database_url() -> URL:
    configured_url = os.getenv("RESILIA_DATABASE_URL")
    if configured_url:
        return make_url(configured_url)

    host = os.getenv("RESILIA_DATABASE_HOST")
    if host:
        return URL.create(
            "postgresql+psycopg",
            username=os.environ["POSTGRES_USER"],
            password=os.environ["POSTGRES_PASSWORD"],
            host=host,
            database=os.environ["POSTGRES_DB"],
        )

    return make_url("sqlite:///./resilia.db")
