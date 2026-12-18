"""The jellystructure monitor client (DEB-8533, FR-19–FR-23).

One `aiohttp` WebSocket to `/api/monitor/events` carries the whole truth: every `snapshot` replaces the state, the other
frames amend it. The client never polls. The token rides the `Authorization` header only, never a query string (FR-3).
"""

from __future__ import annotations

import asyncio
import json
import logging
import random
import time
from collections.abc import Callable
from typing import Any
from urllib.parse import quote

import aiohttp
from yarl import URL

from .const import (
    ATTRIBUTE_MAX,
    BACKOFF_CAP,
    BACKOFF_STEPS,
    CLOSE_REVOKED,
    EVENT_SESSION_ENDED,
    EVENT_SESSION_STARTED,
    IMAGE_BYTES_MAX,
    RESET_AFTER,
    SESSIONS_MAX_ROWS,
)
from .image import ImageCache, ImageNotFound, ImageUnavailable

_LOGGER = logging.getLogger(__name__)

REQUEST_TIMEOUT = aiohttp.ClientTimeout(total=10)


class JellystructureError(Exception):
    """Base of what the client raises."""


class CannotConnect(JellystructureError):
    """The server did not answer, or answered something that is not the monitor API."""


class InvalidAuth(JellystructureError):
    """The monitor token is unknown or revoked (401, or a 4401 close)."""


def normalize_url(raw: str) -> str:
    """`http(s)://host[:port][/prefix]` without a trailing slash; raises ValueError when it is not one."""
    url = URL(raw.strip())
    if url.scheme not in ("http", "https") or not url.host:
        raise ValueError(raw)
    return str(url.with_query(None).with_fragment(None)).rstrip("/")


def events_url(base: str) -> str:
    """The WebSocket URL for `/api/monitor/events`: `ws` for `http`, `wss` for `https`."""
    url = URL(base)
    scheme = "wss" if url.scheme == "https" else "ws"
    return str(url.with_scheme(scheme).with_path(url.path.rstrip("/") + "/api/monitor/events"))


def backoff_delay(attempt: int, rand: Callable[[], float] = random.random) -> float:
    """Seconds to wait before reconnect number `attempt` (0-based): 1, 2, 5, 10, 30, 60, jittered up by at most a fifth, capped at 60."""
    base = BACKOFF_STEPS[min(attempt, len(BACKOFF_STEPS) - 1)]
    return min(base * (1 + 0.2 * rand()), BACKOFF_CAP)


def _headers(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


async def async_get_json(session: aiohttp.ClientSession, base: str, token: str, path: str) -> dict[str, Any]:
    """GET a monitor route. 401 -> InvalidAuth; anything else that is not a JSON 200 -> CannotConnect."""
    try:
        async with session.get(f"{base}{path}", headers=_headers(token), timeout=REQUEST_TIMEOUT) as resp:
            if resp.status == 401:
                raise InvalidAuth
            if resp.status != 200:
                raise CannotConnect(f"{path}: HTTP {resp.status}")
            data = await resp.json(content_type=None)
    except (aiohttp.ClientError, TimeoutError, ValueError) as err:
        raise CannotConnect(str(err)) from err
    if not isinstance(data, dict):
        raise CannotConnect(f"{path}: not an object")
    return data


async def async_validate(session: aiohttp.ClientSession, base: str, token: str) -> dict[str, Any]:
    """FR-19 — the config flow's check: `GET /api/monitor/summary` answers 200 to this token."""
    return await async_get_json(session, base, token, "/api/monitor/summary")


def cut(value: Any, limit: int = ATTRIBUTE_MAX) -> str:
    return str(value)[:limit]


def shown_plays(sessions: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """FR-27 — the plays `sessions` shows: newest first, at most `SESSIONS_MAX_ROWS`. One definition for the sensor and the image view."""
    return sorted(sessions, key=lambda s: str(s.get("started_at") or ""), reverse=True)[:SESSIONS_MAX_ROWS]


class JellystructureClient:
    """Holds the monitor socket and the state it carries. Entities read it and listen for changes."""

    def __init__(
        self,
        session: aiohttp.ClientSession,
        base_url: str,
        token: str,
        on_event: Callable[[str, dict[str, Any]], None],
        on_auth_failed: Callable[[], None],
    ) -> None:
        self._session = session
        self.base_url = base_url
        self._token = token
        self._on_event = on_event
        self._on_auth_failed = on_auth_failed
        self._listeners: list[Callable[[], None]] = []
        self._task: asyncio.Task[None] | None = None
        self._ws: aiohttp.ClientWebSocketResponse | None = None
        # FR-35 — the pictures of the plays, fetched on demand and held in memory only.
        self.images = ImageCache(self.async_get_image)

        self.summary: dict[str, Any] = {}
        # Ravilo plays, newest first.
        self.sessions: list[dict[str, Any]] = []
        self.rev = 0
        # The socket is open / a snapshot has been applied on this socket. Entities but `connected` follow `ready`.
        self.connected = False
        self.ready = False
        self._had_snapshot = False
        # FR-26
        self.reconnect_count = 0
        self.last_close_code: int | None = None
        self.last_error: str | None = None

    # -- state ---------------------------------------------------------------------------------------------------------

    def add_listener(self, listener: Callable[[], None]) -> Callable[[], None]:
        self._listeners.append(listener)
        return lambda: self._listeners.remove(listener)

    def _notify(self) -> None:
        for listener in list(self._listeners):
            listener()

    def _set_connection(self, connected: bool, ready: bool) -> None:
        if (self.connected, self.ready) != (connected, ready):
            self.connected, self.ready = connected, ready
            self._notify()

    @property
    def server_version(self) -> str | None:
        return (self.summary.get("server") or {}).get("version")

    # -- frames --------------------------------------------------------------------------------------------------------

    def _apply_snapshot(self, frame: dict[str, Any]) -> None:
        old = {s["id"]: s for s in self.sessions}
        self.summary = frame.get("summary") or {}
        self.sessions = [s for s in (frame.get("sessions") or []) if isinstance(s, dict) and "id" in s]
        self.rev = frame.get("rev", self.rev)
        # The snapshot is the whole truth. What started or ended while we were not looking is told to the bus, except on the
        # first snapshot of this process (nothing was known, so a play already running is not "started").
        if self._had_snapshot:
            new = {s["id"]: s for s in self.sessions}
            for sid, session in new.items():
                if sid not in old:
                    self._fire(EVENT_SESSION_STARTED, session)
            for sid, session in old.items():
                if sid not in new:
                    self._fire(EVENT_SESSION_ENDED, session)
        self._had_snapshot = True

    def _apply_event(self, event: dict[str, Any]) -> None:
        kind = event.get("type")
        self.rev = event.get("rev", self.rev)
        if kind == "session_started":
            session = event.get("session")
            if isinstance(session, dict) and "id" in session:
                self.sessions = [s for s in self.sessions if s["id"] != session["id"]]
                self.sessions.insert(0, session)
                self._fire(EVENT_SESSION_STARTED, session)
        elif kind == "session_changed":
            changes = event.get("changes")
            for session in self.sessions:
                if session["id"] == event.get("id") and isinstance(changes, dict):
                    session.update(changes)
        elif kind == "session_ended":
            for session in self.sessions:
                if session["id"] == event.get("id"):
                    self.sessions.remove(session)
                    self._fire(EVENT_SESSION_ENDED, session)
                    break
        elif kind == "summary":
            summary = event.get("summary")
            if isinstance(summary, dict):
                self.summary = summary
        else:
            _LOGGER.debug("Ignoring a monitor frame of type %r", kind)

    def _apply_frame(self, frame: Any) -> None:
        if not isinstance(frame, dict):
            return
        kind = frame.get("type")
        if kind == "snapshot":
            self._apply_snapshot(frame)
        elif kind == "batch":
            for event in frame.get("events") or []:
                if isinstance(event, dict):
                    self._apply_event(event)
            self.rev = frame.get("rev", self.rev)
        else:
            self._apply_event(frame)

    def _fire(self, event: str, session: dict[str, Any]) -> None:
        # FR-23 — Ravilo plays only; pause, resume and progress are never fired.
        self._on_event(
            event,
            {
                "user": cut(session.get("user", "")),
                "device": cut(session.get("device", "")),
                "kind": cut(session.get("kind", "")),
                "title": cut(session.get("title", "")),
            },
        )

    # -- the socket ----------------------------------------------------------------------------------------------------

    def start(self, create_task: Callable[[Any, str], asyncio.Task[None]]) -> None:
        self._task = create_task(self._run(), "jellystructure monitor socket")

    async def stop(self) -> None:
        task, self._task = self._task, None
        if task is not None:
            task.cancel()
            try:
                await task
            except asyncio.CancelledError:
                pass
        self._set_connection(False, False)

    async def _run(self) -> None:
        attempt = 0
        while True:
            opened_at: float | None = None
            try:
                async with self._session.ws_connect(
                    events_url(self.base_url), headers=_headers(self._token), heartbeat=30
                ) as ws:
                    self._ws = ws
                    opened_at = time.monotonic()
                    self.last_error = None
                    self._set_connection(True, False)
                    await self._receive(ws)
                    self.last_close_code = ws.close_code
            except aiohttp.WSServerHandshakeError as err:
                self.last_error = f"handshake HTTP {err.status}"
                if err.status == 401:
                    self._set_connection(False, False)
                    self._on_auth_failed()
                    return
            except (aiohttp.ClientError, TimeoutError, OSError) as err:
                self.last_error = type(err).__name__
            finally:
                self._ws = None
                self._set_connection(False, False)
            if self.last_close_code == CLOSE_REVOKED:
                self._on_auth_failed()
                return
            if opened_at is not None and time.monotonic() - opened_at >= RESET_AFTER:
                attempt = 0
            delay = backoff_delay(attempt)
            attempt += 1
            self.reconnect_count += 1
            _LOGGER.debug("jellystructure monitor socket down (%s); reconnecting in %.1f s", self.last_error or self.last_close_code, delay)
            await asyncio.sleep(delay)

    async def _receive(self, ws: aiohttp.ClientWebSocketResponse) -> None:
        async for msg in ws:
            if msg.type is not aiohttp.WSMsgType.TEXT:
                continue
            try:
                frame = json.loads(msg.data)
            except ValueError:
                continue
            self._apply_frame(frame)
            if isinstance(frame, dict) and frame.get("type") == "snapshot":
                self._set_connection(True, True)
            self._notify()

    # -- a play's picture ----------------------------------------------------------------------------------------------

    async def async_get_image(self, image_type: str, image_id: str) -> tuple[bytes, str]:
        """FR-33 — `GET /api/monitor/image/{type}/{id}` with the token in the header and nowhere else.

        404 -> ImageNotFound (so is a body over the cap, or a content type that is not an image); a 429, a 5xx or no answer ->
        ImageUnavailable, which the view turns into a 503.
        """
        url = f"{self.base_url}/api/monitor/image/{quote(image_type, safe='')}/{quote(image_id, safe='')}"
        try:
            async with self._session.get(url, headers=_headers(self._token), timeout=REQUEST_TIMEOUT) as resp:
                if resp.status == 404:
                    raise ImageNotFound
                if resp.status == 401:
                    self._on_auth_failed()
                    raise ImageUnavailable
                if resp.status != 200:
                    raise ImageUnavailable
                content_type = resp.headers.get("Content-Type", "")
                if not content_type.startswith("image/") or (resp.content_length or 0) > IMAGE_BYTES_MAX:
                    raise ImageNotFound
                body = bytearray()
                async for chunk in resp.content.iter_chunked(65536):
                    body += chunk
                    if len(body) > IMAGE_BYTES_MAX:
                        raise ImageNotFound
        except (aiohttp.ClientError, TimeoutError) as err:
            raise ImageUnavailable(str(err)) from err
        return bytes(body), content_type

    # -- detail on demand ----------------------------------------------------------------------------------------------

    async def async_get_sessions(self) -> dict[str, Any]:
        """FR-22 — `GET /api/monitor/sessions`: Ravilo plays with exact positions, plus `other_playing`. Nothing is stored."""
        try:
            return await async_get_json(self._session, self.base_url, self._token, "/api/monitor/sessions")
        except InvalidAuth:
            self._on_auth_failed()
            raise
