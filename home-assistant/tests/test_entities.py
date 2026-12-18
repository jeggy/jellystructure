"""FR-20–FR-23, FR-26 — the seven entities (FR-21, FR-27), the socket, the action, the bus events, diagnostics."""

from __future__ import annotations

import asyncio
import json

import pytest
from homeassistant.core import Event, HomeAssistant
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import entity_registry as er
from pytest_homeassistant_custom_component.common import MockConfigEntry
from pytest_homeassistant_custom_component.components.diagnostics import get_diagnostics_for_config_entry

from custom_components.jellystructure import client as client_module
from custom_components.jellystructure.const import CONF_TOKEN, DOMAIN

from .conftest import TOKEN, FakeJellystructure, make_session, make_summary, wait_for

SEVEN = [
    "sensor.jellystructure_active_sessions",
    "sensor.jellystructure_transcodes",
    "sensor.jellystructure_clients",
    "sensor.jellystructure_sessions",
    "binary_sensor.jellystructure_library_scan",
    "binary_sensor.jellystructure_problem",
    "binary_sensor.jellystructure_connected",
]


def state(hass: HomeAssistant, entity_id: str):
    s = hass.states.get(entity_id)
    assert s is not None, entity_id
    return s


async def test_a_snapshot_builds_all_seven_entities(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    ours = sorted(s.entity_id for s in hass.states.async_all() if s.entity_id.split(".")[1].startswith("jellystructure_"))
    assert ours == sorted(SEVEN)

    active = state(hass, SEVEN[0])
    assert active.state == "3"
    assert active.attributes["state_class"] == "measurement"
    assert (active.attributes["ravilo"], active.attributes["other"], active.attributes["paused"]) == (2, 1, 1)
    assert state(hass, SEVEN[1]).state == "1" and state(hass, SEVEN[1]).attributes["state_class"] == "measurement"
    assert state(hass, SEVEN[2]).state == "7" and state(hass, SEVEN[2]).attributes["state_class"] == "measurement"

    sessions = state(hass, SEVEN[3])
    assert sessions.state == "2"
    assert sessions.attributes["state_class"] == "measurement"
    assert [r["user"] for r in sessions.attributes["sessions"]] == ["Bob", "Alice"]
    assert sessions.attributes["more"] == 0

    assert state(hass, SEVEN[4]).state == "off" and state(hass, SEVEN[4]).attributes["device_class"] == "running"
    assert state(hass, SEVEN[4]).attributes["step"] is None
    assert state(hass, SEVEN[5]).state == "off" and state(hass, SEVEN[5]).attributes["device_class"] == "problem"
    assert state(hass, SEVEN[6]).state == "on" and state(hass, SEVEN[6]).attributes["device_class"] == "connectivity"


async def test_one_device_whose_model_is_the_server_version(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    devices = dr.async_entries_for_config_entry(dr.async_get(hass), entry.entry_id)
    assert len(devices) == 1
    assert devices[0].name == "jellystructure"
    assert devices[0].model == "v1.80-1-gabcdef"

    await fake.push({"type": "summary", "rev": 2, "summary": make_summary(rev=2, server={**make_summary()["server"], "version": "v1.81-0-g123456"})})
    await wait_for(lambda: dr.async_entries_for_config_entry(dr.async_get(hass), entry.entry_id)[0].model == "v1.81-0-g123456")


async def test_keeping_the_model_never_calls_the_deprecated_device_lookup(
    hass: HomeAssistant, fake: FakeJellystructure, entry, caplog: pytest.LogCaptureFixture, monkeypatch: pytest.MonkeyPatch
) -> None:
    # FR-31 — `DeviceRegistry.async_get_device` stops working in HA 2027.8.
    def refuse(*args, **kwargs):
        raise AssertionError("async_get_device is deprecated")

    monkeypatch.setattr(dr.DeviceRegistry, "async_get_device", refuse)
    await fake.push({"type": "summary", "rev": 3, "summary": make_summary(rev=3, server={**make_summary()["server"], "version": "v1.82-0-g654321"})})
    await wait_for(lambda: dr.async_entries_for_config_entry(dr.async_get(hass), entry.entry_id)[0].model == "v1.82-0-g654321")
    assert "async_get_device" not in caplog.text and "homeassistant.helpers.frame" not in caplog.text


async def test_the_connected_sensor_is_diagnostic_and_the_rest_are_not(hass: HomeAssistant, entry) -> None:
    registry = er.async_get(hass)
    assert registry.async_get("binary_sensor.jellystructure_connected").entity_category is er.EntityCategory.DIAGNOSTIC
    for entity_id in SEVEN[:6]:
        assert registry.async_get(entity_id).entity_category is None


async def test_it_never_polls(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    assert fake.http_gets == 0
    assert fake.connects == 1
    for ws_request in fake.ws_requests:
        assert ws_request.headers["Authorization"] == f"Bearer {TOKEN}"
        assert ws_request.query_string == ""  # FR-3: the token rides the header, never the URL


async def test_a_disconnect_makes_them_unavailable_and_the_next_snapshot_restores_them(
    hass: HomeAssistant, fake: FakeJellystructure, entry
) -> None:
    fake.refuse_connects = True
    await fake.drop(1012)
    await wait_for(lambda: state(hass, SEVEN[6]).state == "off")
    for entity_id in SEVEN[:6]:
        assert state(hass, entity_id).state == "unavailable", entity_id
    assert state(hass, SEVEN[6]).state == "off"  # `connected` is the one that says so

    fake.summary = make_summary(rev=9, playing=0, ravilo_playing=0, ravilo_paused=0, other_playing=0, transcoding=0, clients=2)
    fake.sessions = []
    fake.refuse_connects = False
    await wait_for(lambda: state(hass, SEVEN[0]).state != "unavailable")
    assert state(hass, SEVEN[0]).state == "0"
    assert state(hass, SEVEN[3]).state == "0"
    assert state(hass, SEVEN[3]).attributes["sessions"] == []
    assert state(hass, SEVEN[2]).state == "2"
    assert state(hass, SEVEN[6]).state == "on"


async def test_a_4401_close_starts_reauth_and_a_new_token_resumes(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    fake.token = "jsm_rotated"
    await fake.drop(4401)
    await wait_for(lambda: any(f["context"]["source"] == "reauth" for f in hass.config_entries.flow.async_progress_by_handler(DOMAIN)))
    assert state(hass, SEVEN[0]).state == "unavailable"
    assert fake.connects == 1  # no reconnect under the old token

    [flow] = hass.config_entries.flow.async_progress_by_handler(DOMAIN)
    wrong = await hass.config_entries.flow.async_configure(flow["flow_id"], {CONF_TOKEN: "jsm_nope"})
    assert wrong["errors"] == {"base": "invalid_auth"}
    done = await hass.config_entries.flow.async_configure(flow["flow_id"], {CONF_TOKEN: "jsm_rotated"})
    assert done["reason"] == "reauth_successful"
    assert entry.data[CONF_TOKEN] == "jsm_rotated"
    await wait_for(lambda: state(hass, SEVEN[0]).state == "3")


async def test_a_401_on_reconnect_starts_reauth(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    fake.token = "jsm_rotated"
    await fake.drop(1012)  # a restart, not a revoke: the retry meets the 401
    await wait_for(lambda: any(f["context"]["source"] == "reauth" for f in hass.config_entries.flow.async_progress_by_handler(DOMAIN)))


async def test_the_frames_amend_the_state(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    started: list[Event] = []
    ended: list[Event] = []
    hass.bus.async_listen("jellystructure_session_started", started.append)
    hass.bus.async_listen("jellystructure_session_ended", ended.append)

    new = make_session("c", user="Carol", device="Laptop", kind="episode", title="Series · S2E5 · Name", progress_pct=0)
    await fake.push({"type": "session_started", "rev": 2, "session": new})
    await wait_for(lambda: state(hass, SEVEN[3]).state == "3")
    assert state(hass, SEVEN[3]).attributes["sessions"][0]["user"] == "Carol"

    await fake.push({"type": "session_changed", "rev": 3, "id": "c", "changes": {"progress_pct": 5}})
    await wait_for(lambda: state(hass, SEVEN[3]).attributes["sessions"][0]["progress_pct"] == 5)

    # pause, resume and progress fire nothing (FR-23)
    await fake.push({"type": "session_changed", "rev": 4, "id": "c", "changes": {"state": "paused"}})
    # a batch is several events, applied in order
    await fake.push(
        {
            "type": "batch",
            "rev": 6,
            "events": [
                {"type": "summary", "rev": 5, "summary": make_summary(rev=5, playing=4, scan={"running": True, "step": "scan", "next_run": None})},
                {"type": "session_ended", "rev": 6, "id": "c"},
            ],
        }
    )
    await wait_for(lambda: state(hass, SEVEN[4]).state == "on")
    assert state(hass, SEVEN[4]).attributes["step"] == "scan"
    assert state(hass, SEVEN[0]).state == "4"
    await wait_for(lambda: state(hass, SEVEN[3]).state == "2")
    assert state(hass, SEVEN[3]).attributes["sessions"][0]["title"] == "Title b"

    await hass.async_block_till_done()
    assert [e.data for e in started] == [{"user": "Carol", "device": "Laptop", "kind": "episode", "title": "Series · S2E5 · Name"}]
    assert [e.data for e in ended] == [{"user": "Carol", "device": "Laptop", "kind": "episode", "title": "Series · S2E5 · Name"}]


async def test_a_snapshot_after_a_gap_tells_the_bus_what_started_and_ended(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    started: list[Event] = []
    ended: list[Event] = []
    hass.bus.async_listen("jellystructure_session_started", started.append)
    hass.bus.async_listen("jellystructure_session_ended", ended.append)
    fake.sessions = [make_session("a"), make_session("z", user="Zed", title="Zed's film")]  # b ended, z began while we were away
    await fake.drop(1012)
    await wait_for(lambda: len(started) == 1 and len(ended) == 1)
    assert started[0].data["title"] == "Zed's film"
    assert ended[0].data["title"] == "Title b"


async def test_problem_follows_the_server_status(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    degraded = make_summary(rev=2)
    degraded["server"] = {**degraded["server"], "status": "degraded"}
    await fake.push({"type": "summary", "rev": 2, "summary": degraded})
    await wait_for(lambda: state(hass, SEVEN[5]).state == "on")


async def test_get_sessions_returns_the_positions(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    result = await hass.services.async_call(DOMAIN, "get_sessions", {}, blocking=True, return_response=True)
    assert result["other_playing"] == 1
    by_id = {s["id"]: s for s in result["sessions"]}
    assert by_id["a"]["position_ms"] == 3_600_000 and by_id["a"]["duration_ms"] == 9_000_000
    assert by_id["b"]["position_ms"] == 120_000
    assert fake.http_gets == 1


async def test_get_sessions_without_a_server_says_so(hass: HomeAssistant) -> None:
    from homeassistant.exceptions import ServiceValidationError
    from homeassistant.setup import async_setup_component

    assert await async_setup_component(hass, DOMAIN, {})
    with pytest.raises(ServiceValidationError):
        await hass.services.async_call(DOMAIN, "get_sessions", {}, blocking=True, return_response=True)


async def test_nothing_serialises_above_one_kilobyte(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    huge = "x" * 5000
    await fake.push({"type": "session_started", "rev": 2, "session": make_session("h", user=huge, device=huge, title=huge)})
    await wait_for(lambda: state(hass, SEVEN[3]).state == "3")
    for entity_id in SEVEN:
        s = state(hass, entity_id)
        assert len(s.state) <= 255, entity_id
        for key, value in s.attributes.items():
            if entity_id == SEVEN[3] and key in ("sessions", "more"):
                continue  # FR-21 amended: FR-27's `sessions` is the one list, capped at 20 rows (test_sessions.py)
            assert len(json.dumps(value)) <= 1024, (entity_id, key)
        if entity_id != SEVEN[3]:
            assert len(json.dumps(dict(s.attributes))) <= 1024, entity_id


async def test_diagnostics_redact_users_and_titles(hass: HomeAssistant, hass_client, fake: FakeJellystructure, entry) -> None:
    await fake.drop(1012)
    await wait_for(lambda: fake.connects == 2)
    await wait_for(lambda: state(hass, SEVEN[0]).state == "3")
    diag = await get_diagnostics_for_config_entry(hass, hass_client, entry)
    assert diag["reconnect_count"] >= 1
    assert diag["last_close_code"] == 1012
    assert diag["entry"][CONF_TOKEN] == "**REDACTED**"
    text = json.dumps(diag)
    for secret in ("Alice", "Bob", "Title a", "Title b", "Living room TV", TOKEN, fake.url):
        assert secret not in text, secret
    assert diag["snapshot"]["summary"]["playing"] == 3
    assert [s["id"] for s in diag["snapshot"]["sessions"]] == ["b", "a"]


async def test_the_attempt_counter_resets_after_a_minute_up(hass: HomeAssistant, fake: FakeJellystructure, monkeypatch) -> None:
    attempts: list[int] = []
    monkeypatch.setattr(client_module, "backoff_delay", lambda attempt, rand=None: attempts.append(attempt) or 0.02)
    monkeypatch.setattr(client_module, "RESET_AFTER", 0.15)
    config_entry = MockConfigEntry(domain=DOMAIN, unique_id=fake.url, data={"url": fake.url, CONF_TOKEN: TOKEN})
    config_entry.add_to_hass(hass)
    assert await hass.config_entries.async_setup(config_entry.entry_id)
    await wait_for(lambda: fake.connects == 1)

    fake.refuse_connects = True  # three quick failures climb the ladder
    await fake.drop(1012)
    await wait_for(lambda: len(attempts) >= 3)
    assert attempts[:3] == [0, 1, 2]

    fake.refuse_connects = False
    await wait_for(lambda: fake.connects == 2)
    attempts.clear()
    await asyncio.sleep(0.3)  # up for longer than RESET_AFTER
    await fake.drop(1012)
    await wait_for(lambda: attempts)
    assert attempts[0] == 0
    await hass.config_entries.async_unload(config_entry.entry_id)
    await hass.async_block_till_done()
