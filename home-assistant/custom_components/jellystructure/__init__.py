"""jellystructure for Home Assistant (DEB-8533): the monitor socket as a handful of small, stable entities."""

from __future__ import annotations

import logging
from typing import Any

import voluptuous as vol
from datetime import timedelta

from homeassistant.config_entries import ConfigEntry
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, ServiceCall, SupportsResponse
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.aiohttp_client import async_get_clientsession
from homeassistant.helpers.event import async_track_time_interval
from homeassistant.helpers.typing import ConfigType

from .client import CannotConnect, InvalidAuth, JellystructureClient
from .const import ATTR_CONFIG_ENTRY_ID, CONF_TOKEN, CONF_URL, DOMAIN, SERVICE_GET_SESSIONS
from .image import JellystructureImageView, shown_images

_LOGGER = logging.getLogger(__name__)

PLATFORMS = [Platform.BINARY_SENSOR, Platform.SENSOR]

# FR-25 (amended by DEB-9226 FR-35) — no frontend resource: no Lovelace resource, card or static path is registered anywhere in this
# integration. Its only HTTP surface is the one authenticated picture view, registered once.
_VIEW_REGISTERED = f"{DOMAIN}_image_view"

type JellystructureConfigEntry = ConfigEntry[JellystructureClient]

CONFIG_SCHEMA = cv.config_entry_only_config_schema(DOMAIN)

GET_SESSIONS_SCHEMA = vol.Schema({vol.Optional(ATTR_CONFIG_ENTRY_ID): cv.string})


def device_info_for(entry: ConfigEntry, client: JellystructureClient) -> dr.DeviceInfo:
    """FR-21 — one device "jellystructure"; its model is the server version."""
    return dr.DeviceInfo(
        identifiers={(DOMAIN, entry.entry_id)},
        name="jellystructure",
        manufacturer="jellystructure",
        model=client.server_version,
        configuration_url=client.base_url,
        entry_type=dr.DeviceEntryType.SERVICE,
    )


async def async_setup(hass: HomeAssistant, config: ConfigType) -> bool:
    """FR-22 — the action is registered once for the domain, not per entry."""

    async def get_sessions(call: ServiceCall) -> dict[str, Any]:
        entries = [e for e in hass.config_entries.async_entries(DOMAIN) if getattr(e, "runtime_data", None) is not None]
        wanted = call.data.get(ATTR_CONFIG_ENTRY_ID)
        if wanted is not None:
            entries = [e for e in entries if e.entry_id == wanted]
        if len(entries) != 1:
            raise ServiceValidationError(
                "Say which jellystructure server with config_entry_id" if entries else "No jellystructure server is set up"
            )
        client: JellystructureClient = entries[0].runtime_data
        try:
            return await client.async_get_sessions()
        except InvalidAuth as err:
            raise HomeAssistantError("The monitor token is no longer valid") from err
        except CannotConnect as err:
            raise HomeAssistantError(f"Cannot reach jellystructure: {err}") from err

    hass.services.async_register(
        DOMAIN, SERVICE_GET_SESSIONS, get_sessions, schema=GET_SESSIONS_SCHEMA, supports_response=SupportsResponse.ONLY
    )
    return True


async def async_setup_entry(hass: HomeAssistant, entry: JellystructureConfigEntry) -> bool:
    client = JellystructureClient(
        async_get_clientsession(hass),
        entry.data[CONF_URL],
        entry.data[CONF_TOKEN],
        on_event=lambda event, data: hass.bus.async_fire(event, data),
        on_auth_failed=lambda: entry.async_start_reauth(hass),
    )
    entry.runtime_data = client

    # FR-35 — one view for every entry of the domain, registered once.
    if not hass.data.get(_VIEW_REGISTERED):
        hass.http.register_view(JellystructureImageView())
        hass.data[_VIEW_REGISTERED] = True

    def sync_images(*_: Any) -> None:
        # A picture is dropped 10 minutes after its row leaves `sessions`; the minute sweep covers a server that goes quiet.
        client.images.sync(set(shown_images(entry.entry_id, client.sessions)))

    entry.async_on_unload(client.add_listener(sync_images))
    entry.async_on_unload(async_track_time_interval(hass, sync_images, timedelta(minutes=1)))

    def keep_device_model() -> None:
        # The device's model is the server version, which moves when the server is upgraded.
        version = client.server_version
        if version is None:
            return
        # The device belongs to this entry, so ask for the entry's devices: `async_get_device` is deprecated (HA 2027.8).
        registry = dr.async_get(hass)
        for device in dr.async_entries_for_config_entry(registry, entry.entry_id):
            if device.model != version:
                registry.async_update_device(device.id, model=version)

    entry.async_on_unload(client.add_listener(keep_device_model))

    # FR-29 — 1.0.0's `now_playing` is gone; its registry entry would linger as "no longer provided".
    registry = er.async_get(hass)
    if (retired := registry.async_get_entity_id("sensor", DOMAIN, f"{entry.entry_id}_now_playing")) is not None:
        registry.async_remove(retired)

    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    client.start(lambda coro, name: entry.async_create_background_task(hass, coro, name))
    return True


async def async_unload_entry(hass: HomeAssistant, entry: JellystructureConfigEntry) -> bool:
    unloaded = await hass.config_entries.async_unload_platforms(entry, PLATFORMS)
    if unloaded:
        await entry.runtime_data.stop()
    return unloaded
