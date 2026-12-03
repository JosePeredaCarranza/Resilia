from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field

from .messages import UUID4_PATTERN


class OwnMessageStatusRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    protocol_version: Annotated[int, Field(ge=1, le=1)]
    message_ids: Annotated[list[Annotated[str, Field(pattern=UUID4_PATTERN)]], Field(max_length=50)]


class MobileReceipt(BaseModel):
    scope: Literal["ACK_NODE", "ACK_CENTRAL"]
    receiver_id: str
    receipt_id: str
    accepted_at: str


class OwnMessageStatus(BaseModel):
    message_id: str
    node: MobileReceipt | None
    central: MobileReceipt | None
    central_state: str | None
    central_reason: str | None
    proofs: list[dict] = Field(default_factory=list)


class OwnMessageStatusPage(BaseModel):
    protocol_version: Literal[1] = 1
    items: list[OwnMessageStatus]


class MobileUpdatesPage(BaseModel):
    protocol_version: Literal[1] = 1
    items: list[dict]
    next_cursor: str
    has_more: bool


class CommunityAlert(BaseModel):
    report_id: Annotated[str, Field(pattern=UUID4_PATTERN)]
    type: Literal["SOS", "INCIDENT"]
    priority: Literal["P1", "P2", "P3", "P4", "P5"]
    published_at: str
    expires_at: str


class CommunityAlertsPage(BaseModel):
    protocol_version: Literal[1] = 1
    items: list[CommunityAlert]
    next_cursor: str
    has_more: bool


class MobileSentItem(BaseModel):
    packet: dict
    node: MobileReceipt


class MobileSentPage(BaseModel):
    protocol_version: Literal[1] = 1
    items: list[MobileSentItem]
    next_cursor: str
    has_more: bool
    receipt_revision: str = "0"
    central_route: bool = False
    trust_revision: str | None = None
    photos: bool = False
    nearby_auth: bool = False
