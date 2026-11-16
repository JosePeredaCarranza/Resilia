import json

import httpx
import rfc8785
from pydantic import ValidationError

from ..core.central_config import CentralConfig
from ..schemas.central import CentralResponse
from ..schemas.messages import MAX_BATCH_BYTES


class CentralError(Exception):
    """Código controlado sin cuerpo, URL ni credenciales del servidor remoto."""


def unique_object(pairs):
    value = {}
    for key, item in pairs:
        if key in value:
            raise ValueError("Clave repetida")
        value[key] = item
    return value


class CentralClient:
    def __init__(self, config: CentralConfig, *, transport=None):
        self.config = config
        self.http = httpx.Client(timeout=10, follow_redirects=False, transport=transport)

    def close(self):
        self.http.close()

    def send(self, batch: dict) -> CentralResponse:
        body = rfc8785.dumps(batch)
        if len(body) > MAX_BATCH_BYTES:
            raise CentralError("BATCH_TOO_LARGE")
        try:
            with self.http.stream("POST", self.config.base_url.rstrip("/") + "/v1/messages/batch", content=body,
                headers={"Authorization": f"Bearer {self.config.token}", "Content-Type": "application/json"}) as response:
                if response.status_code != 200:
                    raise CentralError(f"HTTP_{response.status_code}")
                data = bytearray()
                for chunk in response.iter_bytes():
                    if len(data) + len(chunk) > MAX_BATCH_BYTES:
                        raise CentralError("RESPONSE_TOO_LARGE")
                    data.extend(chunk)
        except httpx.TimeoutException:
            raise CentralError("TIMEOUT") from None
        except httpx.HTTPError:
            raise CentralError("NETWORK") from None
        try:
            result = CentralResponse.model_validate(json.loads(bytes(data).decode("utf-8"), object_pairs_hook=unique_object))
            if result.batch_id != batch["batch_id"] or result.receiver_id != self.config.receiver_id:
                raise ValueError()
            return result
        except (ValueError, ValidationError, RecursionError):
            raise CentralError("INVALID_RESPONSE") from None
