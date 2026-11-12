from contextlib import asynccontextmanager

from fastapi import FastAPI

from .api.health import router as health_router
from .api.messages import router as messages_router
from .auth import router as auth_router
from .database import Base, engine
from . import models  # Registers the tables with SQLAlchemy.


def create_app(*, init_database: bool = True) -> FastAPI:
    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if init_database:
            Base.metadata.create_all(bind=engine)
        yield

    app = FastAPI(title="Nodo RESILIA UNMSM", lifespan=lifespan)
    app.include_router(health_router)
    app.include_router(auth_router)
    app.include_router(messages_router)
    return app


app = create_app()
