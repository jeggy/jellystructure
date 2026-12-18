"""FR-26 — the last snapshot with users and titles redacted, the reconnect count and the last close code."""

from __future__ import annotations

from typing import Any

from homeassistant.components.diagnostics import async_redact_data
from homeassistant.core import HomeAssistant

from . import JellystructureConfigEntry
from .const import CONF_TOKEN, CONF_URL

# Users and titles are the household's; a device name names whose it is, so it goes too; an `image` names an item by its id.
TO_REDACT_ENTRY = {CONF_TOKEN, CONF_URL}
TO_REDACT_SESSION = {"user", "title", "device", "image"}


async def async_get_config_entry_diagnostics(hass: HomeAssistant, entry: JellystructureConfigEntry) -> dict[str, Any]:
    client = entry.runtime_data
    return {
        "entry": async_redact_data(dict(entry.data), TO_REDACT_ENTRY),
        "connected": client.connected,
        "ready": client.ready,
        "reconnect_count": client.reconnect_count,
        "last_close_code": client.last_close_code,
        "last_error": client.last_error,
        "snapshot": {
            "rev": client.rev,
            "summary": client.summary,
            "sessions": [async_redact_data(s, TO_REDACT_SESSION) for s in client.sessions],
        },
    }
