"""FR-21 — the three binary sensors."""

from __future__ import annotations

from typing import Any

from homeassistant.components.binary_sensor import BinarySensorDeviceClass, BinarySensorEntity
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from . import JellystructureConfigEntry
from .entity import JellystructureEntity


async def async_setup_entry(hass: HomeAssistant, entry: JellystructureConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    client = entry.runtime_data
    async_add_entities([LibraryScan(entry, client, "library_scan"), Problem(entry, client, "problem"), Connected(entry, client, "connected")])


class LibraryScan(JellystructureEntity, BinarySensorEntity):
    _attr_device_class = BinarySensorDeviceClass.RUNNING

    @property
    def is_on(self) -> bool:
        return bool((self._client.summary.get("scan") or {}).get("running"))

    @property
    def extra_state_attributes(self) -> dict[str, Any]:
        return {"step": (self._client.summary.get("scan") or {}).get("step")}


class Problem(JellystructureEntity, BinarySensorEntity):
    _attr_device_class = BinarySensorDeviceClass.PROBLEM

    @property
    def is_on(self) -> bool:
        return (self._client.summary.get("server") or {}).get("status") != "ok"


class Connected(JellystructureEntity, BinarySensorEntity):
    """The socket is up. The one entity that stays available while it is down."""

    _attr_device_class = BinarySensorDeviceClass.CONNECTIVITY
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    _available_when_down = True

    @property
    def is_on(self) -> bool:
        return self._client.connected
