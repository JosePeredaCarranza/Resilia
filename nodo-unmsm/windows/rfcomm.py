"""Servicio Bluetooth clásico de Windows. Python 3.14, sin dependencias externas."""
from contextlib import contextmanager
import ctypes as ct
import socket
import struct


NS_BTH = 16
BT_PORT_ANY = 0xFFFFFFFF
REGISTER, DELETE = 0, 2


class SocketAddress(ct.Structure):
    _fields_ = [("address", ct.c_void_p), ("size", ct.c_int)]


class AddressInfo(ct.Structure):
    _fields_ = [
        ("local", SocketAddress), ("remote", SocketAddress),
        ("socket_type", ct.c_int), ("protocol", ct.c_int),
    ]


class Service(ct.Structure):
    """WSAQUERYSETW de Winsock. Los punteros opcionales quedan a cero."""
    _fields_ = [
        ("size", ct.c_uint32), ("name", ct.c_wchar_p), ("service_id", ct.c_void_p),
        ("version", ct.c_void_p), ("comment", ct.c_wchar_p), ("namespace", ct.c_uint32),
        ("provider", ct.c_void_p), ("context", ct.c_wchar_p), ("protocol_count", ct.c_uint32),
        ("protocols", ct.c_void_p), ("query", ct.c_wchar_p), ("address_count", ct.c_uint32),
        ("addresses", ct.POINTER(AddressInfo)), ("flags", ct.c_uint32), ("blob", ct.c_void_p),
    ]


@contextmanager
def advertise(channel, service_id):
    """Publica el UUID en SDP mientras el receptor está escuchando."""
    winsock = ct.WinDLL("ws2_32")
    publish = winsock.WSASetServiceW
    publish.argtypes = [ct.POINTER(Service), ct.c_int, ct.c_uint32]
    # SOCKADDR_BTH usa alineación de un byte, incluso en Windows de 64 bits.
    raw = struct.pack("<HQ16sI", socket.AF_BLUETOOTH, 0, bytes(16), channel)
    address = ct.create_string_buffer(raw, len(raw))
    guid = ct.create_string_buffer(service_id.bytes_le, 16)
    info = AddressInfo(local=SocketAddress(ct.addressof(address), len(raw)),
                       socket_type=socket.SOCK_STREAM, protocol=socket.BTPROTO_RFCOMM)
    service = Service(size=ct.sizeof(Service), name="RESILIA", service_id=ct.addressof(guid),
                      namespace=NS_BTH, address_count=1, addresses=ct.pointer(info))
    if publish(ct.byref(service), REGISTER, 0):
        raise ct.WinError(winsock.WSAGetLastError())
    try:
        yield
    finally:
        if publish(ct.byref(service), DELETE, 0):
            raise ct.WinError(winsock.WSAGetLastError())


@contextmanager
def listen(service_id):
    with socket.socket(socket.AF_BLUETOOTH, socket.SOCK_STREAM, socket.BTPROTO_RFCOMM) as listener:
        # El canal solo acepta TLS 1.3 en receptor.py. No se solicita vinculación al sistema.
        listener.bind(("00:00:00:00:00:00", BT_PORT_ANY))
        listener.listen(5)
        listener.settimeout(1)
        with advertise(listener.getsockname()[1], service_id):
            yield listener
