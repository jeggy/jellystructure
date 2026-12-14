"""Fixtures: a fake jellystructure on `aiohttp.test_utils` (FR-18)."""

from __future__ import annotations

import asyncio
from collections.abc import AsyncIterator, Callable
from typing import Any

import pytest
from aiohttp import WSMsgType, web
from aiohttp.test_utils import TestServer
from homeassistant.core import HomeAssistant
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.jellystructure import client as client_module
from custom_components.jellystructure.const import CONF_TOKEN, CONF_URL, DOMAIN

TOKEN = "jsm_" + "A" * 52


def make_summary(**over: Any) -> dict[str, Any]:
    summary: dict[str, Any] = {
        "rev": 1,
        "server": {"status": "ok", "version": "v1.80-1-gabcdef", "jellyfin_version": "10.11.0", "jellyfin_reachable": True},
        "playing": 3,
        "ravilo_playing": 2,
        "ravilo_paused": 1,
        "other_playing": 1,
        "transcoding": 1,
        "other_transcoding": 0,
        "clients": 7,
        "scan": {"running": False, "step": None, "next_run": "2026-12-15T03:00:00Z"},
    }
    summary.update(over)
    return summary


def make_session(sid: str, **over: Any) -> dict[str, Any]:
    session: dict[str, Any] = {
        "id": sid,
        "user": "Alice",
        "device": "Living room TV",
        "device_kind": "tv",
        "kind": "movie",
        "title": f"Title {sid}",
        "state": "playing",
        "progress_pct": 40,
        "transcoding": False,
        "started_at": "2026-12-14T19:00:00Z",
    }
    session.update(over)
    return session


class FakeJellystructure:
    """The three monitor routes. The socket sends a snapshot first, as the server does (FR-14)."""

    def __init__(self) -> None:
        self.token = TOKEN
        self.summary = make_summary()
        self.sessions = [make_session("b", user="Bob", device="Phone", progress_pct=10), make_session("a")]
        self.details = {"a": {"position_ms": 3_600_000, "duration_ms": 9_000_000}, "b": {"position_ms": 120_000, "duration_ms": 1_200_000}}
        self.sockets: list[web.WebSocketResponse] = []
        self.connects = 0
        self.http_gets = 0
        self.ws_requests: list[web.Request] = []
        self.refuse_connects = False
        self.server: TestServer | None = None
        self.url = ""

    def _authorised(self, request: web.Request) -> bool:
        return request.headers.get("Authorization") == f"Bearer {self.token}"

    def snapshot(self) -> dict[str, Any]:
        return {"type": "snapshot", "rev": self.summary["rev"], "summary": self.summary, "sessions": self.sessions}

    async def _summary(self, request: web.Request) -> web.Response:
        self.http_gets += 1
        if not self._authorised(request):
            return web.json_response({"error": "monitor_token_invalid"}, status=401)
        return web.json_response(self.summary)

    async def _sessions(self, request: web.Request) -> web.Response:
        self.http_gets += 1
        if not self._authorised(request):
            return web.json_response({"error": "monitor_token_invalid"}, status=401)
        detailed = [{**s, **self.details.get(s["id"], {})} for s in self.sessions]
        return web.json_response({"rev": self.summary["rev"], "sessions": detailed, "other_playing": self.summary["other_playing"]})

    async def _events(self, request: web.Request) -> web.StreamResponse:
        self.ws_requests.append(request)
        if self.refuse_connects:
            return web.json_response({"error": "unavailable"}, status=503)
        if not self._authorised(request):
            return web.json_response({"error": "monitor_token_invalid"}, status=401)
        ws = web.WebSocketResponse()
        await ws.prepare(request)
        self.connects += 1
        self.sockets.append(ws)
        await ws.send_json(self.snapshot())
        async for msg in ws:
            if msg.type is WSMsgType.ERROR:
                break
        if ws in self.sockets:
            self.sockets.remove(ws)
        return ws

    async def start(self) -> None:
        app = web.Application()
        app.router.add_get("/api/monitor/summary", self._summary)
        app.router.add_get("/api/monitor/sessions", self._sessions)
        app.router.add_get("/api/monitor/events", self._events)
        self.server = TestServer(app)
        await self.server.start_server()
        self.url = str(self.server.make_url("")).rstrip("/")

    async def stop(self) -> None:
        if self.server is not None:
            for ws in list(self.sockets):
                await ws.close()
            await self.server.close()

    async def push(self, frame: dict[str, Any]) -> None:
        for ws in list(self.sockets):
            await ws.send_json(frame)

    async def drop(self, code: int = 1012) -> None:
        for ws in list(self.sockets):
            await ws.close(code=code)
        self.sockets.clear()


async def wait_for(predicate: Callable[[], bool], timeout: float = 5.0) -> None:
    async with asyncio.timeout(timeout):
        while not predicate():
            await asyncio.sleep(0.01)


@pytest.fixture(autouse=True)
def _custom_integrations(enable_custom_integrations: None, socket_enabled: None) -> None:
    """Let the loader find `custom_components/jellystructure` next to the tests, and let them reach the fake on 127.0.0.1."""


@pytest.fixture(autouse=True)
def _fast_backoff(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(client_module, "backoff_delay", lambda attempt, rand=None: 0.02)


@pytest.fixture
async def fake() -> AsyncIterator[FakeJellystructure]:
    server = FakeJellystructure()
    await server.start()
    yield server
    await server.stop()


@pytest.fixture
async def entry(hass: HomeAssistant, fake: FakeJellystructure) -> AsyncIterator[MockConfigEntry]:
    config_entry = MockConfigEntry(
        domain=DOMAIN, unique_id=fake.url, title="jellystructure", data={CONF_URL: fake.url, CONF_TOKEN: TOKEN}
    )
    config_entry.add_to_hass(hass)
    assert await hass.config_entries.async_setup(config_entry.entry_id)
    await hass.async_block_till_done()
    await wait_for(lambda: hass.states.get("sensor.jellystructure_active_sessions") is not None
                   and hass.states.get("sensor.jellystructure_active_sessions").state != "unavailable")
    yield config_entry
    await hass.config_entries.async_unload(config_entry.entry_id)
    await hass.async_block_till_done()
