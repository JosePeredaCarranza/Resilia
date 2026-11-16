from datetime import datetime
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from .messages import UUID4_PATTERN


Uuid = Annotated[str, Field(pattern=UUID4_PATTERN)]
Utc = Annotated[str, Field(pattern=r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$")]
RejectReason = Literal["INVALID_FORMAT", "UNSUPPORTED_VERSION", "INVALID_SIGNATURE", "EXPIRED", "HOP_LIMIT", "ID_CONFLICT", "PAYLOAD_TOO_LARGE", "UNAUTHORIZED"]


class CentralResponse(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    protocol_version: Annotated[int, Field(ge=1, le=1)]
    batch_id: Uuid
    receiver_id: Annotated[str, Field(min_length=1, max_length=128)]
    results: Annotated[list[object], Field(max_length=50)]


class CentralResult(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    message_id: Uuid
    result: Literal["ACCEPTED", "ALREADY_PRESENT", "REJECTED"]
    reason: RejectReason | None = None
    ack_scope: Literal["ACK_CENTRAL"] | None = None
    receipt_id: Uuid | None = None
    accepted_at: Utc | None = None

    @field_validator("accepted_at")
    @classmethod
    def valid_date(cls, value):
        if value is not None:
            datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ")
        return value

    @model_validator(mode="after")
    def valid_result(self):
        if self.result == "REJECTED":
            if self.reason is None or any((self.ack_scope, self.receipt_id, self.accepted_at)):
                raise ValueError("Un rechazo no contiene un acuse")
        elif self.reason is not None or not all((self.ack_scope, self.receipt_id, self.accepted_at)):
            raise ValueError("La entrega requiere ACK_CENTRAL, comprobante y fecha")
        return self
