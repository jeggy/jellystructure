import { Page } from "@playwright/test";

/**
 * DEB-7938 — an invented `GET /api/tv/admin/overview` for the Users & devices page. No title, filename or
 * person here is real: this repository is public (scripts/check-deanonymization.sh).
 *
 * Three people:
 *   Fixture Anna — admin, six devices (so the three-then-more rule fires), one connected and playing a
 *                  title, one with a version history, two admin web sessions plus two more (four, so
 *                  *Admin web sessions* has its own three-then-more).
 *   Fixture Jonas — restricted, one device with every FR-2 warning at once (unstable, behind, quality),
 *                  a policy a device is still older than, and a `max_rating` (the access line keeps it).
 *   Fixture Marit — no devices at all, a `max_rating` set (which used to draw `kids`).
 *   Fixture Olav  — no devices, and Jellyfin no longer lists them.
 */
const NOW = Date.now();
const MIN = 60_000;
const DAY = 24 * 60 * MIN;

const device = (over: Record<string, unknown>) => ({
  device_id: "dev-x", name: "Fixture Device", connected: false, is_admin: false, is_kids: false,
  created_at: NOW - 30 * DAY, last_seen: NOW - 3 * 60 * MIN, now_playing: null, recent_quality: null,
  decode_max_bitrate_hevc: null, decode_max_bitrate_h264: null, decode_measured_at: null,
  stream_holds_bps: null, stream_stalled_bps: null, stream_stalled_at: null, stream_decode_failed: {},
  app_version: "1.77", platform: "tv", reconnects_last_hour: null, releases_behind: null, behind_since: null,
  version_since: NOW - 5 * DAY, versions: [], ...over,
});

const policy = (over: Record<string, unknown>) => ({
  is_admin: false, all_folders: true, library_count: null, total_libraries: 3, allowed_tags: [], blocked_tags: [],
  max_rating: null, known: true, stale: false, music: null, absent: false, ...over,
});

export const FIXTURE_OVERVIEW = [
  {
    user_id: "u-anna", username: "Fixture Anna", avatar_url: null,
    policy: policy({ is_admin: true, music: "yes" }),
    devices: [
      device({ device_id: "a-tv", name: "Fixture Living Room TV", connected: true, platform: "tv", last_seen: NOW - 20_000,
        now_playing: "Fixture Film One", decode_max_bitrate_hevc: 80_000_000, decode_max_bitrate_h264: 40_000_000,
        decode_measured_at: NOW - 2 * DAY, version_since: NOW - 3 * DAY,
        versions: [
          { app_version: "1.77", first_seen_at: NOW - 3 * DAY, observed: true },
          { app_version: "1.76", first_seen_at: NOW - 40 * DAY, observed: true },
          { app_version: "1.74", first_seen_at: NOW - 90 * DAY, observed: false },
        ] }),
      device({ device_id: "a-mac", name: "Fixture Laptop", platform: "mac", versions: [{ app_version: "1.77", first_seen_at: NOW - 5 * DAY, observed: true }] }),
      device({ device_id: "a-phone", name: "Fixture Phone", platform: "phone", last_seen: NOW - 30 * 60 * MIN }),
      device({ device_id: "a-cast", name: "Fixture Kitchen Speaker", platform: "cast-audio", last_seen: NOW - 4 * DAY }),
      device({ device_id: "a-web", name: "Fixture Browser", platform: "web", last_seen: NOW - 14 * DAY }),
      device({ device_id: "a-tizen", name: "Fixture Bedroom Set", platform: "tizen", connected: true, last_seen: NOW - 40_000 }),
    ],
    sessions: [
      { id: "s-1", created_at: NOW - 60 * MIN, last_used_at: NOW - 1000, expires_at: NOW + DAY, is_current: true },
      { id: "s-2", created_at: NOW - 9 * DAY, last_used_at: NOW - 2 * DAY, expires_at: NOW + DAY, is_current: false },
      { id: "s-3", created_at: NOW - 12 * DAY, last_used_at: NOW - 5 * DAY, expires_at: NOW + DAY, is_current: false },
      { id: "s-4", created_at: NOW - 20 * DAY, last_used_at: NOW - 9 * DAY, expires_at: NOW + DAY, is_current: false },
    ],
  },
  {
    user_id: "u-jonas", username: "Fixture Jonas", avatar_url: null,
    policy: policy({ all_folders: false, library_count: 1, stale: true, max_rating: 12 }),
    devices: [
      device({ device_id: "j-tv", name: "Fixture Den TV", connected: true, platform: "tizen", app_version: "1.70",
        reconnects_last_hour: 38, releases_behind: 7, behind_since: NOW - 12 * DAY,
        recent_quality: { device_id: "j-tv", jellyfin_id: "j1", play_session_id: "p1", dropped_frames: 40, rebuffer_count: 3, rebuffer_ms: 9000,
          direct_play: false, link_kind: "wifi", link_mbps: 24, frozen_count: 1, frozen_ms: 2000, updated_at: NOW - MIN } }),
    ],
    sessions: [],
  },
  {
    user_id: "u-marit", username: "Fixture Marit", avatar_url: null,
    policy: policy({ max_rating: 10 }),
    devices: [],
    sessions: [],
  },
  {
    user_id: "u-olav", username: "Fixture Olav", avatar_url: null,
    policy: policy({ absent: true }),
    devices: [],
    sessions: [],
  },
];

/** Stub the three reads the page makes, plus `/ws` and the session list, so the page draws only this. */
export async function stubUsersPage(page: Page, overview: unknown = FIXTURE_OVERVIEW) {
  await page.routeWebSocket("**/ws", () => { /* accepted, never speaks */ });
  await page.route("**/api/tv/admin/playback/sessions", (r) =>
    r.fulfill({ json: { serverNowMs: NOW, householdControl: false, sessions: [] } }));
  await page.route("**/api/tv/admin/overview", (r) => r.fulfill({ json: overview }));
  await page.route("**/api/tv/admin/removed-users", (r) =>
    r.fulfill({ json: [{ username: "Fixture Removed", removed_at: NOW - 2 * DAY, device_count: 2 }] }));
  await page.route("**/api/tv/admin/ravilo-version", (r) =>
    r.fulfill({ json: { latest: "1.77", release: true, behind: 1, devices: 6 } }));
}
