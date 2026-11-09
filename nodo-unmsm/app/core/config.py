import os

from sqlalchemy.engine import URL, make_url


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
