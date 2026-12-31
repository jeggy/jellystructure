import { expect, Page, WebSocketRoute } from "@playwright/test";

/**
 * DEB-11747 (DEB-11476) — what the feature-page spec needs that the mock stack cannot make on its own: a feature that is running, with seven parts, failures and waiting
 * groups, and a socket the test can speak through. Every name here is made up; the repository is public.
 */

export const JF_USER = process.env.JELLYFIN_USER ?? "admin";
export const JF_PASS = process.env.JELLYFIN_PASS ?? "password";

export async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

/** The page's `/ws` sockets. `routeWebSocket` routes cannot be removed, so the handler decides: closed while `blocked`, answered by this test while `mock`, the real server otherwise. */
export class Sockets {
  mock = false;
  blocked = false;
  sockets: WebSocketRoute[] = [];
  /** What the page sent up, in order. */
  sent: string[] = [];

  async install(page: Page) {
    await page.routeWebSocket(/\/ws$/, (ws) => {
      if (this.blocked) { ws.close(); return; }
      this.sockets.push(ws);
      ws.onMessage((m) => this.sent.push(String(m)));
      if (this.mock) return;
      const server = ws.connectToServer();
      ws.onMessage((m) => server.send(m));
      server.onMessage((m) => ws.send(m));
      server.onClose(() => ws.close());
    });
  }

  reset() { this.sockets = []; this.sent = []; this.mock = false; this.blocked = false; }

  /** Pushes an event to every socket the page has open, as the server would. */
  push(event: object) {
    const text = JSON.stringify(event);
    for (const s of this.sockets) { try { s.send(text); } catch { /* a closed socket */ } }
  }
}

const NINE = [
  ["find", "Find new & changed", false], ["metadata", "Metadata & artwork", false], ["segments", "Intro & credits", true],
  ["health", "File health", true], ["subtitles", "Subtitles", true], ["suggestions", "Recommendations & suggestions", false],
  ["music", "Music", false], ["audiobooks", "Audiobooks", false], ["direct_play", "Make files play directly", true],
] as const;

export function feature(id: string, over: Record<string, unknown> = {}) {
  const f = NINE.find((n) => n[0] === id)!;
  return {
    id, name: f[1], queuesWork: f[2], state: "idle", locked: id === "find", enabled: true, line: "", every: "hourly", lastRan: "2 h ago", next: "in 40 min",
    waiting: 0, waitingText: f[2] ? "0" : "—", canRun: true, canEmpty: false, ...over,
  };
}

/** `GET /api/processing/activity`: Music running in the scan and Intro & credits reading queued work. */
export function activityView(over: Record<string, unknown> = {}) {
  return {
    features: NINE.map((n) => feature(n[0], n[0] === "music"
      ? { state: "running", canRun: false, runReason: "A scan is running. Wait for it, or cancel it on Now." }
      : n[0] === "segments"
        ? { state: "running", line: "running · Test Show · Season 2 · 4 of 10 · 37 waiting", runningLabel: "Test Show · Season 2", pct: 40, waiting: 37, waitingText: "37", canEmpty: true, emptyTitle: "Empty the Intro & credits queue?", emptyBody: "37 waiting episodes are removed.", emptyKeep: "This cannot be undone." }
        : {})),
    run: {
      state: "running", jobId: "run-1", title: "Scan · started 4 min ago", sub: "Started by a person.", badge: "Running", canCancel: true,
      lines: [
        { featureId: "find", name: "Find new & changed", state: "done", text: "9 190 looked at" },
        { featureId: "music", name: "Music", state: "running", text: "Running · Match on the music database" },
        { featureId: "segments", name: "Intro & credits", state: "queued", text: "Queued 37 episodes", chip: "being read in the background" },
      ],
    },
    ...over,
  };
}

const NOW_MS = 1_760_000_000;
const MUSIC_PARTS = [
  ["scan", "Read the music library", "done", { text: "640 albums read" }],
  ["match", "Match on the music database", "running", { text: "212 of 640", current: 212, total: 640, item: "Test Album 212 · Test Artist" }],
  ["compare", "Songs held twice", "waiting", {}],
  ["artwork", "Covers & pictures", "waiting", {}],
  ["lyrics", "Lyrics", "waiting", {}],
  ["nfo", "Album/artist NFO files", "skipped", { reason: "Off in Settings" }],
  ["tags", "Write tags", "blocked", { reason: "No folder is set to write tags into." }],
] as const;

export function musicDetail(over: Record<string, unknown> = {}) {
  return {
    id: "music", name: "Music", state: "running", about: "Reads the music library, matches it on the music database and fills in covers, lyrics and tags.",
    controls: { canRun: false, runReason: "A scan is running. Wait for it, or cancel it on Now.", canCancelRun: true, cancelRunHint: "This stops the whole scan, not only Music." },
    now: { item: "Test Album 212 · Test Artist", countText: "album 212 of 640", current: 211, total: 640, pct: 33 },
    parts: MUSIC_PARTS.map(([id, name, state, rest]) => ({ id, name, state, ...rest })),
    failed: { items: [{ item: "Test Album 9 · Test Artist", error: "The music database didn't answer.", canRetry: true, itemId: "title-9" }, { item: "Test Album 10 · Other Artist", error: "No match was found.", canRetry: false, retryReason: "This line does not say which title it was." }], total: 2 },
    log: { title: "Log · this run", lines: [
      { ts: NOW_MS, level: "info", who: "Match on the music database", text: "Matching album 212" },
      { ts: NOW_MS + 1, level: "warn", who: "Match on the music database", text: "Test Album 9 · The music database didn't answer." },
    ] },
    lastRan: "2 h ago", next: "in 40 min", ...over,
  };
}

export function introDetail(over: Record<string, unknown> = {}) {
  return {
    id: "segments", name: "Intro & credits", state: "running", about: "Finds where each intro and the credits start and end.",
    controls: { canRun: false, runReason: "A scan is running. Wait for it, or cancel it on Now.", canEmpty: true, emptyTitle: "Empty the Intro & credits queue?", emptyBody: "37 waiting episodes are removed.", emptyKeep: "This cannot be undone." },
    now: { item: "Test Show · Season 2", countText: "episode 4 of 10", current: 4, total: 10, pct: 40, speedText: "about 2 min an episode", etaText: "about 14 min left", etaSeconds: 840 },
    parts: [],
    failed: { items: [{ item: "Test Show · S01E03", error: "The file ended early.", canRetry: true, jobId: "job-77" }], total: 1 },
    waiting: { groups: [
      { key: "show-1:s3", label: "Test Show · Season 3", count: 12, countText: "12 episodes" },
      { key: "show-2:s1", label: "Other Show · Season 1", count: 8, countText: "8 episodes" },
      { key: "films", label: "Films", count: 17, countText: "17 films" },
    ], total: 37, totalText: "37 waiting", canCancel: true },
    log: { title: "Log · this run", lines: [{ ts: NOW_MS, level: "info", who: "Intro & credits", text: "Read Test Show · S02E04" }] },
    lastRan: "2 h ago", next: "in 40 min", ...over,
  };
}

/** The sentence a pushed detail is wrapped in on the wire. */
export const detailEvent = (detail: object) => ({ type: "processing_feature_detail", detail });
export const featureEvent = (f: object) => ({ type: "processing_feature", feature: f });
export const runEvent = (run: object) => ({ type: "processing_run", run });
export const stepEvent = (step: string, current: number, total: number, item: string) => ({ type: "step_progress", jobId: "run-1", step, item, current, total });

export async function json(page: Page, glob: string | RegExp, body: unknown, status = 200) {
  await page.route(glob, (r) => r.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) }));
}
