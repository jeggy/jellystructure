# jellystructure for Home Assistant

A custom integration that shows what jellystructure is doing as seven small entities. jellystructure **pushes** over one
WebSocket and the integration never polls. It needs a *monitor token*, which is read-only and no one's account
(spec: [`home-assistant-watches-the-server-through-a-monitor-token.md`](../specs/requirements/home-assistant-watches-the-server-through-a-monitor-token.md);
the API contract is in `specs/plan.md` under *Monitor*).

## Install

1. Copy [`custom_components/jellystructure/`](custom_components/jellystructure) into your Home Assistant's
   `config/custom_components/` (so `config/custom_components/jellystructure/manifest.json` exists). There is no HACS in v1.
2. Restart Home Assistant.
3. In jellystructure's admin, open **Settings ▸ Connections ▸ Monitor tokens**, give the token a name and create it. The
   token (`jsm_…`) is shown **once**.
4. In Home Assistant: **Settings ▸ Devices & services ▸ Add integration ▸ jellystructure**. Enter the server's address
   (`https://…`, no path needed) and the token. Revoking the token makes Home Assistant ask for a new one.

## What you get

One device, **jellystructure**, whose model is the server version.

| Entity | State |
|---|---|
| `sensor.jellystructure_active_sessions` | plays running now, paused included; attributes `ravilo`, `other`, `paused` |
| `sensor.jellystructure_transcodes` | plays being transcoded |
| `sensor.jellystructure_clients` | devices seen in the last 10 minutes |
| `sensor.jellystructure_now_playing` | the newest Ravilo play's title, else `idle`; attributes `user`, `device`, `progress_pct` (not recorded) |
| `binary_sensor.jellystructure_library_scan` | on while a scan runs; attribute `step` |
| `binary_sensor.jellystructure_problem` | on when the server is `degraded` or `down` |
| `binary_sensor.jellystructure_connected` | the socket is up (diagnostic) |

While the socket is down every entity but `connected` is `unavailable`, until the next snapshot. Plays on other Jellyfin
clients are only counted: never a user, device or title.

**Action** `jellystructure.get_sessions` returns the Ravilo plays with exact positions (`position_ms`, `duration_ms`) and
`other_playing`. Use it in a script or from Developer tools ▸ Actions; nothing is stored.

**Events** on the bus, for Ravilo plays: `jellystructure_session_started` and `jellystructure_session_ended`, with
`{user, device, kind, title}`. Pause, resume and progress are not fired. A snapshot after a gap (Home Assistant or the
server restarted) fires the ones that started or ended in between; the first snapshot after Home Assistant starts fires
nothing for plays already running.

No Lovelace resource, card or static path is added.

## Tests

```sh
docker build -f home-assistant/Dockerfile.test -t jellystructure-ha-tests .
docker run --rm jellystructure-ha-tests
```

`pytest-homeassistant-custom-component` trails Home Assistant core, so the behaviour tests run on the release it pins
(see `Dockerfile.test`), and `smoke.py` loads the integration on Home Assistant 2026.12.2, the household's. CI runs the
same image (`ci / home-assistant`).
