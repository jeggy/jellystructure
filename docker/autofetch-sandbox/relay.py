#!/usr/bin/env python3
"""DEB-8874 (DEB-8850, FR-17.3) -- the sandbox's relay: 127.0.0.1:3128, the only address a program in the sandbox can use to reach anything.

The sandbox has no network. This relay accepts what a program sends to an HTTP proxy -- a plain `GET http://host/path`, or `CONNECT host:443` followed
by TLS -- and hands every request to the backend's proxy over a unix socket, as an absolute-URI request in the clear. For a `CONNECT` it ends TLS here,
with a certificate authority that only the sandbox trusts, so the backend sees each request of an HTTPS conversation, not an opaque tunnel, and can pace,
count and judge it (FR-2). The backend refuses a `CONNECT` itself; this relay is the only thing that ever sees one.

One request per connection: the backend's answer ends with `Connection: close`, and a client that wanted keep-alive opens another. Standard library plus
`cryptography` (for the certificates).
"""
import asyncio
import datetime
import os
import ssl
import sys
import tempfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID

PROXY_SOCKET = os.environ.get("SANDBOX_PROXY_SOCKET", "/run/sandbox/proxy.sock")
CA_DIR = os.environ.get("SANDBOX_CA_DIR", "/opt/sandbox/ca")
LISTEN = ("127.0.0.1", int(os.environ.get("SANDBOX_RELAY_PORT", "3128")))
MAX_BODY = 1_000_000
PLAIN_PORTS = {80, 3000, 5000, 8000, 8080, 8888}
HEAD_LIMIT = 65536

with open(os.path.join(CA_DIR, "ca.pem"), "rb") as f:
    CA_CERT = x509.load_pem_x509_certificate(f.read())
with open(os.path.join(CA_DIR, "ca.key"), "rb") as f:
    CA_KEY = serialization.load_pem_private_key(f.read(), password=None)
LEAF_KEY = rsa.generate_private_key(public_exponent=65537, key_size=2048)
CERT_DIR = tempfile.mkdtemp(prefix="relay-certs-")
CONTEXTS = {}


def context_for(host):
    """A server-side TLS context whose certificate names [host], signed by the sandbox's own authority."""
    if host in CONTEXTS:
        return CONTEXTS[host]
    now = datetime.datetime.now(datetime.timezone.utc)
    try:
        import ipaddress
        san = x509.IPAddress(ipaddress.ip_address(host))
    except ValueError:
        san = x509.DNSName(host)
    cert = (
        x509.CertificateBuilder()
        .subject_name(x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, host[:60])]))
        .issuer_name(CA_CERT.subject)
        .public_key(LEAF_KEY.public_key())
        .serial_number(x509.random_serial_number())
        .not_valid_before(now - datetime.timedelta(days=1))
        .not_valid_after(now + datetime.timedelta(days=30))
        .add_extension(x509.SubjectAlternativeName([san]), critical=False)
        .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
        .sign(CA_KEY, hashes.SHA256())
    )
    base = os.path.join(CERT_DIR, str(len(CONTEXTS)))
    with open(base + ".crt", "wb") as f:
        f.write(cert.public_bytes(serialization.Encoding.PEM))
    with open(base + ".key", "wb") as f:
        f.write(LEAF_KEY.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.load_cert_chain(base + ".crt", base + ".key")
    CONTEXTS[host] = ctx
    return ctx


async def read_head(reader):
    data = await reader.readuntil(b"\r\n\r\n")
    if len(data) > HEAD_LIMIT:
        raise ValueError("head too long")
    lines = data[:-4].decode("latin-1").split("\r\n")
    headers = []
    for line in lines[1:]:
        k, _, v = line.partition(":")
        headers.append((k.strip(), v.strip()))
    return lines[0], headers


def header(headers, name):
    for k, v in headers:
        if k.lower() == name:
            return v
    return None


async def read_body(reader, headers):
    if (header(headers, "transfer-encoding") or "").lower() == "chunked":
        body = b""
        while True:
            size = int((await reader.readline()).split(b";")[0].strip() or b"0", 16)
            if size == 0:
                while (await reader.readline()).strip():
                    pass  # trailers
                return body
            body += await reader.readexactly(size)
            await reader.readexactly(2)
            if len(body) > MAX_BODY:
                raise ValueError("body too large")
    length = int(header(headers, "content-length") or 0)
    if length > MAX_BODY:
        raise ValueError("body too large")
    return await reader.readexactly(length) if length else b""


async def forward(method, url, headers, body, writer):
    """Sends one absolute-URI request to the backend and copies its answer back until it closes."""
    try:
        up_reader, up_writer = await asyncio.open_unix_connection(PROXY_SOCKET)
    except OSError as e:
        return await fail(writer, 502, "The sandbox's proxy is not there: %s" % e)
    keep = [(k, v) for k, v in headers if k.lower() not in ("proxy-connection", "connection", "keep-alive", "content-length", "transfer-encoding")]
    out = ["%s %s HTTP/1.1" % (method, url)] + ["%s: %s" % kv for kv in keep]
    if body:
        out.append("Content-Length: %d" % len(body))
    out.append("Connection: close")
    up_writer.write(("\r\n".join(out) + "\r\n\r\n").encode("latin-1") + body)
    await up_writer.drain()
    try:
        while True:
            chunk = await up_reader.read(65536)
            if not chunk:
                break
            writer.write(chunk)
            await writer.drain()
    finally:
        up_writer.close()


async def fail(writer, status, text):
    data = text.encode()
    writer.write(b"HTTP/1.1 %d X\r\nContent-Type: text/plain\r\nContent-Length: %d\r\nConnection: close\r\n\r\n" % (status, len(data)) + data)
    await writer.drain()


async def handle(reader, writer):
    try:
        first, headers = await asyncio.wait_for(read_head(reader), 30)
        method, target, _ = first.split(" ", 2)
        if method.upper() == "CONNECT":
            host, _, port = target.rpartition(":")
            writer.write(b"HTTP/1.1 200 Connection established\r\n\r\n")
            await writer.drain()
            # A client may tunnel plain HTTP through CONNECT as well (Node's fetch does). Those ports carry no TLS; every other port does.
            tls = int(port or 443) not in PLAIN_PORTS
            if tls:
                await writer.start_tls(context_for(host.strip("[]")))
            first, headers = await asyncio.wait_for(read_head(reader), 30)
            method, path, _ = first.split(" ", 2)
            if path.startswith("http://") or path.startswith("https://"):
                url = path
            else:
                default = 443 if tls else 80
                url = "%s://%s%s" % ("https" if tls else "http", host if int(port or default) == default else "%s:%s" % (host, port), path)
            body = await read_body(reader, headers)
            await forward(method, url, headers, body, writer)
        else:
            body = await read_body(reader, headers)
            await forward(method, target, headers, body, writer)
    except (asyncio.IncompleteReadError, asyncio.TimeoutError, ConnectionError, ssl.SSLError, ValueError, asyncio.LimitOverrunError):
        pass
    finally:
        try:
            writer.close()
        except Exception:
            pass


async def main():
    server = await asyncio.start_server(handle, *LISTEN, limit=1 << 20)
    print("relay: listening on %s:%d, proxy at %s" % (LISTEN[0], LISTEN[1], PROXY_SOCKET), flush=True)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
