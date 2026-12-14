"""FR-21 — the four sensors."""

from __future__ import annotations

from collections.abc import Callable
from typing import Any

from homeassistant.components.sensor import SensorEntity, SensorStateClass
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from . import JellystructureConfigEntry
from .client import JellystructureClient, cut
from .const import ATTRIBUTE_MAX, STATE_MAX
from .entity import JellystructureEntity

IDLE = "idle"


async def async_setup_entry(hass: HomeAssistant, entry: JellystructureConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    client = entry.runtime_data
    async_add_entities(
        [
            CountSensor(entry, client, "active_sessions", "playing", with_split=True),
            CountSensor(entry, client, "transcodes", "transcoding"),
            CountSensor(entry, client, "clients", "clients"),
            NowPlayingSensor(entry, client),
        ]
    )


class CountSensor(JellystructureEntity, SensorEntity):
    """A number from the summary. `active_sessions` also splits it: `ravilo`, `other`, `paused`."""

    _attr_state_class = SensorStateClass.MEASUREMENT

    def __init__(self, entry, client: JellystructureClient, key: str, field: str, with_split: bool = False) -> None:
        super().__init__(entry, client, key)
        self._field = field
        self._with_split = with_split

    @property
    def native_value(self) -> int | None:
        return self._client.summary.get(self._field)

    @property
    def extra_state_attributes(self) -> dict[str, Any] | None:
        if not self._with_split:
            return None
        s = self._client.summary
        return {"ravilo": s.get("ravilo_playing"), "other": s.get("other_playing"), "paused": s.get("ravilo_paused")}


class NowPlayingSensor(JellystructureEntity, SensorEntity):
    """The newest Ravilo play's title, else `idle`. Its attributes move with every step of progress, so none is recorded."""

    _unrecorded_attributes = frozenset({"user", "device", "progress_pct"})

    def __init__(self, entry, client: JellystructureClient) -> None:
        super().__init__(entry, client, "now_playing")

    @property
    def _newest(self) -> dict[str, Any] | None:
        return self._client.sessions[0] if self._client.sessions else None

    @property
    def native_value(self) -> str:
        play = self._newest
        return cut(play.get("title") or IDLE, STATE_MAX) if play else IDLE

    @property
    def extra_state_attributes(self) -> dict[str, Any] | None:
        play = self._newest
        if play is None:
            return None
        return {
            "user": cut(play.get("user", ""), ATTRIBUTE_MAX),
            "device": cut(play.get("device", ""), ATTRIBUTE_MAX),
            "progress_pct": play.get("progress_pct"),
        }
