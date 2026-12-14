"""FR-19 — OK, 401, unreachable; unique id; reauth."""

from __future__ import annotations

from homeassistant.config_entries import SOURCE_USER
from homeassistant.core import HomeAssistant
from homeassistant.data_entry_flow import FlowResultType
from aiohttp import web
from aiohttp.test_utils import TestServer

from custom_components.jellystructure.const import CONF_TOKEN, CONF_URL, DOMAIN

from .conftest import TOKEN, FakeJellystructure


async def _start(hass: HomeAssistant):
    return await hass.config_entries.flow.async_init(DOMAIN, context={"source": SOURCE_USER})


async def test_ok_creates_an_entry_keyed_on_the_url(hass: HomeAssistant, fake: FakeJellystructure) -> None:
    result = await _start(hass)
    assert result["type"] is FlowResultType.FORM and result["step_id"] == "user"
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_URL: fake.url + "/", CONF_TOKEN: TOKEN})
    assert result["type"] is FlowResultType.CREATE_ENTRY
    assert result["data"] == {CONF_URL: fake.url, CONF_TOKEN: TOKEN}
    entry = hass.config_entries.async_entries(DOMAIN)[0]
    assert entry.unique_id == fake.url
    await hass.config_entries.async_unload(entry.entry_id)
    await hass.async_block_till_done()


async def test_a_bad_token_is_invalid_auth(hass: HomeAssistant, fake: FakeJellystructure) -> None:
    result = await _start(hass)
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_URL: fake.url, CONF_TOKEN: "jsm_wrong"})
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"base": "invalid_auth"}
    assert not hass.config_entries.async_entries(DOMAIN)


async def test_an_unreachable_server_is_cannot_connect(hass: HomeAssistant) -> None:
    gone = TestServer(web.Application())
    await gone.start_server()
    url = str(gone.make_url("")).rstrip("/")
    await gone.close()
    result = await _start(hass)
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_URL: url, CONF_TOKEN: TOKEN})
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"base": "cannot_connect"}


async def test_a_url_without_a_scheme_is_refused(hass: HomeAssistant) -> None:
    result = await _start(hass)
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_URL: "jelly.example.com", CONF_TOKEN: TOKEN})
    assert result["errors"] == {CONF_URL: "invalid_url"}


async def test_the_same_server_twice_is_aborted(hass: HomeAssistant, fake: FakeJellystructure, entry) -> None:
    result = await _start(hass)
    result = await hass.config_entries.flow.async_configure(result["flow_id"], {CONF_URL: fake.url, CONF_TOKEN: TOKEN})
    assert result["type"] is FlowResultType.ABORT
    assert result["reason"] == "already_configured"
