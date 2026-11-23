from contextlib import contextmanager
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import UUID4
from sqlalchemy import select
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.orm import Session

from ..auth import require_roles
from ..database import get_db
from ..models import ReceivedMessage
from ..repositories import reports
from ..schemas.reports import PageQuery, ReceptionPage, ReportFilters, ReportItem, ReportPage, ReportQuery, ReportSummary
from ..services.report_cursor import decode_cursor, encode_cursor


router = APIRouter(
    prefix="/v1/reports", tags=["consultas de reportes"],
    dependencies=[Depends(require_roles("OPERATOR", "ADMIN"))],
)
Database = Annotated[Session, Depends(get_db)]


@contextmanager
def database_read():
    try:
        yield
    except SQLAlchemyError:
        raise HTTPException(status_code=503, detail="No se pudieron consultar los reportes") from None


def cursor_position(token, scope, filters=None):
    try:
        return decode_cursor(token, scope, filters)
    except ValueError as error:
        raise HTTPException(status_code=400, detail=str(error)) from None


@router.get("", response_model=ReportPage)
def report_list(query: Annotated[ReportQuery, Query()], db: Database) -> ReportPage:
    filters = query.filters()
    position = cursor_position(query.cursor, "reports", filters)
    with database_read():
        rows = reports.list_reports(db, filters, query.limit, position)
    items = rows[:query.limit]
    next_cursor = None
    if len(rows) > query.limit:
        last = items[-1].message
        next_cursor = encode_cursor("reports", filters, last["created_at"], last["id"])
    return ReportPage(items=items, next_cursor=next_cursor)


@router.get("/summary", response_model=ReportSummary)
def report_summary(filters: Annotated[ReportFilters, Query()], db: Database) -> ReportSummary:
    with database_read():
        return reports.summarize_reports(db, filters)


@router.get("/{report_id}", response_model=ReportItem)
def report_detail(report_id: UUID4, db: Database) -> ReportItem:
    with database_read():
        report = reports.get_report(db, str(report_id))
    if report is None:
        raise HTTPException(status_code=404, detail="Reporte no encontrado")
    return report


@router.get("/{report_id}/receptions", response_model=ReceptionPage)
def report_receptions(report_id: UUID4, query: Annotated[PageQuery, Query()], db: Database) -> ReceptionPage:
    scope = f"receptions:{report_id}"
    position = cursor_position(query.cursor, scope)
    with database_read():
        if db.scalar(select(ReceivedMessage.id).where(ReceivedMessage.id == str(report_id))) is None:
            raise HTTPException(status_code=404, detail="Reporte no encontrado")
        rows = reports.list_receptions(db, str(report_id), query.limit, position)
    items = rows[:query.limit]
    next_cursor = None
    if len(rows) > query.limit:
        last = items[-1]
        next_cursor = encode_cursor(scope, None, last.accepted_at, last.receipt_id)
    return ReceptionPage(items=items, next_cursor=next_cursor)
