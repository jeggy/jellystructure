# DEB-8874 (DEB-8850, FR-17.1) -- the Auto-fetch investigation's sandbox.
#
# Python 3, Node, ffmpeg, a current yt-dlp and Playwright with Chromium, for a model that is working out how a site serves its videos. The container has no
# network at all (compose: `network_mode: none`); it talks to the backend over two unix sockets in a shared directory, and every request a program in it makes
# goes through relay.py to the backend's paced proxy. It holds no library, no /config, no database and no Docker socket; it runs as 1000:1000.
FROM debian:bookworm-slim

ARG NODE_MAJOR=22
ENV DEBIAN_FRONTEND=noninteractive \
    PYTHONDONTWRITEBYTECODE=1 \
    PLAYWRIGHT_BROWSERS_PATH=/opt/pw

RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl gnupg openssl bash procps jq git unzip xz-utils less file libatomic1 \
        python3 python3-pip python3-venv python3-cryptography libnss3-tools ffmpeg \
    && mkdir -p /etc/apt/keyrings \
    && curl -fsSL https://deb.nodesource.com/gpgkey/nodesource-repo.gpg.key | gpg --dearmor -o /etc/apt/keyrings/nodesource.gpg \
    && echo "deb [signed-by=/etc/apt/keyrings/nodesource.gpg] https://deb.nodesource.com/node_${NODE_MAJOR}.x nodistro main" > /etc/apt/sources.list.d/nodesource.list \
    && apt-get update && apt-get install -y --no-install-recommends nodejs \
    && rm -rf /var/lib/apt/lists/*

# The sandbox's own certificate authority. The relay ends TLS with it so the backend sees each request (FR-17.3); only this image trusts it, and the image has
# no network but the relay, so the key being readable inside is no more than the model already has.
RUN mkdir -p /opt/sandbox/ca \
    && openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -subj "/CN=Auto-fetch sandbox" -keyout /opt/sandbox/ca/ca.key -out /opt/sandbox/ca/ca.pem \
    && cp /opt/sandbox/ca/ca.pem /usr/local/share/ca-certificates/autofetch-sandbox.crt && update-ca-certificates \
    && chmod 644 /opt/sandbox/ca/ca.pem /opt/sandbox/ca/ca.key

# Python tools in one venv that sees the system packages. yt-dlp is the current release, not the backend's pinned one: the model may upgrade it (nightly included).
RUN python3 -m venv --system-site-packages /opt/venv \
    && /opt/venv/bin/pip install --no-cache-dir "yt-dlp[default]" playwright requests httpx beautifulsoup4 lxml \
    && /opt/venv/bin/playwright install --with-deps chromium \
    && chmod -R a+rX /opt/pw /opt/venv \
    && rm -rf /var/lib/apt/lists/*

COPY sandboxd.py relay.py entrypoint.sh /opt/sandbox/
RUN chmod 755 /opt/sandbox/entrypoint.sh && mkdir -p /work /run/sandbox && chown 1000:1000 /work /run/sandbox

ENV PATH=/opt/venv/bin:$PATH
USER 1000:1000
WORKDIR /work
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD python3 -I -c "import socket,sys; s=socket.socket(socket.AF_UNIX); s.settimeout(4); s.connect('/run/sandbox/exec.sock'); s.sendall(b'GET /health HTTP/1.1\r\n\r\n'); sys.exit(0 if b' 200 ' in s.recv(64) else 1)"
ENTRYPOINT ["/opt/sandbox/entrypoint.sh"]
