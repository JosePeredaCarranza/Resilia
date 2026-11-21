from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from .api.health import router as health_router
from .api.messages import router as messages_router
from .api.reports import router as reports_router
from .api.mobile import router as mobile_router
from .auth import router as auth_router
from .core.config import cors_origins
from .database import initialize_database
from . import models  # Registers the tables with SQLAlchemy.


def create_app(*, init_database: bool = True) -> FastAPI:
    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if init_database:
            initialize_database()
        yield

    app = FastAPI(title="Nodo RESILIA UNMSM", lifespan=lifespan)
    app.add_middleware(
        CORSMiddleware,
        allow_origins=cors_origins(),
        allow_methods=["GET", "POST", "PUT"],
        allow_headers=["Authorization", "Content-Type"],
    )
    app.include_router(health_router)
    app.include_router(auth_router)
    app.include_router(messages_router)
    app.include_router(reports_router)
    app.include_router(mobile_router)
    return app


app = create_app()
