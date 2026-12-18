# jellystructure for Home Assistant

A custom integration that shows what jellystructure is doing as seven small entities and a dashboard card. jellystructure **pushes** over one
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
| `sensor.jellystructure_sessions` | Ravilo plays running now, paused included; attribute `sessions` lists them newest first (`user`, `device`, `device_kind`, `kind`, `title`, `state`, `progress_pct`, `transcoding`, `started_at`), at most 20, and `more` counts the rest. Neither is recorded |
| `binary_sensor.jellystructure_library_scan` | on while a scan runs; attribute `step` |
| `binary_sensor.jellystructure_problem` | on when the server is `degraded` or `down` |
| `binary_sensor.jellystructure_connected` | the socket is up (diagnostic) |

`sensor.jellystructure_now_playing` (1.0.0) is gone in 1.1.0: it showed only the newest play. Setting up 1.1.0 removes its
entry from the entity registry; use `sessions` instead.

While the socket is down every entity but `connected` is `unavailable`, until the next snapshot. Plays on other Jellyfin
clients are only counted: never a user, device or title.

**Action** `jellystructure.get_sessions` returns the Ravilo plays with exact positions (`position_ms`, `duration_ms`) and
`other_playing`. Use it in a script or from Developer tools ▸ Actions; nothing is stored.

**Events** on the bus, for Ravilo plays: `jellystructure_session_started` and `jellystructure_session_ended`, with
`{user, device, kind, title}`. Pause, resume and progress are not fired. A snapshot after a gap (Home Assistant or the
server restarted) fires the ones that started or ended in between; the first snapshot after Home Assistant starts fires
nothing for plays already running.

No Lovelace resource, card or static path is added.

**Write rate and size.** `sessions` is written only when the list it shows changes: once per 5 % step of a play and once per
change of state, title or transcoding, and a `summary`-only frame writes nothing. That is about one write a minute for an
episode and one every 9 s for a short song. Three plays are about 0.7 KB a write; 20 plays are at most about 9 KB.

## Dashboard

[`dashboard/jellystructure.yaml`](dashboard/jellystructure.yaml) is one card made only of stock cards (four tiles and a
*Playing now* list: who watches what, where, how far on, and whether it transcodes). Open the dashboard, **Edit dashboard ▸
Add card ▸ Manual**, and paste the file's contents. No resource is installed.

## Automations

Is someone watching (a template condition; replace `Parent`):

```jinja
{{ state_attr('sensor.jellystructure_sessions','sessions') | selectattr('user','eq','Parent') | list | count > 0 }}
```

What is on a device (replace `Stue TV`):

```jinja
{{ state_attr('sensor.jellystructure_sessions','sessions') | selectattr('device','eq','Stue TV') | map(attribute='title') | first | default('nothing') }}
```

For "something just started", trigger on the `jellystructure_session_started` event instead; it carries the user and device.

## Tests

```sh
docker build -f home-assistant/Dockerfile.test -t jellystructure-ha-tests .
docker run --rm jellystructure-ha-tests
```

`pytest-homeassistant-custom-component` trails Home Assistant core, so the behaviour tests run on the release it pins
(see `Dockerfile.test`), and `smoke.py` loads the integration on Home Assistant 2026.12.2, the household's. CI runs the
same image (`ci / home-assistant`).
