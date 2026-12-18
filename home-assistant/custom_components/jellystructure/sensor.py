"""FR-21, FR-27 — the four sensors."""

from __future__ import annotations

from typing import Any

from homeassistant.components.sensor import SensorEntity, SensorStateClass
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from . import JellystructureConfigEntry
from .client import JellystructureClient, cut
from .const import SESSIONS_MAX_ROWS, SESSIONS_NAME_MAX
from .entity import JellystructureEntity


async def async_setup_entry(hass: HomeAssistant, entry: JellystructureConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    client = entry.runtime_data
    async_add_entities(
        [
            CountSensor(entry, client, "active_sessions", "playing", with_split=True),
            CountSensor(entry, client, "transcodes", "transcoding"),
            CountSensor(entry, client, "clients", "clients"),
            SessionsSensor(entry, client),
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


class SessionsSensor(JellystructureEntity, SensorEntity):
    """FR-27 — every Ravilo play, newest first. State: how many. FR-28: it writes only when what it would show changed."""

    _attr_state_class = SensorStateClass.MEASUREMENT
    # The list moves with every 5 % step of every play; none of it is worth a recorder row of its own.
    _unrecorded_attributes = frozenset({"sessions", "more"})

    def __init__(self, entry, client: JellystructureClient) -> None:
        super().__init__(entry, client, "sessions")
        self._written: tuple[bool, int, list[dict[str, Any]], int] | None = None

    def _shown(self) -> tuple[bool, int, list[dict[str, Any]], int]:
        plays = sorted(self._client.sessions, key=lambda s: str(s.get("started_at") or ""), reverse=True)
        rows = [
            {
                "user": cut(play.get("user", ""), SESSIONS_NAME_MAX),
                "device": cut(play.get("device", ""), SESSIONS_NAME_MAX),
                "device_kind": play.get("device_kind"),
                "kind": play.get("kind"),
                "title": play.get("title"),
                "state": play.get("state"),
                "progress_pct": play.get("progress_pct"),
                "transcoding": play.get("transcoding"),
                "started_at": play.get("started_at"),
            }
            for play in plays[:SESSIONS_MAX_ROWS]
        ]
        return self.available, len(plays), rows, len(plays) - len(rows)

    @property
    def native_value(self) -> int:
        return len(self._client.sessions)

    @property
    def extra_state_attributes(self) -> dict[str, Any]:
        _, _, rows, more = self._shown()
        return {"sessions": rows, "more": more}

    async def async_added_to_hass(self) -> None:
        # Not the base class's listener, which writes on every frame: this one writes when the shown list differs (FR-28).
        self._written = self._shown()
        self.async_on_remove(self._client.add_listener(self._on_client_change))

    @callback
    def _on_client_change(self) -> None:
        shown = self._shown()
        if shown != self._written:
            self._written = shown
            self.async_write_ha_state()
