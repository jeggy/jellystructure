"""FR-35 — a play's picture, served to the dashboard behind Home Assistant's own authentication (DEB-9226).

The integration fetches a picture from jellystructure by type and id with the monitor token in a header (FR-33), and hands it to
the card through one authenticated view. The path the card loads is signed by Home Assistant for an hour (FR-36), so an `<img>`
needs nothing else, and no jellystructure address or token ever reaches the browser. Pictures are held in memory only.
"""

from __future__ import annotations

import asyncio
import hashlib
import time
from collections import OrderedDict
from collections.abc import Awaitable, Callable
from typing import Any

from aiohttp import web
from homeassistant.components.http import HomeAssistantView
from homeassistant.core import HomeAssistant

from .const import (
    DOMAIN,
    IMAGE_BROWSER_MAX_AGE,
    IMAGE_BYTES_MAX,
    IMAGE_CACHE_MAX,
    IMAGE_KEEP_AFTER_LEAVING,
    IMAGE_PATH,
    IMAGE_VIEW_URL,
)


class ImageNotFound(Exception):
    """jellystructure has no such picture for the monitor (404), or it is not one we serve."""


class ImageUnavailable(Exception):
    """jellystructure did not answer, or refused for now (429, 5xx)."""


def image_key(entry_id: str, image: dict[str, Any]) -> str:
    """FR-35 — opaque: no item id appears in a Home Assistant URL."""
    raw = f"{entry_id}:{image.get('type')}:{image.get('id')}:{image.get('v')}"
    return hashlib.sha256(raw.encode()).hexdigest()[:16]


def image_path(entry_id: str, image: dict[str, Any]) -> str:
    """The unsigned view path of a row's picture."""
    return f"{IMAGE_PATH}/{entry_id}/{image_key(entry_id, image)}"


def valid_image(image: Any) -> bool:
    return isinstance(image, dict) and isinstance(image.get("type"), str) and isinstance(image.get("id"), str) and bool(image["id"])


class ImageCache:
    """At most `IMAGE_CACHE_MAX` pictures, least recently used out; a picture is dropped `IMAGE_KEEP_AFTER_LEAVING` s after its row left."""

    def __init__(
        self,
        fetch: Callable[[str, str], Awaitable[tuple[bytes, str]]],
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self._fetch = fetch
        self._clock = clock
        self._pictures: OrderedDict[str, tuple[bytes, str]] = OrderedDict()
        self._left_at: dict[str, float] = {}
        self._inflight: dict[str, asyncio.Future[tuple[bytes, str]]] = {}

    def __len__(self) -> int:
        return len(self._pictures)

    def __contains__(self, key: str) -> bool:
        return key in self._pictures

    def sync(self, wanted: set[str]) -> None:
        """Told which keys are in `sessions` now: starts the clock on a picture whose row left, stops it on one that came back."""
        now = self._clock()
        for key in self._pictures:
            if key in wanted:
                self._left_at.pop(key, None)
            else:
                self._left_at.setdefault(key, now)
        for key, since in list(self._left_at.items()):
            if key not in self._pictures:
                del self._left_at[key]
            elif now - since >= IMAGE_KEEP_AFTER_LEAVING:
                del self._left_at[key]
                del self._pictures[key]

    async def async_get(self, key: str, image: dict[str, Any]) -> tuple[bytes, str]:
        """The picture's bytes and content type. Concurrent misses for one key share one fetch."""
        if (hit := self._pictures.get(key)) is not None:
            self._pictures.move_to_end(key)
            return hit
        pending = self._inflight.get(key)
        if pending is None:
            pending = asyncio.ensure_future(self._load(key, image))
            # If every caller gave up, the failure is still consumed here.
            pending.add_done_callback(lambda f: f.cancelled() or f.exception())
            self._inflight[key] = pending
        return await asyncio.shield(pending)

    async def _load(self, key: str, image: dict[str, Any]) -> tuple[bytes, str]:
        try:
            body, content_type = await self._fetch(image["type"], image["id"])
            if len(body) > IMAGE_BYTES_MAX:
                raise ImageNotFound
            self._pictures[key] = (body, content_type)
            while len(self._pictures) > IMAGE_CACHE_MAX:
                self._pictures.popitem(last=False)
            return body, content_type
        finally:
            self._inflight.pop(key, None)


class JellystructureImageView(HomeAssistantView):
    """FR-35 — `GET /api/jellystructure/image/{entry_id}/{key}`; Home Assistant's auth (a token or a valid `authSig`) runs first."""

    url = IMAGE_VIEW_URL
    name = "api:jellystructure:image"
    requires_auth = True

    async def get(self, request: web.Request, entry_id: str, key: str) -> web.Response:
        hass: HomeAssistant = request.app["hass"]
        entry = hass.config_entries.async_get_entry(entry_id)
        client = getattr(entry, "runtime_data", None) if entry is not None and entry.domain == DOMAIN else None
        if client is None:
            return web.Response(status=404)
        # Only a row in `sessions` has a picture to ask for; a key that was never one (or left) is no picture.
        image = shown_images(entry_id, client.sessions).get(key)
        if image is None:
            return web.Response(status=404)
        try:
            body, content_type = await client.images.async_get(key, image)
        except ImageNotFound:
            return web.Response(status=404)
        except ImageUnavailable:
            return web.Response(status=503)
        return web.Response(
            body=body,
            headers={
                "Content-Type": content_type,
                "Cache-Control": f"private, max-age={IMAGE_BROWSER_MAX_AGE}",
                # A picture is a picture: never script, never sniffed into something else, on this origin.
                "X-Content-Type-Options": "nosniff",
                "Content-Security-Policy": "default-src 'none'; sandbox",
            },
        )


def shown_images(entry_id: str, sessions: list[dict[str, Any]]) -> dict[str, dict[str, Any]]:
    """The `key -> image` of every row `sessions` shows (FR-27's newest 20) that has a picture."""
    from .client import shown_plays  # client imports this module for its cache

    return {image_key(entry_id, p["image"]): p["image"] for p in shown_plays(sessions) if valid_image(p.get("image"))}
