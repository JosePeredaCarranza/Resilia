import asyncio
import logging
from contextlib import asynccontextmanager, suppress

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy.exc import SQLAlchemyError

from .api.health import router as health_router
from .api.messages import router as messages_router
from .api.reports import router as reports_router
from .api.mobile import router as mobile_router
from .api.institutional import router as institutional_router
from .api.report_extras import purge_expired_photos, router as report_extras_router
from .auth import router as auth_router
from .core.config import cors_origins
from .database import initialize_database
from . import models  # Registers the tables with SQLAlchemy.


async def photo_retention():
    while True:
        try:
            await asyncio.to_thread(purge_expired_photos)
        except SQLAlchemyError:
            logging.getLogger(__name__).warning("No se pudieron eliminar los adjuntos vencidos")
        await asyncio.sleep(3600)


def create_app(*, init_database: bool = True) -> FastAPI:
    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if not init_database:
            yield
            return
        initialize_database()
        retention = asyncio.create_task(photo_retention())
        try:
            yield
        finally:
            retention.cancel()
            with suppress(asyncio.CancelledError):
                await retention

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
    app.include_router(institutional_router)
    app.include_router(report_extras_router)
    return app


app = create_app()
