from datetime import datetime
from typing import Annotated, Any, Literal, get_args

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, model_validator


ReportType = Literal["SOS", "INCIDENT", "NOTICE", "REPORT_CONFIRMATION", "DELIVERY_RECEIPT", "CHECK_IN"]
Priority = Literal["P1", "P2", "P3", "P4", "P5"]
REPORT_TYPES = get_args(ReportType)
PRIORITIES = get_args(Priority)


def valid_utc(value: str) -> str:
    datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ")
    return value


UtcTimestamp = Annotated[
    str, Field(pattern=r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$"), AfterValidator(valid_utc),
]


class ReportFilters(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: ReportType | None = None
    priority: Priority | None = None
    origin_id: Annotated[str, Field(min_length=1, max_length=128)] | None = None
    created_from: UtcTimestamp | None = None
    created_to: UtcTimestamp | None = None

    @model_validator(mode="after")
    def ordered_dates(self):
        if self.created_from and self.created_to and self.created_from > self.created_to:
            raise ValueError("created_from debe ser anterior o igual a created_to")
        return self


class PageQuery(BaseModel):
    model_config = ConfigDict(extra="forbid")

    limit: Annotated[int, Field(ge=1, le=100)] = 50
    cursor: Annotated[str, Field(min_length=1, max_length=2048)] | None = None


class ReportQuery(ReportFilters, PageQuery):
    def filters(self) -> ReportFilters:
        return ReportFilters(**self.model_dump(include=set(ReportFilters.model_fields)))


class ReportItem(BaseModel):
    message: dict[str, Any]
    authenticity: str
    ack_node: bool
    reception_count: int
    first_received_at: str | None
    last_received_at: str | None
    min_hop_count: int | None


class ReportPage(BaseModel):
    items: list[ReportItem]
    next_cursor: str | None


class ReceptionItem(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    receipt_id: str
    message_id: str
    batch_id: str
    sender_id: str
    hop_count: int
    accepted_at: str
    ack_scope: Literal["ACK_NODE"] = "ACK_NODE"


class ReceptionPage(BaseModel):
    items: list[ReceptionItem]
    next_cursor: str | None


class ReportSummary(BaseModel):
    total_reports: int = 0
    total_receptions: int = 0
    by_type: dict[str, int] = Field(default_factory=lambda: dict.fromkeys(REPORT_TYPES, 0))
    by_priority: dict[str, int] = Field(default_factory=lambda: dict.fromkeys(PRIORITIES, 0))
    by_authenticity: dict[str, int] = Field(default_factory=dict)
