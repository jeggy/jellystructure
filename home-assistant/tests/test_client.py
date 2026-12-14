"""The pure parts of the client (FR-19, FR-20)."""

from __future__ import annotations

import pytest

from custom_components.jellystructure.client import backoff_delay, events_url, normalize_url
from custom_components.jellystructure.const import BACKOFF_CAP


def test_backoff_follows_the_steps_and_caps_at_sixty() -> None:
    no_jitter = [backoff_delay(n, lambda: 0.0) for n in range(9)]
    assert no_jitter == [1, 2, 5, 10, 30, 60, 60, 60, 60]
    full_jitter = [backoff_delay(n, lambda: 1.0) for n in range(9)]
    assert full_jitter[:4] == pytest.approx([1.2, 2.4, 6.0, 12.0])
    assert max(full_jitter) == BACKOFF_CAP


@pytest.mark.parametrize(
    ("raw", "base"),
    [
        ("https://jelly.example.com/", "https://jelly.example.com"),
        (" http://10.0.0.5:9505 ", "http://10.0.0.5:9505"),
        ("https://example.com/js/?x=1#f", "https://example.com/js"),
    ],
)
def test_normalize_url(raw: str, base: str) -> None:
    assert normalize_url(raw) == base


@pytest.mark.parametrize("raw", ["jelly.example.com", "ftp://x", "", "http://"])
def test_normalize_url_rejects(raw: str) -> None:
    with pytest.raises(ValueError):
        normalize_url(raw)


def test_events_url_uses_ws_and_keeps_a_path_prefix() -> None:
    assert events_url("http://h:9505") == "ws://h:9505/api/monitor/events"
    assert events_url("https://h/js") == "wss://h/js/api/monitor/events"
