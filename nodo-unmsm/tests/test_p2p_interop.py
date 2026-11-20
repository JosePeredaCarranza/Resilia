import json
from datetime import UTC, datetime
from pathlib import Path

import pytest

from app.services.message_validation import ValidPacket, validate_packet


VECTORS = json.loads(
    (Path(__file__).resolve().parents[2] / "docs/protocols/test-vectors/p2p-interop-v1.json")
    .read_text(encoding="utf-8")
)
NOW = datetime(2026, 10, 31, 12, tzinfo=UTC)


@pytest.mark.parametrize("case", VECTORS["signatures"], ids=lambda case: case["name"])
def test_p2p_signature_encoding_and_canonical_hash(case):
    packet = VECTORS["packet"]
    signed_packet = {
        **packet,
        "message": {
            **packet["message"],
            "signature": {
                "algorithm": "Ed25519",
                "key_id": VECTORS["key_id"],
                "value": case["value"],
            },
        },
    }

    result = validate_packet(signed_packet, NOW)

    if case["expected"] == "INVALID_SIGNATURE":
        assert result == "INVALID_SIGNATURE"
    else:
        assert isinstance(result, ValidPacket)
        assert result.authenticity == case["expected"]
        assert result.content_hash == VECTORS["content_hash"]


def test_http_ingest_accepts_the_packet_at_its_maximum_peer_hop():
    packet = VECTORS["packet"]
    at_hop_limit = {
        **packet,
        "transit": {"hop_count": packet["message"]["max_hops"]},
    }

    result = validate_packet(at_hop_limit, NOW)

    assert isinstance(result, ValidPacket)
    assert result.hop_count == packet["message"]["max_hops"]
    assert result.content_hash == VECTORS["content_hash"]
