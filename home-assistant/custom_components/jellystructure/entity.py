"""The base of every jellystructure entity (DEB-8533, FR-21)."""

from __future__ import annotations

from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.entity import Entity

from . import device_info_for
from .client import JellystructureClient


class JellystructureEntity(Entity):
    """Push-fed: no polling. Unavailable while the socket is down, until the next snapshot (FR-20)."""

    _attr_has_entity_name = True
    _attr_should_poll = False
    # `connected` overrides this: it is the one entity that must say the socket is down.
    _available_when_down = False

    def __init__(self, entry, client: JellystructureClient, key: str) -> None:
        self._entry = entry
        self._client = client
        self._attr_unique_id = f"{entry.entry_id}_{key}"
        self._attr_translation_key = key

    @property
    def device_info(self) -> DeviceInfo:
        return device_info_for(self._entry, self._client)

    @property
    def available(self) -> bool:
        return self._available_when_down or self._client.ready

    async def async_added_to_hass(self) -> None:
        self.async_on_remove(self._client.add_listener(self.async_write_ha_state))
