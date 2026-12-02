from sqlalchemy import and_, func, literal_column, or_, select
from sqlalchemy.orm import Session

from ..models import MessageReception, ReceivedMessage
from ..migrations import report_date_expression
from ..schemas.reports import ReceptionItem, ReportFilters, ReportItem, ReportSummary
from ..services.report_cursor import CursorPosition


def filter_conditions(filters: ReportFilters, created_at):
    conditions = []
    for field in ("type", "priority", "origin_id"):
        value = getattr(filters, field)
        if value is not None:
            conditions.append(ReceivedMessage.message[field].as_string() == value)
    if filters.created_from:
        conditions.append(created_at >= filters.created_from)
    if filters.created_to:
        conditions.append(created_at <= filters.created_to)
    return conditions


def reception_totals(*conditions):
    return select(
        MessageReception.message_id,
        func.count().label("count"),
        func.min(MessageReception.accepted_at).label("first_received_at"),
        func.max(MessageReception.accepted_at).label("last_received_at"),
        func.min(MessageReception.hop_count).label("min_hop_count"),
    ).where(*conditions).group_by(MessageReception.message_id).subquery()


def report_select(*reception_conditions):
    totals = reception_totals(*reception_conditions)
    return select(
        ReceivedMessage, func.coalesce(totals.c.count, 0),
        totals.c.first_received_at, totals.c.last_received_at, totals.c.min_hop_count,
    ).outerjoin(totals, totals.c.message_id == ReceivedMessage.id)


def report_item(row) -> ReportItem:
    message, count, first, last, hops = row
    return ReportItem(
        message=message.message, authenticity=message.authenticity, ack_node=count > 0,
        reception_count=count, first_received_at=first, last_received_at=last, min_hop_count=hops,
    )


def older_than(timestamp_column, id_column, position: CursorPosition):
    return or_(
        timestamp_column < position.timestamp,
        and_(timestamp_column == position.timestamp, id_column < str(position.id)),
    )


def list_reports(db: Session, filters: ReportFilters, limit: int, position: CursorPosition | None):
    created_at = literal_column(report_date_expression(db.get_bind().dialect.name))
    page = select(ReceivedMessage.id).where(*filter_conditions(filters, created_at))
    if position:
        page = page.where(older_than(created_at, ReceivedMessage.id, position))
    page = page.order_by(created_at.desc(), ReceivedMessage.id.desc()).limit(limit + 1).cte("report_page")
    query = (
        report_select(MessageReception.message_id.in_(select(page.c.id)))
        .join(page, page.c.id == ReceivedMessage.id)
        .order_by(created_at.desc(), ReceivedMessage.id.desc())
    )
    return [report_item(row) for row in db.execute(query)]


def get_report(db: Session, report_id: str) -> ReportItem | None:
    query = report_select(MessageReception.message_id == report_id)
    row = db.execute(query.where(ReceivedMessage.id == report_id)).first()
    return report_item(row) if row else None


def list_receptions(db: Session, report_id: str, limit: int, position: CursorPosition | None):
    query = select(MessageReception).where(MessageReception.message_id == report_id)
    if position:
        query = query.where(older_than(MessageReception.accepted_at, MessageReception.receipt_id, position))
    query = query.order_by(MessageReception.accepted_at.desc(), MessageReception.receipt_id.desc())
    return [ReceptionItem.model_validate(row) for row in db.scalars(query.limit(limit + 1))]


def summarize_reports(db: Session, filters: ReportFilters) -> ReportSummary:
    created_at = literal_column(report_date_expression(db.get_bind().dialect.name))
    conditions = filter_conditions(filters, created_at)
    if conditions:
        reports = select(ReceivedMessage.id).where(*conditions)
        totals = reception_totals(MessageReception.message_id.in_(reports))
    else:
        totals = reception_totals()
    message_type = ReceivedMessage.message["type"].as_string()
    priority = ReceivedMessage.message["priority"].as_string()
    query = select(
        message_type, priority, ReceivedMessage.authenticity, func.count(),
        func.coalesce(func.sum(totals.c.count), 0),
    ).outerjoin(totals, totals.c.message_id == ReceivedMessage.id)
    query = query.where(*conditions).group_by(message_type, priority, ReceivedMessage.authenticity)
    summary = ReportSummary()
    for kind, level, authenticity, count, receptions in db.execute(query):
        summary.total_reports += count
        summary.total_receptions += int(receptions)
        summary.by_type[kind] += count
        summary.by_priority[level] += count
        summary.by_authenticity[authenticity] = summary.by_authenticity.get(authenticity, 0) + count
    return summary
