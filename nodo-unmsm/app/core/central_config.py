import os
import re
from dataclasses import dataclass, field
from urllib.parse import urlsplit


@dataclass(frozen=True)
class CentralConfig:
    base_url: str
    token: str = field(repr=False)
    receiver_id: str
    node_id: str

    def __post_init__(self):
        try:
            url = urlsplit(self.base_url)
            url.port
        except ValueError:
            raise ValueError("RESILIA_CENTRAL_URL no es válida") from None
        local_http = url.scheme == "http" and url.hostname in ("127.0.0.1", "localhost", "::1")
        if (not url.hostname or not (url.scheme == "https" or local_http) or url.username is not None
                or url.password is not None or url.query or url.fragment or "\\" in self.base_url):
            raise ValueError("RESILIA_CENTRAL_URL requiere HTTPS; HTTP solo se permite en localhost para pruebas")
        if not re.fullmatch(r"[A-Za-z0-9._~+/-]+=*", self.token):
            raise ValueError("Configurar RESILIA_CENTRAL_TOKEN con un Bearer válido")
        if any(not value.strip() or len(value) > 128 for value in (self.receiver_id, self.node_id)):
            raise ValueError("Configurar identidades de nodo y central de 1 a 128 caracteres")
        if self.receiver_id == self.node_id:
            raise ValueError("La identidad central debe diferir de la del nodo universitario")

    @classmethod
    def from_env(cls):
        return cls(
            os.getenv("RESILIA_CENTRAL_URL", "").strip().rstrip("/"),
            os.getenv("RESILIA_CENTRAL_TOKEN", "").strip(),
            os.getenv("RESILIA_CENTRAL_RECEIVER_ID", "").strip(),
            os.getenv("RESILIA_NODE_ID", "resilia-unmsm-01").strip(),
        )
