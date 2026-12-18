"""Constants for the jellystructure integration (DEB-8533)."""

from __future__ import annotations

from datetime import timedelta

DOMAIN = "jellystructure"

CONF_URL = "url"
CONF_TOKEN = "token"

# FR-23 — bus events, Ravilo plays only.
EVENT_SESSION_STARTED = f"{DOMAIN}_session_started"
EVENT_SESSION_ENDED = f"{DOMAIN}_session_ended"

SERVICE_GET_SESSIONS = "get_sessions"
ATTR_CONFIG_ENTRY_ID = "config_entry_id"

# FR-20 — reconnect back-off in seconds, capped at the last step; the attempt counter resets once a connection has
# stayed up for RESET_AFTER seconds.
BACKOFF_STEPS = (1, 2, 5, 10, 30, 60)
BACKOFF_CAP = 60
RESET_AFTER = 60

# The server closes a socket with these (FR-14).
CLOSE_REVOKED = 4401
CLOSE_TOO_MANY = 4429
CLOSE_RESTARTING = 1012

# FR-21 — no state or attribute over 1 KB (FR-27's `sessions` is the one exception); the state of a sensor is cut at 255.
STATE_MAX = 255
ATTRIBUTE_MAX = 255

# FR-27 — the one list an entity carries: at most this many rows, `user` and `device` cut at this length.
SESSIONS_MAX_ROWS = 20
SESSIONS_NAME_MAX = 64

# FR-35 — the one HTTP surface: an authenticated view that serves a play's picture to the dashboard.
IMAGE_VIEW_URL = "/api/jellystructure/image/{entry_id}/{key}"
IMAGE_PATH = "/api/jellystructure/image"
IMAGE_CACHE_MAX = 40
IMAGE_BYTES_MAX = 512 * 1024
IMAGE_KEEP_AFTER_LEAVING = 600  # seconds a picture stays after its row left `sessions`
IMAGE_BROWSER_MAX_AGE = 3600

# FR-36 — each row's path is signed for an hour, and re-signed (all rows, one write) when the earliest has under 10 minutes left.
IMAGE_SIGN_FOR = timedelta(hours=1)
IMAGE_RESIGN_BELOW = timedelta(minutes=10)
