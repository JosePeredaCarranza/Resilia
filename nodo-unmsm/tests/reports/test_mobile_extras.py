import base64
import hashlib
from io import BytesIO
from uuid import UUID, uuid4

from cryptography.hazmat.primitives.asymmetric.ec import SECP256R1, generate_private_key
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
from cryptography.hazmat.primitives.serialization import Encoding, PrivateFormat, PublicFormat, NoEncryption
from PIL import Image
import rfc8785

from app.services.institutional_signing import encode


def test_signed_notice_and_device_certificate_are_authorized(report_node, monkeypatch, tmp_path):
    node = report_node
    key = Ed25519PrivateKey.generate()
    key_file = tmp_path / "test-only.pem"
    key_file.write_bytes(key.private_bytes(Encoding.PEM, PrivateFormat.PKCS8, NoEncryption()))
    monkeypatch.setenv("RESILIA_SIGNING_KEY_FILE", str(key_file))
    monkeypatch.setenv("RESILIA_AUTHENTICATE_NEARBY", "true")
    member = node.headers("member")
    notice = {"title": "Simulacro", "description": "Aviso de prueba"}
    assert node.client.post("/v1/notices", headers=member, json=notice).status_code == 403
    response = node.client.post("/v1/notices", json=notice)
    assert response.status_code == 201, response.text
    packet = node.client.get("/v1/sync/updates", headers=member).json()["items"][0]
    signature = packet["message"].pop("signature")
    key.public_key().verify(base64.urlsafe_b64decode(signature["value"] + "=="), rfc8785.dumps(packet["message"]))
    published = node.client.get("/v1/mobile/trusted-keys", headers=member).json()
    assert published["revision"] == signature["key_id"]

    public = generate_private_key(SECP256R1()).public_key().public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo)
    peer = UUID(bytes=hashlib.sha256(public).digest()[:16], version=4)
    request = {"peer_id": str(peer), "public_key": encode(public)}
    assert node.client.post("/v1/mobile/peer-certificate", headers=node.headers("external"), json=request).status_code == 403
    signed = node.client.post("/v1/mobile/peer-certificate", headers=member, json=request)
    assert signed.status_code == 200, signed.text
    proof = signed.json()
    value = proof.pop("signature")
    key.public_key().verify(base64.urlsafe_b64decode(value + "=="), b"resilia-peer-certificate-v1\n" + rfc8785.dumps(proof))
    request["peer_id"] = str(uuid4())
    assert node.client.post("/v1/mobile/peer-certificate", headers=member, json=request).status_code == 422


def test_photo_authorization_and_attention_flow(report_node):
    node = report_node
    member = node.headers("member")
    owner = node.client.get("/v1/auth/me", headers=member).json()["id"]
    packet = node.packet(kind="INCIDENT", origin=owner)
    result = node.client.post("/v1/messages/batch", headers=member, json={
        "protocol_version": 1, "batch_id": str(uuid4()), "sender_id": "android-prueba", "messages": [packet],
    })
    assert result.status_code == 200 and result.json()["results"][0]["ack_scope"] == "ACK_NODE"
    path = f"/v1/reports/{packet['message']['id']}"
    photo = BytesIO()
    Image.new("RGB", (40, 40), "white").save(photo, "JPEG", comment=b"Prueba de metadatos")
    image_headers = {**member, "Content-Type": "image/jpeg"}
    assert node.client.put(path + "/photo", headers=image_headers, content=b"no-es-jpeg").status_code == 422
    assert node.client.put(path + "/photo", headers=image_headers, content=photo.getvalue()).status_code == 204
    assert node.client.get(path + "/photo", headers=node.headers("brigadist")).status_code == 404
    stored = node.client.get(path + "/photo")
    assert stored.status_code == 200 and stored.headers["cache-control"] == "private, no-store"
    assert b"Prueba de metadatos" not in stored.content
    action = {"previous": "RECIBIDO", "state": "EN_ATENCION"}
    assert node.client.put(path + "/attention", headers=member, json=action).status_code == 403
    assert node.client.put(path + "/attention", json=action).status_code == 200
    assert node.client.put(path + "/attention", json=action).status_code == 409
    assert node.client.get(path + "/attention", headers=member).json()["state"] == "EN_ATENCION"
    close = {"previous": "EN_ATENCION", "state": "RESUELTO"}
    assert node.client.put(path + "/attention", json=close).status_code == 422
    assert node.client.put(path + "/attention", json={**close, "confirm": True}).json()["state"] == "RESUELTO"
