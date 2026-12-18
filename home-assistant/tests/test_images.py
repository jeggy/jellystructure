"""DEB-9226 — FR-35–FR-36: the authenticated picture view, the signed path in each row, the cache, and the re-signing."""

from __future__ import annotations

import asyncio
import hashlib
import json
import time
from datetime import timedelta
from typing import Any
from urllib.parse import urlsplit

import pytest
from homeassistant.components.http.auth import async_sign_path
from homeassistant.const import EVENT_STATE_CHANGED
from homeassistant.core import Event, HomeAssistant
from homeassistant.util import dt as dt_util
from pytest_homeassistant_custom_component.common import async_fire_time_changed

from custom_components.jellystructure.const import IMAGE_BYTES_MAX, IMAGE_CACHE_MAX, IMAGE_KEEP_AFTER_LEAVING, SESSIONS_NAME_MAX
from custom_components.jellystructure.image import ImageCache, ImageNotFound, image_key

from .conftest import TOKEN, FakeJellystructure, make_png, make_session, wait_for

SESSIONS = "sensor.jellystructure_sessions"
PREFIX = "/api/jellystructure/image/"
POSTER = {"type": "poster", "id": "film-1", "v": None}
ALBUM = {"type": "album", "id": "album-7", "v": "1766000000"}
TEN_KEYS = {"user", "device", "device_kind", "kind", "title", "state", "progress_pct", "transcoding", "started_at", "image"}


def play(sid: str, minute: int, image: dict[str, Any] | None = None, **over: Any) -> dict[str, Any]:
    return make_session(sid, started_at=f"2026-12-14T19:{minute:02d}:00Z", image=image, **over)


def rows(hass: HomeAssistant) -> list[dict[str, Any]]:
    state = hass.states.get(SESSIONS)
    assert state is not None
    return list(state.attributes["sessions"])


async def start(hass: HomeAssistant, fake: FakeJellystructure, entry, plays: list[dict[str, Any]]) -> None:
    fake.sessions = plays
    await fake.drop(1012)
    await wait_for(lambda: hass.states.get(SESSIONS).state == str(len(plays)))


def three() -> list[dict[str, Any]]:
    return [
        play("a", 5, POSTER, kind="episode", title="Example Show · S1E2"),
        play("b", 20, ALBUM, kind="music", title="Example Artist · Example Song"),
        play("c", 10, None, kind="live_tv", title="Example Channel", progress_pct=None),
    ]


@pytest.fixture
def pictures(fake: FakeJellystructure) -> FakeJellystructure:
    fake.images[("poster", "film-1")] = (make_png(2, 3, 90), "image/png")
    fake.images[("album", "album-7")] = (make_png(4, 4, 200), "image/png")
    return fake


def path_of(signed: str) -> str:
    return urlsplit(signed).path


# -- FR-36: each row's path ------------------------------------------------------------------------------------------------


async def test_three_plays_give_ten_keys_and_a_signed_path_or_none(hass: HomeAssistant, pictures, entry) -> None:
    await start(hass, pictures, entry, three())
    got = rows(hass)
    assert all(set(r) == TEN_KEYS for r in got)
    by_title = {r["title"]: r["image"] for r in got}
    assert by_title["Example Channel"] is None
    for title, image in (("Example Show · S1E2", POSTER), ("Example Artist · Example Song", ALBUM)):
        signed = by_title[title]
        assert signed.startswith(f"{PREFIX}{entry.entry_id}/{image_key(entry.entry_id, image)}?authSig=")
    # The path carries a hash, never the item's id or a file name.
    assert "film-1" not in json.dumps(by_title) and "album-7" not in json.dumps(by_title)
    # And nothing was fetched: a picture is asked for only when a browser asks.
    assert pictures.image_requests == []


def test_the_key_is_the_first_sixteen_hex_of_the_sha256_of_entry_type_id_and_v() -> None:
    expected = hashlib.sha256(b"e1:poster:film-1:None").hexdigest()[:16]
    assert image_key("e1", POSTER) == expected and len(expected) == 16
    assert image_key("e1", ALBUM) != image_key("e1", {**ALBUM, "v": "1766000001"}), "a changed picture is a new key"
    assert image_key("e1", POSTER) != image_key("e2", POSTER)


async def test_a_server_without_the_field_gives_none(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    old = make_session("x")
    del old["image"]  # a server older than 1.2.0
    await start(hass, fake, entry, [old])
    assert rows(hass)[0]["image"] is None


async def test_started_and_changed_frames_carry_the_image(hass: HomeAssistant, pictures, entry) -> None:
    await start(hass, pictures, entry, [play("a", 5, None, kind="episode", title="Example Show · S1E1")])
    assert rows(hass)[0]["image"] is None
    await pictures.push({"type": "session_changed", "rev": 3, "id": "a", "changes": {"title": "Example Show · S1E2", "image": POSTER}})
    await wait_for(lambda: rows(hass)[0]["image"] is not None)
    assert key_in(rows(hass)[0]["image"]) == image_key(entry.entry_id, POSTER)
    await pictures.push({"type": "session_changed", "rev": 4, "id": "a", "changes": {"image": None}})
    await wait_for(lambda: rows(hass)[0]["image"] is None)
    await pictures.push({"type": "session_started", "rev": 5, "session": play("n", 59, ALBUM, kind="music", title="Example Song")})
    await wait_for(lambda: rows(hass)[0]["title"] == "Example Song")
    assert key_in(rows(hass)[0]["image"]) == image_key(entry.entry_id, ALBUM)


def key_in(signed: str) -> str:
    return path_of(signed).rsplit("/", 1)[1]


# -- FR-35: the view -------------------------------------------------------------------------------------------------------


async def test_the_view_serves_the_fake_servers_bytes_and_one_fetch_serves_three_requests(
    hass: HomeAssistant, hass_client_no_auth, pictures, entry
) -> None:
    await start(hass, pictures, entry, three())
    signed = next(r["image"] for r in rows(hass) if r["title"].startswith("Example Show"))
    client = await hass_client_no_auth()
    for _ in range(3):
        resp = await client.get(signed)
        assert resp.status == 200
        assert await resp.read() == make_png(2, 3, 90)
        assert resp.headers["Content-Type"] == "image/png"
        assert resp.headers["Cache-Control"] == "private, max-age=3600"
        assert resp.headers["X-Content-Type-Options"] == "nosniff"
    assert len(pictures.image_requests) == 1
    # The token is in the header and nowhere else: not in the URL, and not in anything else that was sent.
    sent = pictures.image_requests[0]
    assert sent["url"] == "/api/monitor/image/poster/film-1"
    assert sent["headers"]["Authorization"] == f"Bearer {TOKEN}"
    assert TOKEN not in sent["url"] and all(TOKEN not in v for k, v in sent["headers"].items() if k != "Authorization")


async def test_concurrent_misses_for_one_key_share_one_fetch(hass: HomeAssistant, hass_client_no_auth, pictures, entry) -> None:
    await start(hass, pictures, entry, three())
    signed = next(r["image"] for r in rows(hass) if r["title"].startswith("Example Show"))
    pictures.image_gate = asyncio.Event()
    client = await hass_client_no_auth()
    pending = [asyncio.ensure_future(client.get(signed)) for _ in range(3)]
    await wait_for(lambda: len(pictures.image_requests) >= 1)
    await asyncio.sleep(0.1)
    pictures.image_gate.set()
    responses = await asyncio.gather(*pending)
    assert [r.status for r in responses] == [200, 200, 200]
    assert len(pictures.image_requests) == 1


async def test_without_a_signature_or_with_an_expired_one_the_view_answers_401(
    hass: HomeAssistant, hass_client_no_auth, pictures, entry
) -> None:
    await start(hass, pictures, entry, three())
    signed = next(r["image"] for r in rows(hass) if r["title"].startswith("Example Show"))
    client = await hass_client_no_auth()
    assert (await client.get(path_of(signed))).status == 401
    expired = async_sign_path(hass, path_of(signed), timedelta(seconds=-30), use_content_user=True)
    assert (await client.get(expired)).status == 401
    assert pictures.image_requests == []


async def test_a_key_that_is_not_in_sessions_is_404_even_when_signed(hass: HomeAssistant, hass_client_no_auth, pictures, entry) -> None:
    await start(hass, pictures, entry, three())
    client = await hass_client_no_auth()
    unknown = async_sign_path(hass, f"{PREFIX}{entry.entry_id}/{'0' * 16}", timedelta(hours=1), use_content_user=True)
    assert (await client.get(unknown)).status == 404
    other_entry = async_sign_path(hass, f"{PREFIX}not-an-entry/{image_key(entry.entry_id, POSTER)}", timedelta(hours=1), use_content_user=True)
    assert (await client.get(other_entry)).status == 404
    # A row that left `sessions` is no longer one.
    signed = next(r["image"] for r in rows(hass) if r["title"].startswith("Example Show"))
    await start(hass, pictures, entry, [play("c", 10, None)])
    assert (await client.get(signed)).status == 404
    assert pictures.image_requests == []


@pytest.mark.parametrize(
    ("status", "expected"),
    [(404, 404), (429, 503), (500, 503), (-1, 503)],
)
async def test_upstream_errors(hass: HomeAssistant, hass_client_no_auth, pictures, entry, status: int, expected: int) -> None:
    await start(hass, pictures, entry, three())
    signed = next(r["image"] for r in rows(hass) if r["title"].startswith("Example Show"))
    pictures.image_status = status
    client = await hass_client_no_auth()
    assert (await client.get(signed)).status == expected
    # A failure is not remembered: the next ask goes upstream again, and then succeeds.
    pictures.image_status = None
    assert (await client.get(signed)).status == 200


async def test_a_picture_over_512_kb_and_a_body_that_is_not_an_image_are_404(
    hass: HomeAssistant, hass_client_no_auth, pictures, entry
) -> None:
    await start(hass, pictures, entry, three())
    signed = {r["title"]: r["image"] for r in rows(hass)}
    pictures.images[("poster", "film-1")] = (make_png(2, 3) + b"\0" * IMAGE_BYTES_MAX, "image/png")
    pictures.images[("album", "album-7")] = (b"<html><script>alert(1)</script></html>", "text/html")
    client = await hass_client_no_auth()
    assert (await client.get(signed["Example Show · S1E2"])).status == 404
    assert (await client.get(signed["Example Artist · Example Song"])).status == 404


# -- FR-35: the cache ------------------------------------------------------------------------------------------------------


class Clock:
    now = 1000.0

    def __call__(self) -> float:
        return self.now


def cache_with(clock: Clock) -> tuple[ImageCache, list[str]]:
    fetched: list[str] = []

    async def fetch(kind: str, ident: str) -> tuple[bytes, str]:
        fetched.append(f"{kind}/{ident}")
        if ident == "big":
            return b"x" * (IMAGE_BYTES_MAX + 1), "image/png"
        return ident.encode(), "image/png"

    return ImageCache(fetch, clock), fetched


async def test_the_cache_keeps_40_and_drops_the_least_recently_used() -> None:
    cache, fetched = cache_with(Clock())
    for n in range(IMAGE_CACHE_MAX):
        await cache.async_get(f"k{n}", {"type": "poster", "id": f"i{n}"})
    await cache.async_get("k0", {"type": "poster", "id": "i0"})  # k0 is the freshest now
    await cache.async_get("new", {"type": "poster", "id": "new"})
    assert len(cache) == IMAGE_CACHE_MAX
    assert "k0" in cache and "k1" not in cache and "new" in cache
    assert fetched.count("poster/i0") == 1


async def test_the_cache_refuses_a_body_over_the_cap() -> None:
    cache, _ = cache_with(Clock())
    with pytest.raises(ImageNotFound):
        await cache.async_get("big", {"type": "poster", "id": "big"})
    assert len(cache) == 0


async def test_a_picture_is_dropped_ten_minutes_after_its_row_leaves() -> None:
    clock = Clock()
    cache, fetched = cache_with(clock)
    await cache.async_get("k", {"type": "poster", "id": "i"})
    cache.sync({"k"})
    clock.now += 3600
    cache.sync({"k"})
    assert "k" in cache, "a row that is still there keeps its picture however long"
    cache.sync(set())  # the row leaves
    clock.now += IMAGE_KEEP_AFTER_LEAVING - 1
    cache.sync(set())
    assert "k" in cache
    cache.sync({"k"})  # it comes back: the clock stops
    clock.now += IMAGE_KEEP_AFTER_LEAVING * 2
    cache.sync({"k"})
    assert "k" in cache
    cache.sync(set())
    clock.now += IMAGE_KEEP_AFTER_LEAVING
    cache.sync(set())
    assert "k" not in cache
    await cache.async_get("k", {"type": "poster", "id": "i"})
    assert fetched == ["poster/i", "poster/i"]


def signing_writes(writes: list[Event]) -> list[Event]:
    """The writes that only renewed signatures: the list stayed available and only its `image` values moved.

    `async_fire_time_changed` runs every timer due by the new time, the socket's heartbeat among them, so a clock jump in a test
    also drops and reopens the fake's socket; those `unavailable` writes are not what FR-36 is about.
    """
    out = []
    for e in writes:
        old, new = e.data["old_state"], e.data["new_state"]
        if old is None or new is None or "unavailable" in (old.state, new.state):
            continue
        before, after = old.attributes.get("sessions"), new.attributes.get("sessions")
        if before is None or after is None:
            continue
        if [{**r, "image": None} for r in before] == [{**r, "image": None} for r in after] and before != after:
            out.append(e)
    return out


async def wait_frozen(predicate: Any) -> None:
    """`wait_for` for a test whose clock is frozen: `asyncio.sleep` never ends there, so yield to the loop and let real time pass."""
    for _ in range(1000):
        if predicate():
            return
        await asyncio.sleep(0)
        time.sleep(0.005)
    raise AssertionError("the frame never arrived")


# -- FR-36: re-signing, acceptance 21 --------------------------------------------------------------------------------------


async def test_50_minutes_on_one_write_signs_every_row_afresh(hass: HomeAssistant, pictures, entry, request) -> None:
    await start(hass, pictures, entry, three())
    freezer = request.getfixturevalue("freezer")  # frozen only now: `start` waits on real timers
    before = {r["title"]: r["image"] for r in rows(hass)}
    writes: list[Event] = []
    hass.bus.async_listen(EVENT_STATE_CHANGED, lambda e: writes.append(e) if e.data["entity_id"] == SESSIONS else None)

    # Nothing happens early: 40 minutes in, the earliest signature still has 20 left.
    freezer.tick(timedelta(minutes=40))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert signing_writes(writes) == []

    freezer.tick(timedelta(minutes=10, seconds=1))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert len(signing_writes(writes)) == 1
    # Read from the write itself: the clock jump also dropped the fake's socket, so the entity's current state may be `unavailable`.
    after = {r["title"]: r["image"] for r in signing_writes(writes)[0].data["new_state"].attributes["sessions"]}
    assert after["Example Channel"] is None
    for title in ("Example Show · S1E2", "Example Artist · Example Song"):
        assert after[title] != before[title] and path_of(after[title]) == path_of(before[title])


async def test_with_nothing_playing_moving_the_clock_writes_nothing(hass: HomeAssistant, fake: FakeJellystructure, entry, request) -> None:
    await start(hass, fake, entry, [])
    freezer = request.getfixturevalue("freezer")
    writes: list[Event] = []
    hass.bus.async_listen(EVENT_STATE_CHANGED, lambda e: writes.append(e) if e.data["entity_id"] == SESSIONS else None)
    for _ in range(3):
        freezer.tick(timedelta(minutes=55))
        async_fire_time_changed(hass)
        await hass.async_block_till_done()
    assert signing_writes(writes) == []


async def test_a_rewrite_for_another_reason_keeps_the_signatures_it_issued(
    hass: HomeAssistant, pictures, entry, request
) -> None:
    await start(hass, pictures, entry, three())
    freezer = request.getfixturevalue("freezer")
    first = {r["title"]: r["image"] for r in rows(hass)}
    # A progress step rewrites the list, but the signatures already issued stay as they were (the signing time is kept).
    freezer.tick(timedelta(minutes=5))
    await pictures.push({"type": "session_changed", "rev": 9, "id": "a", "changes": {"progress_pct": 45}})
    await wait_frozen(lambda: next(r for r in rows(hass) if r["title"].startswith("Example Show"))["progress_pct"] == 45)
    assert {r["title"]: r["image"] for r in rows(hass)} == first


async def test_the_plain_keys_are_cut_as_before(hass: HomeAssistant, pictures, entry) -> None:
    await start(hass, pictures, entry, [play("a", 1, POSTER, user="U" * 90, device="D" * 90)])
    r = rows(hass)[0]
    assert len(r["user"]) == SESSIONS_NAME_MAX and len(r["device"]) == SESSIONS_NAME_MAX
