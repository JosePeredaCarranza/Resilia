import base64
import hashlib
import hmac
import json
import os
import re
import time


GRANT_SECONDS = 7 * 24 * 60 * 60


def enabled() -> bool:
    from .central_config import CentralConfig
    try:
        _key()
        return CentralConfig.from_env().base_url.startswith("https://")
    except ValueError:
        return False


def _key() -> bytes:
    key = os.getenv("RESILIA_CENTRAL_MOBILE_KEY", "").encode()
    if len(key) < 32:
        raise ValueError("Configura una clave móvil central de al menos 32 bytes")
    return key


def _sign(payload: str) -> str:
    return hmac.new(_key(), ("resilia-central-upload-v1." + payload).encode("ascii"), hashlib.sha256).hexdigest()


def issue_grant(owner: str, receiver: str) -> tuple[str, int]:
    expiry = int(time.time()) + GRANT_SECONDS
    encoded = base64.urlsafe_b64encode(
        json.dumps({"sub": owner, "aud": receiver, "exp": expiry}, separators=(",", ":")).encode()
    ).decode().rstrip("=")
    return f"rsl1.{encoded}.{_sign(encoded)}", expiry


def grant_owner(token: str, receiver: str, uuid_pattern: str) -> str | None:
    if len(token) > 1024:
        return None
    try:
        version, encoded, signature = token.split(".")
        if version != "rsl1" or not re.fullmatch(r"[A-Za-z0-9_-]+", encoded):
            return None
        if not hmac.compare_digest(signature, _sign(encoded)):
            return None
        claims = json.loads(base64.urlsafe_b64decode(encoded + "=" * (-len(encoded) % 4)))
        if claims["aud"] != receiver or type(claims["exp"]) is not int or claims["exp"] <= time.time():
            return None
        owner = claims["sub"]
        return owner if re.fullmatch(uuid_pattern, owner) else None
    except (ValueError, TypeError, KeyError):
        return None
