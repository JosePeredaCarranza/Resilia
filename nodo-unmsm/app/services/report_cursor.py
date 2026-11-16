import base64
import binascii
import hashlib
import json
import re
from typing import Literal

from pydantic import BaseModel, ConfigDict, UUID4, ValidationError

from ..schemas.reports import ReportFilters, UtcTimestamp


class CursorPosition(BaseModel):
    model_config = ConfigDict(extra="forbid")

    timestamp: UtcTimestamp
    id: UUID4


class ReportCursor(BaseModel):
    model_config = ConfigDict(extra="forbid")

    version: Literal[1]
    scope: str
    filters_hash: str
    position: CursorPosition


def filters_hash(filters: ReportFilters | None) -> str:
    content = filters.model_dump_json() if filters else "{}"
    return hashlib.sha256(content.encode()).hexdigest()


def encode_cursor(scope: str, filters: ReportFilters | None, timestamp: str, id: str) -> str:
    cursor = ReportCursor(
        version=1, scope=scope, filters_hash=filters_hash(filters),
        position=CursorPosition(timestamp=timestamp, id=id),
    )
    return base64.urlsafe_b64encode(cursor.model_dump_json().encode()).decode().rstrip("=")


def decode_cursor(token: str | None, scope: str, filters: ReportFilters | None) -> CursorPosition | None:
    if token is None:
        return None
    try:
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,2048}", token):
            raise ValueError()
        raw = base64.b64decode(token + "=" * (-len(token) % 4), altchars=b"-_", validate=True)
        cursor = ReportCursor.model_validate(json.loads(raw))
        if cursor.scope != scope or cursor.filters_hash != filters_hash(filters):
            raise ValueError()
        return cursor.position
    except (ValueError, ValidationError, binascii.Error):
        raise ValueError("Cursor inválido o incompatible con esta consulta") from None
