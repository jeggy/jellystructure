"""DEB-9176 — FR-27–FR-30: the sessions sensor, its write rate, the retired `now_playing`, the stock-card overview."""

from __future__ import annotations

import json
import pathlib
from typing import Any

import yaml
from homeassistant.const import EVENT_STATE_CHANGED
from homeassistant.core import Event, HomeAssistant
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.template import Template
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.jellystructure.const import CONF_TOKEN, CONF_URL, DOMAIN

from .conftest import TOKEN, FakeJellystructure, make_session, make_summary, wait_for

SESSIONS = "sensor.jellystructure_sessions"
ACTIVE = "sensor.jellystructure_active_sessions"
NINE = {"user", "device", "device_kind", "kind", "title", "state", "progress_pct", "transcoding", "started_at"}
DASHBOARD = pathlib.Path(__file__).resolve().parent.parent / "dashboard" / "jellystructure.yaml"


def attrs(hass: HomeAssistant) -> dict[str, Any]:
    s = hass.states.get(SESSIONS)
    assert s is not None
    return dict(s.attributes)


def play(sid: str, minute: int, **over: Any) -> dict[str, Any]:
    return make_session(sid, started_at=f"2026-12-14T19:{minute:02d}:00Z", **over)


def three() -> list[dict[str, Any]]:
    return [
        play("a", 5, user="Parent", device="Stue TV", title="Example Show · S1E2", progress_pct=40, transcoding=True),
        play("b", 20, user="Child", device="Phone", kind="movie", title="Example Film", state="paused", progress_pct=10),
        play("c", 10, user="Parent", device="Stue TV", kind="tv_channel", title="Example Channel", progress_pct=None),
    ]


async def test_three_plays_newest_first_with_exactly_the_nine_keys(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    # The snapshot's order is NOT newest first here: the sensor sorts by `started_at` itself.
    fake.sessions = three()
    await fake.drop(1012)
    await wait_for(lambda: hass.states.get(SESSIONS).state == "3")
    a = attrs(hass)
    assert [r["title"] for r in a["sessions"]] == ["Example Film", "Example Channel", "Example Show · S1E2"]
    assert all(set(r) == NINE for r in a["sessions"])
    assert a["more"] == 0
    assert a["state_class"] == "measurement"
    paused, live, transcoding = a["sessions"]
    assert paused["state"] == "paused" and live["progress_pct"] is None and transcoding["transcoding"] is True


async def test_a_play_that_started_later_goes_first_after_a_reconnect(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    await fake.push({"type": "session_started", "rev": 2, "session": play("n", 59, title="Example Film")})
    await wait_for(lambda: hass.states.get(SESSIONS).state == "3")
    assert attrs(hass)["sessions"][0]["title"] == "Example Film"


async def test_twenty_five_plays_give_twenty_rows_within_ten_kilobytes(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    long = "x" * 200
    fake.sessions = [play(f"p{n}", n, user="U" * 80, device="D" * 80, title=long) for n in range(25)]
    await fake.drop(1012)
    await wait_for(lambda: hass.states.get(SESSIONS).state == "25")
    a = attrs(hass)
    assert len(a["sessions"]) == 20 and a["more"] == 5
    assert a["sessions"][0]["started_at"] == "2026-12-14T19:24:00Z"
    assert all(len(r["user"]) == 64 and len(r["device"]) == 64 and r["title"] == long for r in a["sessions"])
    assert len(json.dumps({"sessions": a["sessions"], "more": a["more"]})) <= 10_240


async def test_it_writes_only_when_the_shown_list_changes(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    writes: list[Event] = []
    hass.bus.async_listen(EVENT_STATE_CHANGED, lambda e: writes.append(e) if e.data["entity_id"] == SESSIONS else None)

    async def settle(marker_pct: int) -> None:
        # A frame behind the one under test, so "nothing happened" is read after the socket has delivered it.
        await fake.push({"type": "session_changed", "rev": 99, "id": "a", "changes": {"progress_pct": marker_pct}})
        await wait_for(lambda: attrs(hass)["sessions"][-1]["progress_pct"] == marker_pct)

    await fake.push({"type": "session_changed", "rev": 2, "id": "a", "changes": {"progress_pct": 45}})
    await wait_for(lambda: len(writes) == 1)
    assert attrs(hass)["sessions"][-1]["progress_pct"] == 45

    writes.clear()
    await fake.push(
        {
            "type": "batch",
            "rev": 5,
            "events": [
                {"type": "session_changed", "rev": 3, "id": "a", "changes": {"progress_pct": 50}},
                {"type": "session_changed", "rev": 4, "id": "b", "changes": {"progress_pct": 15}},
                {"type": "session_changed", "rev": 5, "id": "a", "changes": {"state": "paused"}},
            ],
        }
    )
    await wait_for(lambda: len(writes) == 1)

    writes.clear()
    await fake.push({"type": "summary", "rev": 6, "summary": make_summary(rev=6, clients=9)})
    await wait_for(lambda: hass.states.get("sensor.jellystructure_clients").state == "9")
    await hass.async_block_till_done()
    assert writes == []  # a `summary`-only frame writes nothing here

    await settle(60)
    assert len(writes) == 1


async def test_the_list_is_not_recorded(hass: HomeAssistant, entry) -> None:
    entity = hass.data["sensor"].get_entity(SESSIONS)
    assert {"sessions", "more"} <= entity._unrecorded_attributes


async def test_it_goes_unavailable_and_comes_back_with_the_socket(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    fake.refuse_connects = True
    await fake.drop(1012)
    await wait_for(lambda: hass.states.get(SESSIONS).state == "unavailable")
    fake.refuse_connects = False
    await wait_for(lambda: hass.states.get(SESSIONS).state == "2")


async def test_setup_removes_the_now_playing_entry_1_0_0_left(hass: HomeAssistant, fake: FakeJellystructure) -> None:
    config_entry = MockConfigEntry(domain=DOMAIN, unique_id=fake.url, data={CONF_URL: fake.url, CONF_TOKEN: TOKEN})
    config_entry.add_to_hass(hass)
    registry = er.async_get(hass)
    old = registry.async_get_or_create(
        "sensor", DOMAIN, f"{config_entry.entry_id}_now_playing", suggested_object_id="jellystructure_now_playing", config_entry=config_entry
    )
    assert registry.async_get(old.entity_id) is not None

    assert await hass.config_entries.async_setup(config_entry.entry_id)
    await wait_for(lambda: (s := hass.states.get(ACTIVE)) is not None and s.state != "unavailable")

    assert registry.async_get("sensor.jellystructure_now_playing") is None
    assert registry.async_get_entity_id("sensor", DOMAIN, f"{config_entry.entry_id}_now_playing") is None
    assert hass.states.get("sensor.jellystructure_now_playing") is None
    active = registry.async_get(ACTIVE)
    assert active.unique_id == f"{config_entry.entry_id}_active_sessions"
    assert hass.states.get(ACTIVE).state == "3"
    assert (hass.states.get(ACTIVE).attributes["ravilo"], hass.states.get(ACTIVE).attributes["other"]) == (2, 1)
    await hass.config_entries.async_unload(config_entry.entry_id)
    await hass.async_block_till_done()


# -- FR-30 ---------------------------------------------------------------------------------------------------------------


def overview_template() -> str:
    card = yaml.safe_load(DASHBOARD.read_text())
    assert card["type"] == "vertical-stack"
    grid, markdown = card["cards"]
    assert grid["type"] == "grid" and grid["columns"] == 2
    assert [(c["type"], c["entity"], c["name"]) for c in grid["cards"]] == [
        ("tile", "sensor.jellystructure_active_sessions", "Active sessions"),
        ("tile", "sensor.jellystructure_transcodes", "Transcodes"),
        ("tile", "binary_sensor.jellystructure_library_scan", "Library scan"),
        ("tile", "binary_sensor.jellystructure_problem", "Server problem"),
    ]
    assert markdown["type"] == "markdown" and markdown["title"] == "Playing now"
    return markdown["content"]


def stand_in(hass: HomeAssistant, rows: list[dict[str, Any]], more: int = 0, other: int = 0) -> None:
    hass.states.async_set(SESSIONS, str(len(rows)), {"sessions": rows, "more": more})
    hass.states.async_set(ACTIVE, str(len(rows) + other), {"ravilo": len(rows), "other": other, "paused": 0})


def row(user: str, device: str, title: str, state: str = "playing", pct: int | None = 40, transcoding: bool = False) -> dict[str, Any]:
    return {
        "user": user, "device": device, "device_kind": "tv", "kind": "episode", "title": title, "state": state,
        "progress_pct": pct, "transcoding": transcoding, "started_at": "2026-12-14T19:00:00Z",
    }


async def render(hass: HomeAssistant) -> str:
    return Template(overview_template(), hass).async_render()


async def test_the_overview_with_nothing_playing(hass: HomeAssistant) -> None:
    stand_in(hass, [])
    assert (await render(hass)).strip() == "Nothing is playing."


async def test_the_overview_with_one_play(hass: HomeAssistant) -> None:
    stand_in(hass, [row("Parent", "Stue TV", "Example Show · S1E2")])
    assert (await render(hass)).strip() == "**Parent** · Stue TV\\\n▶ Example Show · S1E2 · 40 %"


async def test_the_overview_with_three_plays_and_one_other(hass: HomeAssistant) -> None:
    stand_in(
        hass,
        [
            row("Parent", "Stue TV", "Example Show · S1E2", transcoding=True),
            row("Child", "Phone", "Example Film", state="paused", pct=10),
            row("Parent", "Stue TV", "Example Channel", state="buffering", pct=None),
        ],
        more=2,
        other=1,
    )
    assert (await render(hass)).strip() == "\n".join(
        [
            "**Parent** · Stue TV\\",
            "▶ Example Show · S1E2 · 40 % · transcoding",
            "",
            "**Child** · Phone\\",
            "⏸ Example Film · 10 %",
            "",
            "**Parent** · Stue TV\\",
            "⏳ Example Channel · live",
            "",
            "…and 2 more",
            "",
            "\\+ 1 on other Jellyfin apps",
        ]
    )


async def test_the_overview_survives_an_unavailable_sensor(hass: HomeAssistant) -> None:
    hass.states.async_set(SESSIONS, "unavailable")
    assert (await render(hass)).strip() == "Nothing is playing."
