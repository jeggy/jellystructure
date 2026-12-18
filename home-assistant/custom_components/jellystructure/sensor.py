"""FR-21, FR-27 — the four sensors."""

from __future__ import annotations

from datetime import datetime
from typing import Any

from homeassistant.components.http.auth import async_sign_path
from homeassistant.components.sensor import SensorEntity, SensorStateClass
from homeassistant.core import CALLBACK_TYPE, HomeAssistant, callback
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.helpers.event import async_track_point_in_time
from homeassistant.util import dt as dt_util

from . import JellystructureConfigEntry
from .client import JellystructureClient, cut, shown_plays
from .const import IMAGE_RESIGN_BELOW, IMAGE_SIGN_FOR, SESSIONS_NAME_MAX
from .entity import JellystructureEntity
from .image import image_path, valid_image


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
        # FR-36 — a row's picture path as signed, and when: `unsigned path -> (signed path, signed at)`.
        self._signed: dict[str, tuple[str, datetime]] = {}
        self._resign_timer: CALLBACK_TYPE | None = None

    def _shown(self) -> tuple[bool, int, list[dict[str, Any]], int]:
        """What the sensor shows, with each row's `image` as its UNSIGNED path: FR-28 compares this, so a fresh signature is no change."""
        plays = shown_plays(self._client.sessions)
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
                "image": image_path(self._entry.entry_id, play["image"]) if valid_image(play.get("image")) else None,
            }
            for play in plays
        ]
        return self.available, len(self._client.sessions), rows, len(self._client.sessions) - len(rows)

    @property
    def native_value(self) -> int:
        return len(self._client.sessions)

    @property
    def extra_state_attributes(self) -> dict[str, Any]:
        _, _, rows, more = self._shown()
        return {"sessions": [{**row, "image": self._signed_path(row["image"])} for row in rows], "more": more}

    # -- FR-36: signing -------------------------------------------------------------------------------------------------

    def _signed_path(self, path: str | None) -> str | None:
        """The path HA signs for an hour (`authSig`), kept so a rewrite for another reason does not move the signature."""
        if path is None:
            return None
        if path not in self._signed:
            self._signed[path] = (async_sign_path(self.hass, path, IMAGE_SIGN_FOR, use_content_user=True), dt_util.utcnow())
        return self._signed[path][0]

    def _forget_unshown(self) -> None:
        shown = {row["image"] for row in self._shown()[2] if row["image"] is not None}
        for path in [p for p in self._signed if p not in shown]:
            del self._signed[path]

    def _schedule_resign(self) -> None:
        """When the earliest signature has under 10 minutes left, every row is re-signed in one write; nothing is scheduled with no picture."""
        if self._resign_timer is not None:
            self._resign_timer()
            self._resign_timer = None
        if not self._signed:
            return
        due = min(at for _, at in self._signed.values()) + IMAGE_SIGN_FOR - IMAGE_RESIGN_BELOW
        self._resign_timer = async_track_point_in_time(self.hass, self._resign, due)

    @callback
    def _resign(self, _now: datetime) -> None:
        self._resign_timer = None
        self._signed.clear()
        self.async_write_ha_state()  # signs every shown row afresh, in this one write

    async def async_added_to_hass(self) -> None:
        # Not the base class's listener, which writes on every frame: this one writes when the shown list differs (FR-28).
        self._written = self._shown()
        self.async_on_remove(self._client.add_listener(self._on_client_change))
        self.async_on_remove(self._cancel_resign)

    @callback
    def _cancel_resign(self) -> None:
        if self._resign_timer is not None:
            self._resign_timer()
            self._resign_timer = None

    @callback
    def async_write_ha_state(self) -> None:
        super().async_write_ha_state()
        # Every write, the first included, leaves the signatures it used and the timer that renews them.
        self._forget_unshown()
        self._schedule_resign()

    @callback
    def _on_client_change(self) -> None:
        shown = self._shown()
        if shown != self._written:
            self._written = shown
            self.async_write_ha_state()
