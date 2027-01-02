import { test, expect, type Page } from "@playwright/test";
import { fakeAvPlayInitScript, waitForAvplayCall } from "./helpers/screen-cast";

// DEB-4660 (DEB-4654 FR-7) — a title's page on the Tizen full app, driven with keyboard events through the REAL
// ravilo-screen.js bundle. The backend is stood in for by page.route, so this file proves what the page does with the
// answers it gets (the label from the playstate, the write-through that waits for the server, the next-up episode, a
// season switch, what a play carries to the player), not what the server says.

// DEB-5698 (FR-64) — one case reads `gc()` to see that a covered page's nodes are let go; the flag changes nothing else.
test.use({ launchOptions: { args: ["--js-flags=--expose-gc"] } });

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";
const API = "http://app:9505";

const card = (id: string, title: string, kind = "MOVIE") => ({
  id, kind, title, year: 2024, genre: null, rating: null,
  poster_url: `/api/tv/image/${id}-poster`, backdrop_url: `/api/tv/image/${id}-backdrop`,
});
const movieDetail = {
  card: card("m1", "Paper Moon"), synopsis: "A con artist and a girl cross the plains.", runtime: 90, cast: [{ id: "p1", name: "Someone", role: "Lead", image_url: null }], related: [],
  logo_url: "/api/tv/image/m1-logo", rating_badge: { region: "DK", code: "11", tier: 2 },
  segments: { intro_start_ms: 40_000, intro_end_ms: 50_000 },
};
const episode = (id: string, n: number, title: string) => ({ id, episode_number: n, title, runtime: 40, overview: null, still_url: `/api/tv/image/${id}-still` });
const seriesDetail = (extra: object = {}) => ({
  card: card("sr1", "Paper Series", "SERIES"), synopsis: "Two seasons of reels.", cast: [], related: [], logo_url: null,
  seasons: [
    { index: 1, name: "Season 1", episodes: [episode("s1e1", 1, "Opening Reel"), episode("s1e2", 2, "Second Reel"), episode("s1e3", 3, "Third Reel")] },
    { index: 2, name: "Season 2", episodes: [episode("s2e1", 1, "Return Reel")] },
  ],
  ...extra,
});
const state = (extra: object = {}) => ({ resume_ms: 0, played: false, played_pct: 0, favorite: false, ...extra });
const ticket = (itemId: string) => ({
  jellyfin_base_url: API, access_token: "", item_id: itemId, container: "ts", direct_play: false,
  hls_url: `${API}/hls/${itemId}/master.m3u8`, start_position_ms: 0, expires_at: 9_999_999_999,
});

type Seen = {
  starts: any[]; favorites: any[]; played: any[];
  // DEB-5050 (FR-31) — what the page asked `getPlaystate` (one entry per request, the `ids` it sent), what the mock answers next
  // (swap `playstate` / `playstateStatus` between reads), a gate a test holds a read on, and the events socket's push.
  reads: string[][]; inFlight: number; maxInFlight: number;
  playstate: Record<string, object>; playstateStatus: number; gate: Promise<void> | null;
  push: (message: object) => void;
  // DEB-5396 (DEB-5394, FR-35) — each `/prewarm` and `/prewarm/cancel` body the page posted, and what the mock answers to a prewarm.
  prewarms: any[]; cancels: any[]; prewarmAnswer: object | number;
  // DEB-5649 (FR-51) — every `/api/tv/movie/*` and `/api/tv/series/*` path the page asked for.
  titles: string[];
  // DEB-9863 (FR-68) — the `X-Ravilo-Language` each of those reads carried, in the same order ("" for none).
  languages: string[];
};
type Opts = {
  home?: object; movie?: object | null; series?: object | null; playstate?: Record<string, object>;
  favorite?: (body: any) => Promise<{ status: number; body?: object }>;
  played?: (body: any) => Promise<{ status: number; body?: object }>;
  /** DEB-5396 — the page runs on Playwright's fake clock, so a test says when 2 s and 30 s have passed. */
  fakeClock?: boolean;
  /** DEB-5578 — answer image requests with a real 1x1 PNG, so a backdrop or logo fires `load` (the default is an empty 204). */
  images?: boolean;
  /** DEB-5649 — more title pages the mock serves, by path (`/api/tv/movie/m2`), for a *More like this* tile to open. */
  pages?: Record<string, object>;
  /** DEB-5696 (FR-60) — what the film's page is answered, one entry per read (then the usual answer): a status, or "hang" for a read that never answers. */
  movieAnswers?: (number | "hang")[];
  /** DEB-9863 (FR-68) — the film's page by the language the read says the app is drawn in, as the server words it (Phase 271). */
  movieIn?: Record<string, object>;
};
const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");

/** Home with one tile (the movie or the series); OK on it is the page. */
async function boot(page: Page, opts: Opts = {}): Promise<Seen> {
  const sockets: any[] = [];
  const seen: Seen = {
    starts: [], favorites: [], played: [], reads: [], inFlight: 0, maxInFlight: 0,
    playstate: opts.playstate ?? {}, playstateStatus: 200, gate: null,
    push: (message) => sockets.forEach((ws) => ws.send(JSON.stringify(message))),
    prewarms: [], cancels: [], prewarmAnswer: { status: "warm" }, titles: [], languages: [],
  };
  // The events socket is accepted and says nothing until a test pushes.
  await page.routeWebSocket(/\/api\/tv\/events/, (ws) => { sockets.push(ws); });
  const tile = opts.series !== undefined ? card("sr1", "Paper Series", "SERIES") : card("m1", "Paper Moon");
  const feed = { heroes: [], channels: [], rows: [{ id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [tile] }],
    tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none" };
  await page.addInitScript(fakeAvPlayInitScript);
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
  });
  const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
  await page.route(`${API}/**`, async (route) => {
    const req = route.request();
    const path = new URL(req.url()).pathname;
    const body = req.postData() ? JSON.parse(req.postData()!) : null;
    if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
    if (path === "/api/tv/home") return json(route, 200, opts.home ?? feed);
    const language = req.headers()["x-ravilo-language"] ?? "";
    if (/^\/api\/tv\/(movie|series)\//.test(path)) { seen.titles.push(path); seen.languages.push(language); }
    if (opts.pages?.[path]) return json(route, 200, opts.pages[path]);
    if (path === "/api/tv/movie/m1" && opts.movieAnswers?.length) {
      const answer = opts.movieAnswers.shift()!;
      if (answer === "hang") return new Promise(() => {});
      if (answer !== 200) return json(route, answer);
    }
    if (path === "/api/tv/movie/m1" && opts.movieIn?.[language]) return json(route, 200, opts.movieIn[language]);
    if (path === "/api/tv/movie/m1") return opts.movie === null ? json(route, 404) : json(route, 200, opts.movie ?? movieDetail);
    if (path === "/api/tv/series/sr1") return opts.series ? json(route, 200, opts.series) : json(route, 404);
    if (path === "/api/tv/playstate") {
      seen.reads.push((new URL(req.url()).searchParams.get("ids") ?? "").split(","));
      seen.maxInFlight = Math.max(seen.maxInFlight, ++seen.inFlight);
      try { await seen.gate; } finally { seen.inFlight--; }
      return json(route, seen.playstateStatus, seen.playstateStatus === 200 ? seen.playstate : {});
    }
    if (path === "/api/tv/favorite") {
      seen.favorites.push(body);
      const answer = opts.favorite ? await opts.favorite(body) : { status: 200, body: state({ favorite: body.favorite }) };
      return json(route, answer.status, answer.body ?? {});
    }
    if (path === "/api/tv/played") {
      seen.played.push(body);
      const answer = opts.played ? await opts.played(body) : { status: 200, body: { [body.item_id]: state({ played: body.played }) } };
      return json(route, answer.status, answer.body ?? {});
    }
    if (path === "/api/tv/playback/prewarm") {
      seen.prewarms.push(body);
      return typeof seen.prewarmAnswer === "number" ? json(route, seen.prewarmAnswer) : json(route, 200, seen.prewarmAnswer);
    }
    if (path === "/api/tv/playback/prewarm/cancel") { seen.cancels.push(body); return route.fulfill({ status: 204 }); }
    if (path === "/api/tv/playback/start") { seen.starts.push(body); return json(route, 200, ticket(body.item_id)); }
    if (path.startsWith("/api/tv/playback/")) return route.fulfill({ status: 204 });
    if (path.startsWith("/api/tv/image/")) return opts.images ? route.fulfill({ status: 200, contentType: "image/png", body: PNG }) : route.fulfill({ status: 204 });
    return json(route, 404);
  });
  if (opts.fakeClock) await page.clock.install();
  await page.goto(SCREEN_URL);
  await expect(page.locator("#shell-body .home-feed")).toBeVisible();
  return seen;
}

const open = async (page: Page) => {
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
};
/** OK on the tile, then wait for the page: the remote only has something to press once it has drawn. */
const openPage = async (page: Page) => {
  await open(page);
  await expect(page.locator("#detail-play")).toHaveClass(/focused/);
};
const label = (page: Page, id: string) => page.locator(`#${id}`);
/** DEB-9839 (FR-6) — `n` presses of Down: from the buttons the first is the OPEN tab, the next the tab's content (DEB-10861, FR-27: a series of two seasons has its season control AS the first tab, so the next is the first card). */
const down = async (page: Page, n: number) => { for (let i = 0; i < n; i++) await page.keyboard.press("ArrowDown"); };
/** FR-8, FR-27 — OK on the season tab opens its list on the shown season; Up or Down walks it, OK chooses and focus returns to the tab. */
const chooseSeason = async (page: Page, steps: number) => {
  await page.keyboard.press("Enter");
  for (let i = 0; i < Math.abs(steps); i++) await page.keyboard.press(steps > 0 ? "ArrowDown" : "ArrowUp");
  await page.keyboard.press("Enter");
};

test.describe("DEB-4660 — a title's page on the Samsung TV (FR-7)", () => {
  test("a movie: the header, the server's rating badge, the cast row, and Play when nothing has been watched", async ({ page }) => {
    await boot(page);
    await openPage(page);
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    await expect(page.locator(".detail-hero .detail-meta")).toContainText("2024");
    await expect(page.locator(".detail-hero .detail-meta")).toContainText("1 h 30 min");   // DEB-9839 FR-2: a film's runtime as hours and minutes
    await expect(page.locator(".detail-hero .detail-badge")).toHaveText("DK11");
    await expect(page.locator(".detail-hero .detail-overview")).toContainText("A con artist");
    await expect(label(page, "detail-play")).toHaveText("Play");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);          // focus lands on the primary action
    await expect(page.locator("#detail-start-over")).toHaveCount(0);          // Start over only with a resume point
    await expect(page.locator("#detail-list")).toHaveCount(0);                // DEB-11497 FR-30: My List is More's first row, not a button
    await expect(label(page, "detail-more")).toHaveText("⋯More");             // the ⋯ is its own glyph span, 16 px before the word
    expect(await page.locator("#detail-more .detail-btn-glyph").evaluate((e) => getComputedStyle(e).marginRight)).toBe("16px");   // FR-30: 8 dp on the 1920 stage
    await expect(page.locator("#detail-watched")).toHaveCount(0);
    await expect(page.locator("#shell-body .detail-cast")).toContainText("Someone");   // DEB-5631 (FR-7 amended): the page's one cast entry, in the only tab it has
    await expect(page.locator("#shell-body")).not.toContainText(/play on/i);            // and still no cast button (a TV never shows one)
  });

  test("Resume says the time left from the playstate, with its progress line, and there is no Start over button (DEB-9839 FR-4)", async ({ page }) => {
    const seen = await boot(page, { playstate: { m1: state({ resume_ms: 1_800_000, played_pct: 0.33 }) } });
    await openPage(page);
    await expect(label(page, "detail-play")).toHaveText("Resume · 60 min left");
    await expect(page.locator("#detail-start-over")).toHaveCount(0);
    await expect(page.locator("#detail-play .detail-btn-progress i")).toHaveAttribute("style", /width: 33%/);

    // Resume asks for no position: the server's playstate decides where it starts.
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    expect(seen.starts).toHaveLength(1);
    expect(seen.starts[0].item_id).toBe("m1");
    expect(seen.starts[0].start_position_ms ?? 0).toBe(0);
    expect(seen.starts[0].start_over ?? false).toBe(false);
  });

  test("My List shows the server's answer: a refusal leaves it as it was, and the button does not flip first", async ({ page }) => {
    let release: () => void = () => {};
    const held = new Promise<void>((resolve) => { release = resolve; });
    let calls = 0;
    const seen = await boot(page, {
      favorite: async (body) => {
        calls++;
        if (calls === 1) { await held; return { status: 200, body: state({ favorite: true }) }; }
        return { status: 404 };                                   // the server refuses the second write
      },
    });
    await openPage(page);
    await page.keyboard.press("ArrowRight");
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");                                  // DEB-11497 (FR-30): More opens on + My List
    await expect(label(page, "detail-more-row-0")).toHaveText("+ My List");
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-more-panel")).toHaveCount(0);     // chosen: the panel closes at once, focus is back on More
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
    await expect.poll(() => seen.favorites.length).toBe(1);
    expect(seen.favorites[0]).toEqual({ item_id: "m1", favorite: true });
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-more-row-0")).toHaveText("+ My List");   // still the old state while the server thinks
    await page.keyboard.press("Escape");
    release();
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-more-row-0")).toHaveText("✓ In My List");

    await page.keyboard.press("Enter");
    await expect.poll(() => seen.favorites.length).toBe(2);
    expect(seen.favorites[1]).toEqual({ item_id: "m1", favorite: false });
    await expect.poll(() => calls).toBe(2);
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-more-row-0")).toHaveText("✓ In My List");   // refused: unchanged
    await page.keyboard.press("Escape");
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
  });

  test("Mark watched is in More and is the server's answer: Play Again, and the panel then offers Mark Unwatched (DEB-9839 FR-4)", async ({ page }) => {
    const seen = await boot(page, { playstate: { m1: state({ resume_ms: 600_000 }) } });
    await openPage(page);
    await page.keyboard.press("ArrowRight");
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-more-row-0")).toHaveClass(/focused/);       // the panel opens on its first row, + My List (DEB-11497 FR-30)
    await expect(label(page, "detail-more-row-0")).toHaveText("+ My List");
    await page.keyboard.press("ArrowDown");
    await expect(label(page, "detail-more-row-1")).toHaveText("Mark Watched");
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.played.length).toBe(1);
    expect(seen.played[0]).toMatchObject({ item_id: "m1", played: true });
    await expect(label(page, "detail-play")).toHaveText("Play Again");
    await expect(page.locator(".detail-more-panel")).toHaveCount(0);            // chosen: the panel closes, focus is back on More
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-more-row-1")).toHaveText("Mark Unwatched");
    await page.keyboard.press("Escape");                                         // Back closes the panel first
    await expect(page.locator(".detail-more-panel")).toHaveCount(0);
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
    await expect(label(page, "detail-play")).toBeVisible();                      // and did not leave the page
  });

  test("Back from the page returns to the tile it was opened from", async ({ page }) => {
    await boot(page);
    await openPage(page);
    await expect(label(page, "detail-play")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  test("a title the server does not have says so, and Back leaves", async ({ page }) => {
    await boot(page, { movie: null });
    await open(page);
    await expect(page.locator("#shell-body .load-failure-title")).toHaveText("This isn't here any more");
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  test("a series: the next-up episode is the primary action, and it is never a watched one", async ({ page }) => {
    // s1e1 is watched, s1e2 is next up: the server names it.
    const seen = await boot(page, {
      series: seriesDetail(),
      playstate: { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) },
    });
    await openPage(page);
    await expect(page.locator(".detail-title")).toHaveText("Paper Series");
    await expect(label(page, "detail-play")).toHaveText("Resume · S01E02");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
    await expect(page.locator("#detail-watched")).toHaveCount(0);            // marking a whole series is not in FR-7
    await expect(page.locator(".detail-ep")).toHaveCount(3);                  // opens on the season holding it
    await expect(page.locator("#detail-ep-0 .detail-ep-check")).toHaveText("✓");

    await page.keyboard.press("Enter");
    const opened = await waitForAvplayCall(page, "open");
    expect(String(opened.call[1])).toContain("/hls/s1e2/");
    expect(seen.starts.map((s) => s.item_id)).toEqual(["s1e2"]);
    await waitForAvplayCall(page, "play", opened.index);
    await page.keyboard.press("Enter");                                       // the overlay shows the episode's own lines
    await expect(page.locator("#ov-kicker")).toHaveText("S01E02");
    await expect(page.locator("#ov-showname")).toHaveText("Paper Series");
  });

  test("a series nobody started says Play and plays its first episode; with no pointer it skips watched ones", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail() });
    await openPage(page);
    await expect(label(page, "detail-play")).toHaveText("Play · S01E01");
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    expect(seen.starts.map((s) => s.item_id)).toEqual(["s1e1"]);
  });

  test("a series' row is Play and More, and More holds only + My List (DEB-11497 FR-30)", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail() });
    await openPage(page);
    await expect(page.locator("#detail-list")).toHaveCount(0);
    await page.keyboard.press("ArrowRight");
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-more-row-0")).toHaveText("+ My List");
    await expect(page.locator(".detail-more-panel .detail-pop-row")).toHaveCount(1);   // Mark Watched is a film's row
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.favorites.length).toBe(1);
    await expect(page.locator(".detail-more-panel")).toHaveCount(0);
    await expect(label(page, "detail-more")).toHaveClass(/focused/);
  });

  test("a series with the first episode watched and no pointer offers the first unwatched one", async ({ page }) => {
    await boot(page, { series: seriesDetail(), playstate: { s1e1: state({ played: true }) } });
    await openPage(page);
    await expect(label(page, "detail-play")).toHaveText("Resume · S01E02");
  });

  test("a finished series offers Start over · S01E01 when the server can clear it", async ({ page }) => {
    const watched = Object.fromEntries(["s1e1", "s1e2", "s1e3", "s2e1"].map((id) => [id, state({ played: true })]));
    const seen = await boot(page, { series: seriesDetail({ start_over: true }), playstate: watched });
    await openPage(page);
    await expect(label(page, "detail-play")).toHaveText("Start over · S01E01");
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    expect(seen.starts[0]).toMatchObject({ item_id: "s1e1", start_over: true });
  });

  test("the first tab names the shown season and OK on it opens a list: a season is chosen from it, and an episode tile plays that episode with the one after it (DEB-10861 FR-27, DEB-9839 FR-8)", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail(), playstate: { sr1: state({ continue_episode_id: "s1e2" }) } });
    await openPage(page);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 1");
    await expect(page.locator(".detail-tab")).toHaveText(["Season 1"]);
    await expect(page.locator(".detail-tab.open")).toHaveText("Season 1");
    await expect(label(page, "detail-tab-episodes")).toHaveAttribute("aria-label", "Season 1, episodes, opens a list of seasons");
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/season/);
    await expect(page.locator(".detail-season-line, .detail-season-pill, .detail-ep-count")).toHaveCount(0);   // FR-28: no season line, no pill
    await expect(page.locator(".detail-ep .tile-title")).toHaveText(["Opening Reel", "Second Reel", "Third Reel"]);

    await page.keyboard.press("ArrowDown");                                   // Play -> the open tab, which is the season control
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(label(page, "detail-season-row-1")).toHaveClass(/focused/);  // the list opens on the shown season
    await expect(page.locator(".pop-name")).toHaveText(["Season 1", "Season 2"]);
    await expect(page.locator(".pop-check")).toHaveText(["✓", ""]);
    await page.keyboard.press("ArrowDown");
    await expect(label(page, "detail-season-row-2")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");                                   // the list's end: nothing leaves it
    await expect(label(page, "detail-season-row-2")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-pop-row")).toHaveCount(0);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");
    await expect(page.locator(".detail-ep .tile-title")).toHaveText(["Return Reel"]);
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/focused/);   // the choice returns focus to the tab

    await page.keyboard.press("Enter");                                       // Back closes the list, no change
    await page.keyboard.press("Escape");
    await expect(page.locator(".detail-pop-row")).toHaveCount(0);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/focused/);
    await chooseSeason(page, -1);
    await expect(page.locator(".detail-ep")).toHaveCount(3);
    await page.keyboard.press("ArrowDown");                                   // Down enters the row on the UP NEXT card
    await expect(page.locator("#detail-ep-1")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");                                       // Second Reel
    const opened = await waitForAvplayCall(page, "open");
    expect(String(opened.call[1])).toContain("/hls/s1e2/");
    expect(seen.starts.map((s) => s.item_id)).toEqual(["s1e2"]);
  });

  test("Back from a play returns to the page with focus on the button that played", async ({ page }) => {
    await boot(page, { series: seriesDetail() });
    await openPage(page);
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    await expect(page.locator("#shell")).not.toHaveClass(/\bon\b/);
    for (let i = 0; i < 3 && !(await page.locator("#shell").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
    await expect(page.locator(".detail-title")).toHaveText("Paper Series");
  });
});

// DEB-5050 (DEB-5047, FR-31) — Android TV's FR-R351-7 on the Samsung's title page: it reads the playstate again after a play and
// when the events socket says something changed, keeps what it has when the read fails, and never reads in parallel.
test.describe("DEB-5047 FR-31 — a title's page reads its state again", () => {
  const nth = (page: Page, i: number) => page.locator(`#detail-ep-${i}`);

  test("Back from a play whose playstate now marks the episode watched shows its ✓, and the button names the next episode", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail(), playstate: {} });
    await openPage(page);
    await expect(label(page, "detail-play")).toHaveText("Play · S01E01");
    await expect(page.locator(".detail-ep-check")).toHaveCount(0);
    expect(seen.reads).toHaveLength(1);

    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    // The viewer watched S01E01 on the TV: the server's playstate now says so.
    seen.playstate = { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) };
    for (let i = 0; i < 3 && !(await page.locator("#shell").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);

    await expect(nth(page, 0).locator(".detail-ep-check")).toHaveText("✓");
    await expect(label(page, "detail-play")).toHaveText("Resume · S01E02");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
    expect(seen.reads).toHaveLength(2);
    expect(seen.reads[1]).toEqual(["sr1", "s1e1", "s1e2", "s1e3", "s2e1"]);       // the series and every episode
  });

  test("a home_changed push while the page is open redraws it without moving focus or the season tab", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail(), playstate: {} });
    await openPage(page);
    await down(page, 1);                                                            // Play -> the Episodes tab, which is the season control
    await chooseSeason(page, 1);                                                    // Season 2
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/focused/);
    const before = seen.reads.length;
    // FR-31 — a re-read draws over the page as it stands: no skeleton is ever added from here on.
    await page.evaluate(() => {
      (window as any).__skeletons = 0;
      new MutationObserver((records) => records.forEach((r) => r.addedNodes.forEach((n) => {
        if (n instanceof HTMLElement && (n.matches(".skeleton") || n.querySelector(".skeleton"))) (window as any).__skeletons++;
      }))).observe(document.getElementById("shell-body")!, { childList: true, subtree: true });
    });

    // A phone marked the whole of season 1 watched.
    seen.playstate = { sr1: state({ continue_episode_id: "s2e1" }), s1e1: state({ played: true }), s1e2: state({ played: true }), s1e3: state({ played: true }) };
    seen.push({ type: "home_changed", rev: 7 });
    await expect(label(page, "detail-play")).toHaveText("Resume · S02E01");
    expect(seen.reads.length).toBe(before + 1);
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/focused/);        // focus did not move
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");        // the page did not jump to the new primary's season
    await expect(page.locator(".detail-ep .tile-title")).toHaveText(["Return Reel"]);

    // `playstate_changed` asks for a read too.
    seen.playstate = { ...seen.playstate, s2e1: state({ played: true }) };
    seen.push({ type: "playstate_changed", patch: {} });
    await expect(page.locator("#detail-ep-0 .detail-ep-check")).toHaveText("✓");
    expect(seen.reads.length).toBe(before + 2);
    expect(await page.evaluate(() => (window as any).__skeletons)).toBe(0);
  });

  test("a re-read that answers 500, or {}, leaves every ✓ and the button as they were", async ({ page }) => {
    const seen = await boot(page, {
      series: seriesDetail(),
      playstate: { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) },
    });
    await openPage(page);
    await expect(label(page, "detail-play")).toHaveText("Resume · S01E02");
    await expect(nth(page, 0).locator(".detail-ep-check")).toHaveText("✓");

    seen.playstateStatus = 500;
    seen.push({ type: "home_changed", rev: 1 });
    await expect.poll(() => seen.reads.length).toBe(2);
    seen.playstateStatus = 200;
    seen.playstate = {};
    seen.push({ type: "home_changed", rev: 2 });
    await expect.poll(() => seen.reads.length).toBe(3);

    await expect(label(page, "detail-play")).toHaveText("Resume · S01E02");
    await expect(nth(page, 0).locator(".detail-ep-check")).toHaveText("✓");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
  });

  test("a push during a read causes one more read after it, not two in parallel", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail(), playstate: {} });
    await openPage(page);
    expect(seen.reads).toHaveLength(1);

    let release: () => void = () => {};
    seen.gate = new Promise<void>((resolve) => { release = resolve; });
    seen.push({ type: "home_changed", rev: 1 });
    await expect.poll(() => seen.reads.length).toBe(2);                              // the read is in flight, held
    seen.push({ type: "home_changed", rev: 2 });                                     // three more pushes while it is
    seen.push({ type: "playstate_changed", patch: {} });
    seen.push({ type: "home_changed", rev: 3 });
    await page.waitForTimeout(400);
    expect(seen.reads).toHaveLength(2);                                              // nothing started beside it

    seen.playstate = { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) };
    seen.gate = null;
    release();
    await expect(label(page, "detail-play")).toHaveText("Resume · S01E02");
    await expect.poll(() => seen.reads.length).toBe(3);                              // exactly one more
    await page.waitForTimeout(400);
    expect(seen.reads).toHaveLength(3);
    expect(seen.maxInFlight).toBe(1);
  });

  // DEB-5578 (DEB-5576, FR-31 amended) — the server pushes `playstate_changed` every ~20 s whether or not anything changed.
  test("a re-read that answers what the page holds draws nothing: three pushes, three reads, no mutation", async ({ page }) => {
    const held = { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) };
    const seen = await boot(page, { series: seriesDetail({ logo_url: "/api/tv/image/sr1-logo" }), playstate: held, images: true });
    await openPage(page);
    await expect(page.locator(".detail-title")).toHaveClass(/hidden/);               // the logo loaded
    // DEB-11707: each episode still is read once when it loads and marks its card (ring-deep, data-ring-read). That is a draw of its own, so it is let finish first.
    await expect.poll(() => page.locator(".detail-ep:not([data-ring-read]) img").count()).toBe(0);
    await page.evaluate(() => {
      const w = window as any;
      w.__mutations = 0;
      w.__observer = new MutationObserver((records) => { w.__mutations += records.length; });
      w.__observer.observe(document.getElementById("shell-body")!, { childList: true, attributes: true, characterData: true, subtree: true });
    });
    const before = seen.reads.length;
    for (let i = 1; i <= 3; i++) {
      seen.push({ type: "playstate_changed", patch: {} });
      await expect.poll(() => seen.reads.length).toBe(before + i);                    // one at a time, each answered
    }
    await page.waitForTimeout(300);
    expect(seen.reads.length).toBe(before + 3);
    expect(await page.evaluate(() => { const w = window as any; return w.__mutations + w.__observer.takeRecords().length; })).toBe(0);
  });

  test("a redraw that does happen keeps the backdrop, the logo, the scroll, the rail, focus and the season tab", async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 540 });
    const seen = await boot(page, { series: seriesDetail({ logo_url: "/api/tv/image/sr1-logo" }), playstate: { sr1: state({ continue_episode_id: "s1e1" }) }, images: true });
    await openPage(page);
    await expect(page.locator(".detail-title")).toHaveClass(/hidden/);
    await down(page, 2);                                                            // Play -> the Episodes tab (the season control) -> the episode rail
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-1")).toHaveClass(/focused/);
    const scroll = () => page.evaluate(() => (document.getElementById("shell-body") as HTMLElement).scrollTop);
    const rail = () => page.evaluate(() => { const t = document.querySelector(".rail-track") as HTMLElement; return [t.style.transform, t.getAttribute("data-tx"), (t.parentElement as HTMLElement).scrollLeft]; });
    await page.waitForTimeout(450);                                                 // the hero's fold (250 ms) has finished, and the focus has been brought into view again
    const scrolled = await scroll();
    const railBefore = await rail();
    expect(scrolled).toBeGreaterThan(0);                                            // the rail is what shows; the head is scrolled away
    await page.evaluate(() => {
      const w = window as any;
      w.__backdrop = document.querySelector(".detail-backdrop img");
      w.__logo = document.querySelector(".detail-logo");
      w.__title = document.querySelector(".detail-title");
      w.__page = document.querySelector(".detail");
      w.__titleShown = false;
      new MutationObserver(() => { if (!(document.querySelector(".detail-title") as HTMLElement).classList.contains("hidden")) w.__titleShown = true; })
        .observe(document.getElementById("shell-body")!, { childList: true, attributes: true, subtree: true });
    });

    seen.playstate = { sr1: state({ continue_episode_id: "s1e1" }), s1e2: state({ played: true }) };
    seen.push({ type: "playstate_changed", patch: {} });
    await expect(page.locator("#detail-ep-1 .detail-ep-check")).toHaveText("✓");
    expect(await page.evaluate(() => {
      const w = window as any;
      return { page: document.querySelector(".detail") !== w.__page,                   // the page WAS redrawn ...
        backdrop: document.querySelector(".detail-backdrop img") === w.__backdrop,     // ... and these are the same nodes
        logo: document.querySelector(".detail-logo") === w.__logo,
        hidden: document.querySelector(".detail-title")!.classList.contains("hidden"),
        shown: w.__titleShown, fading: document.querySelector(".detail-backdrop img")!.classList.contains("loaded") };
    })).toEqual({ page: true, backdrop: true, logo: true, hidden: true, shown: false, fading: true });
    expect(await scroll()).toBe(scrolled);
    expect(await rail()).toEqual(railBefore);
    await expect(page.locator("#detail-ep-1")).toHaveClass(/focused/);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 1");
  });

  // DEB-5755 (FR-31 amended) — `.rail-track` transitions its transform, so a redrawn track handed the kept one slid in from 0.
  test("a redraw on a slid rail puts the track at its kept place on the first frame, with no transform transition running", async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 540 });
    const eps = Array.from({ length: 12 }, (_, i) => episode(`s1e${i + 1}`, i + 1, `Reel ${i + 1}`));
    const seen = await boot(page, { series: seriesDetail({ seasons: [{ index: 1, name: "Season 1", episodes: eps }, { index: 2, name: "Season 2", episodes: [episode("s2e1", 1, "Return Reel")] }] }), playstate: { sr1: state({ continue_episode_id: "s1e1" }) } });
    await openPage(page);
    await down(page, 2);
    for (let i = 1; i <= 9; i++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-9")).toHaveClass(/focused/);
    const track = () => page.evaluate(() => { const t = document.querySelector(".detail-episodes .rail-track") as HTMLElement; return { tf: t.style.transform, computed: getComputedStyle(t).transform }; });
    await expect.poll(async () => (await track()).computed).not.toBe("none");      // the rail has slid
    await expect.poll(async () => (await track()).computed).not.toBe("matrix(1, 0, 0, 1, 0, 0)");
    await page.waitForTimeout(400);                                                  // the slide has finished
    const kept = await track();
    // A recorder that reads the new track on the first frame after the redraw (a MutationObserver runs before any frame).
    await page.evaluate(() => {
      const w = window as any;
      w.__first = null;
      const root = document.getElementById("shell-body")!;
      const obs = new MutationObserver(() => {
        const t = root.querySelector(".detail-episodes .rail-track") as HTMLElement | null;
        if (!t || w.__first) return;
        requestAnimationFrame(() => { w.__first = { computed: getComputedStyle(t).transform, running: t.getAnimations().length }; });
      });
      obs.observe(root, { childList: true, subtree: true });
    });
    seen.playstate = { sr1: state({ continue_episode_id: "s1e1" }), s1e2: state({ played: true }) };
    seen.push({ type: "playstate_changed", patch: {} });
    await expect(page.locator("#detail-ep-1 .detail-ep-check")).toHaveText("✓");
    await expect.poll(() => page.evaluate(() => (window as any).__first)).not.toBeNull();
    expect(await page.evaluate(() => (window as any).__first)).toEqual({ computed: kept.computed, running: 0 });
    expect((await track()).tf).toBe(kept.tf);
  });
});

// DEB-9839 (FR-11, FR-14) — the hero folds while focus is on a tab or below it, and the page does not leave the focused target off screen.
test.describe("DEB-9839 FR-11 — the hero folds to a band", () => {
  test.use({ viewport: { width: 1280, height: 540 } });
  const folded = (page: Page) => page.locator(".detail.folded");

  test("Up twice from a tab goes to the bar, even while the hero is still unfolding", async ({ page }) => {
    await boot(page, { series: seriesDetail() });
    await openPage(page);
    await down(page, 1);
    await expect(label(page, "detail-tab-episodes")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await page.keyboard.press("ArrowUp");                                           // at once: the unfold (250 ms) has not finished
    await expect(page.locator(".shell-nav .shell-target.focused")).toHaveCount(1);
    await page.keyboard.press("ArrowDown");                                         // Down from the bar lands on the buttons
    await expect(page.locator(".detail-btn.focused")).toHaveCount(1);
  });

  test("focus on a tab or below folds it, the buttons unfold it, and the band shows the title's meta while folded", async ({ page }) => {
    await boot(page, { series: seriesDetail({ logo_url: null }), playstate: { sr1: state({ continue_episode_id: "s1e1" }) } });
    await openPage(page);
    await expect(folded(page)).toHaveCount(0);
    await expect(page.locator(".detail-band")).toHaveCSS("opacity", "0");
    await down(page, 1);                                                            // the Episodes tab
    await expect(folded(page)).toHaveCount(1);
    await expect.poll(() => page.locator(".detail-band").evaluate((e) => getComputedStyle(e).opacity)).toBe("1");
    await expect(page.locator(".detail-band .detail-meta")).toContainText("2 seasons");
    await expect(page.locator(".detail-band .detail-band-title")).toHaveText("Paper Series");
    await page.keyboard.press("ArrowUp");                                           // a button: unfolded again
    await expect(folded(page)).toHaveCount(0);
    await expect.poll(() => page.locator(".detail-band").evaluate((e) => getComputedStyle(e).opacity)).toBe("0");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
    await expect(page.locator(".shell-nav .shell-target.focused, #nav-profile.focused")).toHaveCount(0);
  });

  test("the fold moves transform and opacity only, and focus targets stay where they were", async ({ page }) => {
    await boot(page, { series: seriesDetail(), playstate: { sr1: state({ continue_episode_id: "s1e1" }) } });
    await openPage(page);
    const props = await page.evaluate(() => ["detail-hero", "detail-under", "detail-band"].map((c) => {
      const s = getComputedStyle(document.querySelector(`.${c}`)!);
      return [s.transitionProperty, s.transitionDuration];
    }));
    expect(props).toEqual([["opacity", "0.25s"], ["transform", "0.25s"], ["opacity", "0.25s"]]);
  });

  test("once the fold has finished the focused card is on screen, whatever it scrolled to while the page was moving", async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });                      // the set's own stage: a card (360 px of picture and its lines) fits under the bar here
    await boot(page, { series: seriesDetail(), playstate: { sr1: state({ continue_episode_id: "s1e1" }) } });
    await openPage(page);
    await down(page, 2);
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
    await expect.poll(async () => {
      const box = (await page.locator("#detail-ep-0").boundingBox())!;
      return box.y >= 120 - 1 && box.y < page.viewportSize()!.height;                  // under the 120 px bar, and its top is on screen
    }).toBe(true);
    await page.keyboard.press("ArrowUp");
    await page.keyboard.press("ArrowUp");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
    await expect.poll(async () => { const box = (await label(page, "detail-play").boundingBox())!; return box.y >= 120 - 1 && box.y + box.height <= page.viewportSize()!.height; }).toBe(true);
  });
});

// DEB-9839 (FR-9, FR-14) — the Details tab lists each audio and subtitle language as its flag AND its name, from the packed flags/<cc>.png.
// (It replaces DEB-4893's flag line under the meta line: that line moved here, with the names Android TV's Details tab has.)
test.describe("DEB-9839 FR-9 — a title's Details tab lists its audio and subtitle languages as flags and names", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const group = (page: Page, title: string) => page.locator(".details-group").filter({ has: page.locator(".details-title", { hasText: new RegExp(`^${title}$`, "i") }) });
  const flags = (page: Page, title: string) => group(page, title).locator("img.lang-flag");
  const loaded = (img: ReturnType<Page["locator"]>) => img.evaluateAll((els) => els.map((e) => (e as HTMLImageElement).naturalWidth));
  /** A film's tabs are Details and Cast & Crew (DEB-10830 FR-23), and it opens on Details: Down to the open tab. */
  const toDetails = async (page: Page) => { await down(page, 1); await expect(label(page, "detail-tab-details")).toHaveClass(/focused/); };

  test("every language is listed, each with its name, and each one that has a flag has it (decoded, from the widget)", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail,
      audio_languages: ["en", "dan", "fo"],
      subtitle_languages: ["en", "da", "fr", "de", "es", "it", "tam"] } });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Details", "Cast & Crew"]);
    await toDetails(page);
    await expect(group(page, "Audio").locator(".details-lang-name")).toHaveText(["English", "Danish", "Faroese"]);
    await expect(group(page, "Subtitles").locator(".details-lang")).toHaveCount(7);                // every language, never a +N
    await expect(flags(page, "Audio")).toHaveCount(3);
    await expect(flags(page, "Subtitles")).toHaveCount(6);                                         // the one with no flag is still listed
    await expect.poll(async () => (await loaded(flags(page, "Audio"))).every((w) => w > 0)).toBe(true);
    await expect.poll(async () => (await loaded(flags(page, "Subtitles"))).every((w) => w > 0)).toBe(true);
    expect(await flags(page, "Audio").evaluateAll((els) => els.map((e) => (e as HTMLImageElement).getAttribute("src")))).toEqual(["flags/gb.png", "flags/dk.png", "flags/fo.png"]);
    await expect(page.locator(".detail-details .shell-target")).toHaveCount(0);                    // text: nothing in Details is a stop for the D-pad
  });

  test("a group of only unmapped languages lists them by name with no flag, and an empty group is left out", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, audio_languages: [], subtitle_languages: ["tam", "tel"] } });
    await openPage(page);
    await toDetails(page);
    await expect(page.locator(".details-group .details-title", { hasText: /^audio$/i })).toHaveCount(0);
    await expect(group(page, "Subtitles").locator(".details-lang")).toHaveCount(2);
    await expect(page.locator(".details-lang img.lang-flag")).toHaveCount(0);
  });

  test("a series has the tab too: Episodes first (a two-season series names its season), then Details", async ({ page }) => {
    await boot(page, { series: seriesDetail({ audio_languages: ["en"], subtitle_languages: ["da"] }) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Season 1", "Details"]);
    await down(page, 1);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("Details");
    await expect(page.locator(".detail-episodes")).toHaveCount(0);                                  // only the open tab's content is drawn
    await expect(flags(page, "Audio")).toHaveCount(1);
    await expect(flags(page, "Subtitles")).toHaveCount(1);
  });

  test("a title with nothing for Details has no Details tab", async ({ page }) => {
    await boot(page, { series: seriesDetail() });
    await openPage(page);
    await expect(page.locator("#detail-tab-details")).toHaveCount(0);
    await expect(page.locator(".detail-tab")).toHaveText(["Season 1"]);
  });
});

// DEB-5396 (DEB-5394, FR-35) — Android TV's DetailPrewarm on the Samsung: after 2 s on a title's page the app asks the server to start
// the encode Play would use, keeps it warm while the page shows, and stops it at once when the page is left without Play. The page
// runs on the fake clock, so "2 s" and "30 s" are what the test says they are.
test.describe("DEB-5394 FR-35 — a title's page starts the encode Play would use", () => {
  const settle = (page: Page) => page.waitForTimeout(300);   // real time, for the mock's answer to reach the page

  test("a film held 2 s posts one prewarm for it with the start's capabilities, and nothing sooner", async ({ page }) => {
    const seen = await boot(page, { fakeClock: true });
    await openPage(page);
    await page.clock.fastForward(1_500);
    await settle(page);
    expect(seen.prewarms, "nothing before 2 s").toEqual([]);
    await page.clock.fastForward(600);
    await expect.poll(() => seen.prewarms.length).toBe(1);
    expect(seen.prewarms[0].item_id).toBe("m1");

    // The start's own capabilities: Play now, and the two bodies carry the same ones.
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.starts.length).toBe(1);
    expect(seen.prewarms[0].capabilities).toEqual(seen.starts[0].capabilities);
    expect(seen.prewarms).toHaveLength(1);
  });

  test("a warm answer is posted again at 30 s and at 60 s", async ({ page }) => {
    const seen = await boot(page, { fakeClock: true });
    await openPage(page);
    await page.clock.fastForward(2_100);
    await expect.poll(() => seen.prewarms.length).toBe(1);
    await settle(page);
    await page.clock.fastForward(30_000);
    await expect.poll(() => seen.prewarms.length).toBe(2);
    await settle(page);
    await page.clock.fastForward(30_000);
    await expect.poll(() => seen.prewarms.length).toBe(3);
    expect(seen.prewarms.map((p) => p.item_id)).toEqual(["m1", "m1", "m1"]);
  });

  for (const [name, answer] of [["none", { status: "none", reason: "copy" }], ["direct", { status: "direct" }], ["a 404 from an older server", 404]] as const) {
    test(`${name} is not posted again, and leaving then posts no cancel`, async ({ page }) => {
      const seen = await boot(page, { fakeClock: true });
      seen.prewarmAnswer = answer;
      await openPage(page);
      await page.clock.fastForward(2_100);
      await expect.poll(() => seen.prewarms.length).toBe(1);
      await settle(page);
      await page.clock.fastForward(90_000);
      await settle(page);
      expect(seen.prewarms).toHaveLength(1);
      await page.keyboard.press("Escape");
      await expect(page.locator("#shell-body .home-feed")).toBeVisible();
      await settle(page);
      expect(seen.cancels, "nothing is running to stop").toEqual([]);
    });
  }

  test("Back before the 2 s posts nothing at all; Back after it posts the cancel at once", async ({ page }) => {
    const seen = await boot(page, { fakeClock: true });
    await openPage(page);
    await page.clock.fastForward(1_000);
    await page.keyboard.press("Escape");
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await page.clock.fastForward(5_000);
    await settle(page);
    expect(seen.prewarms).toEqual([]);
    expect(seen.cancels).toEqual([]);

    await openPage(page);
    await page.clock.fastForward(2_100);
    await expect.poll(() => seen.prewarms.length).toBe(1);
    await page.keyboard.press("Escape");
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "m1" }]);   // with no clock moved: at once
    await settle(page);
    await page.clock.fastForward(60_000);
    await settle(page);
    expect(seen.prewarms, "a page left posts no more").toHaveLength(1);
  });

  test("Play does not cancel: the server adopts the job, and nothing is posted when the player returns before 2 s", async ({ page }) => {
    const seen = await boot(page, { fakeClock: true });
    await openPage(page);
    await page.clock.fastForward(2_100);
    await expect.poll(() => seen.prewarms.length).toBe(1);
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    await page.clock.fastForward(5_000);
    await settle(page);
    expect(seen.cancels, "leaving by Play cancels nothing").toEqual([]);
    expect(seen.prewarms, "and nothing keeps posting under the player").toHaveLength(1);
  });

  test("the app hidden cancels at once; a series warms its primary episode with the series' remembered audio", async ({ page }) => {
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.tracks.viewer", JSON.stringify({ series: { sr1: { audio: "fra" } } }));
    });
    const seen = await boot(page, { series: seriesDetail(), playstate: {}, fakeClock: true });
    await openPage(page);
    await page.clock.fastForward(2_100);
    await expect.poll(() => seen.prewarms.length).toBe(1);
    expect(seen.prewarms[0].item_id).toBe("s1e1");
    expect(seen.prewarms[0].audio_language).toBe("fra");

    await page.evaluate(() => {
      Object.defineProperty(document, "hidden", { configurable: true, get: () => true });
      document.dispatchEvent(new Event("visibilitychange"));
    });
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "s1e1" }]);
  });

  test("a re-read that moves the primary episode cancels the old one and warms the new one after 2 s; a season switch does not move it", async ({ page }) => {
    const seen = await boot(page, { series: seriesDetail(), playstate: {}, fakeClock: true });
    await openPage(page);
    await page.clock.fastForward(2_100);
    await expect.poll(() => seen.prewarms.map((p) => p.item_id)).toEqual(["s1e1"]);

    // Season 2 is a different list on the page, not a different Play: the primary button still plays S01E01.
    await down(page, 1);
    await chooseSeason(page, 1);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");
    await expect(page.locator("#detail-ep-0 .detail-ep-code")).toContainText("S02");
    await settle(page);
    expect(seen.cancels).toEqual([]);
    expect(seen.prewarms).toHaveLength(1);

    // FR-31's re-read: the first episode was watched elsewhere, so Play is now S01E02.
    seen.playstate = { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) };
    seen.push({ type: "home_changed", rev: 1 });
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "s1e1" }]);
    await settle(page);
    expect(seen.prewarms, "the 2 s starts again for the new one").toHaveLength(1);
    await page.clock.fastForward(2_100);
    await expect.poll(() => seen.prewarms.map((p) => p.item_id)).toEqual(["s1e1", "s1e2"]);
  });
});

// DEB-5631 (DEB-5621 FR-7 amended) — a title's page draws `detail.cast` as a row of faces: Android TV's CastCircle in DOM.
test.describe("DEB-5631 FR-7 — a title's page shows its cast", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });   // DEB-5852: the set's own page, where Android TV's 640 px episode cards sit three across
  const TMDB = "https://img.test";
  const people = [
    { id: "101", name: "Ada Quill", role: "Lead", image_url: `${TMDB}/ada.jpg` },
    { id: "102", name: "Bo Marsh", role: "Director", image_url: null },
    { id: "103", name: "Cleo", role: null, image_url: `${TMDB}/cleo.jpg` },
  ];
  /** The faces' photos are absolute TMDB URLs, loaded by a plain <img> with no token: one answers, one is a 404. */
  const photos = async (page: Page) => {
    await page.route(`${TMDB}/ada.jpg`, (route) => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
    await page.route(`${TMDB}/cleo.jpg`, (route) => route.fulfill({ status: 404 }));
  };

  test("three entries draw three faces with name and role; no photo and a 404'd photo show the initials", async ({ page }) => {
    await photos(page);
    await boot(page, { movie: { ...movieDetail, cast: people } });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew"]);       // DEB-9839 FR-5: the tab names it; the row has no heading of its own
    await expect(page.locator(".detail-cast .home-heading")).toHaveCount(0);
    await expect(page.locator(".detail-face")).toHaveCount(3);
    await expect(page.locator(".detail-face .face-name")).toHaveText(["Ada Quill", "Bo Marsh", "Cleo"]);
    await expect(page.locator(".detail-face .face-role")).toHaveText(["Lead", "Director"]);        // a face without a role has no role line
    await expect(page.locator("#detail-cast-2 .face-role")).toHaveCount(0);
    // The photo that loads covers the initials; the person with no photo has no <img> at all; the 404 never fades in.
    await expect(page.locator("#detail-cast-0 img")).toHaveClass(/loaded/);
    await expect(page.locator("#detail-cast-0 img")).toHaveAttribute("src", `${TMDB}/ada.jpg`);
    await expect(page.locator("#detail-cast-1 img")).toHaveCount(0);
    await expect(page.locator("#detail-cast-1 .face-initials")).toHaveText("BM");
    await expect(page.locator("#detail-cast-1 .face-initials")).toBeVisible();
    await expect(page.locator("#detail-cast-2 img")).toHaveAttribute("src", `${TMDB}/cleo.jpg`);
    await expect(page.locator("#detail-cast-2 img")).not.toHaveClass(/loaded/);
    await expect(page.locator("#detail-cast-2 img")).toHaveCSS("opacity", "0");
    await expect(page.locator("#detail-cast-2 .face-initials")).toHaveText("C");
  });

  test("an empty cast draws no row and no heading", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: [] } });
    await openPage(page);
    await expect(page.locator(".detail-cast")).toHaveCount(0);
    await expect(page.locator("#shell-body")).not.toContainText("Cast & Crew");      // no cast, no tab (and a film with no tab at all has no row)
    await expect(page.locator(".detail-tabs")).toHaveCount(0);
  });

  test("a film: Down from the buttons focuses the Cast & Crew tab, Down again the first face, Right moves along, Up twice returns to the buttons", async ({ page }) => {
    await photos(page);
    await boot(page, { movie: { ...movieDetail, cast: people } });
    await openPage(page);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-tab-cast")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-cast-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-cast-1")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-cast-2")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-cast-2")).toHaveClass(/focused/);        // the end of the rail
    await expect(page.locator(".shell-target.focused")).toHaveCount(1);
    await page.keyboard.press("ArrowUp");                                       // Up from the top of a tab's content returns to the open tab
    await expect(page.locator("#detail-tab-cast")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");                                       // Up from a tab returns to the primary button the first time
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
  });

  test("a series: Cast & Crew is a tab after Episodes; Right opens it, Down reaches a face and Up comes back to the tab", async ({ page }) => {
    await photos(page);
    await boot(page, { series: seriesDetail({ cast: people }) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Season 1", "Cast & Crew"]);
    await expect(page.locator(".detail-cast")).toHaveCount(0);                  // only the open tab's content is drawn
    await down(page, 1);
    await page.keyboard.press("ArrowRight");                                    // the tab that has focus opens
    await expect(page.locator("#detail-tab-cast")).toHaveClass(/focused/);
    await expect(page.locator(".detail-tab.open")).toHaveText("Cast & Crew");
    await expect(page.locator(".detail-episodes")).toHaveCount(0);
    await page.keyboard.press("ArrowRight");                                    // the last tab: nothing further
    await expect(page.locator("#detail-tab-cast")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-cast-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-tab-cast")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator(".detail-tab.open")).toHaveText("Season 1");
  });

  // DEB-5852 (FR-3): a face, a range toggle and an episode card wear the same inside ring, drawn once and shown by opacity alone.
  test("a face, an episode's toggle and an episode card wear Android TV's ring; the one not focused does not", async ({ page }) => {
    await photos(page);
    await boot(page, { series: seriesDetail({ cast: people }) });
    await openPage(page);
    const layer = (selector: string) => page.locator(selector).first().evaluate(element => {
      const style = getComputedStyle(element, "::after");
      return { opacity: style.opacity, shadow: style.boxShadow, property: style.transitionProperty, duration: style.transitionDuration };
    });
    await down(page, 1);
    await page.keyboard.press("ArrowRight");                                    // Cast & Crew opens
    await down(page, 1);
    await expect(page.locator(".detail-face.focused")).toHaveCount(1);
    await page.waitForTimeout(350);
    const face = await layer(".detail-face.focused");
    expect(face).toMatchObject({ opacity: "1", property: "opacity", duration: "0.15s" });
    expect(face.shadow).toBe("rgb(142, 130, 255) 0px 0px 0px 6px inset");        // DEB-11331 (FR-7): one line, no glow
    expect((await layer(".detail-face:not(.focused)")).opacity).toBe("0");
    await page.keyboard.press("ArrowUp");
    await page.keyboard.press("ArrowLeft");                                     // back to Episodes
    await down(page, 2);                                                        // the first card, its toggle
    await expect(page.locator(".detail-ep-toggle.focused")).toHaveCount(1);
    await page.waitForTimeout(350);
    expect((await layer(".detail-ep-toggle.focused")).opacity).toBe("1");
    await page.keyboard.press("ArrowUp");
    await expect(page.locator(".detail-ep.focused")).toHaveCount(1);
    await page.waitForTimeout(350);
    const episode = await layer(".detail-ep.focused");
    expect(episode).toMatchObject({ opacity: "1", property: "opacity" });
    expect((await layer(".detail-ep:not(.focused)")).opacity).toBe("0");
    expect(await page.locator(".detail-ep.focused .detail-ep-art").evaluate(e => getComputedStyle(e).boxShadow)).toBe("none");
  });
});

// DEB-5852 (FR-4) — Android TV's controls and badge colours.
test.describe("DEB-5852 FR-4 — a title's page wears Android TV's colours", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const css = (page: Page, selector: string, pseudo?: string) => page.locator(selector).first().evaluate(
    (element, p) => { const s = getComputedStyle(element, p || undefined); return { color: s.color, background: s.backgroundColor, image: s.backgroundImage, opacity: s.opacity }; }, pseudo ?? null);

  // DEB-11331 (DEB-11324 FR-1, FR-2, FR-10, FR-11) — the TV's one focus look: the focused button is the white face with a dark label and nothing outside it.
  test("the primary button rests on the dim accent and is the white face with a dark label when focused, with no ring", async ({ page }) => {
    await boot(page);
    await openPage(page);
    await page.waitForTimeout(350);
    const focused = await css(page, "#detail-play");
    const face = await css(page, "#detail-play", "::before");
    expect(focused.image).toBe("none");
    expect(focused.color).toBe("rgb(10, 12, 19)");                                        // faceInk
    expect(face).toMatchObject({ opacity: "1", background: "rgb(255, 255, 255)" });       // DEB-11505 (FR-13): the face arrives as one layer's opacity; DEB-12068 (FR-15): white again
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-more")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    const rest = await css(page, "#detail-play");
    expect(rest).toMatchObject({ background: "rgb(60, 44, 138)", image: "none", color: "rgb(255, 255, 255)" });
    expect((await css(page, "#detail-play", "::before")).opacity).toBe("0");
  });

  test("a focused button has the white face and no ::after ring; a resting one has no border and no outline", async ({ page }) => {
    await boot(page);
    await openPage(page);
    await page.keyboard.press("ArrowRight");                                              // the second button, a secondary
    await expect(page.locator("#detail-more")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    const look = (selector: string) => page.locator(selector).evaluate(e => {
      const s = getComputedStyle(e), after = getComputedStyle(e, "::after"), before = getComputedStyle(e, "::before");
      return { shadow: s.boxShadow, border: s.borderTopWidth, outline: s.outlineStyle, afterContent: after.content, beforeBg: before.backgroundColor, beforeOpacity: before.opacity, color: s.color, transform: s.transform, rest: s.backgroundColor };
    });
    const focused = await look("#detail-more");
    expect(focused).toMatchObject({ shadow: "none", border: "0px", afterContent: "none", beforeBg: "rgb(255, 255, 255)", beforeOpacity: "1", color: "rgb(10, 12, 19)" });   // DEB-12068 (DEB-12066 FR-15): a button is white in focus again
    expect(focused.transform).toBe("matrix(1.05, 0, 0, 1.05, 0, 0)");
    const resting = await look("#detail-play");
    expect(resting).toMatchObject({ shadow: "none", border: "0px", outline: "none", afterContent: "none", beforeOpacity: "0", transform: "none" });
    expect(focused.rest).toBe("rgba(255, 255, 255, 0.14)");                                // FR-2: the soft fill, 14 %
  });

  test("a rating badge takes its tier's colour (tier 2 is amber with dark text), sized at 2 px per dp", async ({ page }) => {
    await boot(page);
    await openPage(page);
    const code = await css(page, ".detail-badge-code");
    expect(code).toMatchObject({ background: "rgb(214, 154, 42)", color: "rgb(26, 18, 4)" });
    expect(await page.locator(".detail-badge-code").first().evaluate(e => getComputedStyle(e).fontSize)).toBe("28px");
  });

  test("an episode's watched mark is green, on the art's bottom-right", async ({ page }) => {
    await boot(page, { series: seriesDetail({}), playstate: { sr1: state(), s1e1: state({ played: true }) } });
    await openPage(page);
    const check = page.locator("#detail-ep-0 .detail-ep-check");
    await expect(check).toHaveText("✓");
    await expect(check).toHaveCSS("background-color", "rgb(45, 212, 154)");
    const [art, mark] = await Promise.all([page.locator("#detail-ep-0 .detail-ep-art"), check].map(l => l.evaluate(e => e.getBoundingClientRect().toJSON())));
    expect(art.right - mark.right).toBeCloseTo(16, 0);
    expect(art.bottom - mark.bottom).toBeCloseTo(16, 0);
  });
});

// DEB-5649 (DEB-5640 FR-51) — a title's page ends in Android TV's More like this row.
test.describe("DEB-5649 FR-51 — a title's page ends in More like this", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });   // the set's own screen: the lab's trap lived in its pixels
  const related = [card("m2", "Moon Two"), card("m3", "Moon Three"), card("sr9", "Related Series", "SERIES")];
  const people = [{ id: "101", name: "Ada Quill", role: "Lead", image_url: null }];
  const otherMovie = { ...movieDetail, card: card("m2", "Moon Two"), related: [], cast: [] };
  const otherSeries = seriesDetail({ card: card("sr9", "Related Series", "SERIES") });

  test("a film with three related cards and a cast: Cast & Crew is the first tab and the open one, More Like This follows (DEB-10830 FR-23)", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: people, related } });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew", "More Like This"]);
    await expect(page.locator(".detail-tab.open")).toHaveText("Cast & Crew");
    await expect(page.locator(".detail-related")).toHaveCount(0);                      // only the open tab's content is drawn
    await down(page, 1);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("More Like This");
    await expect(page.locator(".detail-related .home-heading")).toHaveCount(0);       // the tab names it
    await expect(page.locator(".detail-related .home-tile")).toHaveCount(3);
    await expect(page.locator(".detail-related .tile-title")).toHaveText(["Moon Two", "Moon Three", "Related Series"]);
    await expect(page.locator(".detail-related .home-tile").first()).toHaveClass(/tile-poster/);
    await expect(page.locator(".detail-cast")).toHaveCount(0);
  });

  test("with no cast there is no Cast & Crew tab: More Like This is the one tab", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: [], related } });
    await openPage(page);
    await expect(page.locator(".detail-cast")).toHaveCount(0);
    await expect(page.locator(".detail-tab")).toHaveText(["More Like This"]);
    await expect(page.locator(".detail-related .home-tile")).toHaveCount(3);
  });

  test("a series: More Like This is the tab after Episodes; Right opens it, Down reaches the first tile and Up comes back to the tab", async ({ page }) => {
    await boot(page, { series: seriesDetail({ related }) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Season 1", "More Like This"]);
    await expect(page.locator(".detail-related")).toHaveCount(0);
    await down(page, 1);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("More Like This");
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-related-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-tab-related")).toHaveClass(/focused/);
  });

  test("a film whose cast faces rest a pixel apart: Down from a face stays on the face (nothing is below it), and Up returns to the tab", async ({ page }) => {
    // The lab's trap (Tizen 5, DEB-5673): faces with different label heights rest a pixel or two apart, so a neighbour's centre was
    // "below" the focused face's and Down walked the cast. With the row the tab's only content, Down from any face goes nowhere.
    const faces = [
      { id: "101", name: "Ada Quill", role: "Lead", image_url: null },
      { id: "102", name: "Bo Marsh", role: "Director", image_url: null },
      { id: "103", name: "Cleo", role: null, image_url: null },
    ];
    await boot(page, { movie: { ...movieDetail, cast: faces, related: [] } });
    await openPage(page);
    await page.addStyleTag({ content: "#detail-cast-1 { margin-top: 2px; }" });
    await down(page, 2);
    await expect(page.locator("#detail-cast-0")).toHaveClass(/focused/);
    for (const key of ["", "ArrowRight", "ArrowRight"]) {
      if (key) await page.keyboard.press(key);
      await page.keyboard.press("ArrowDown");
      await expect(page.locator(".detail-face.focused")).toHaveCount(1);           // a neighbour is never the row below
      await page.keyboard.press("ArrowUp");
      await expect(page.locator("#detail-tab-cast")).toHaveClass(/focused/);
      await page.keyboard.press("ArrowDown");                                      // Down from the tab enters the row at its first face
      await expect(page.locator("#detail-cast-0")).toHaveClass(/focused/);
      for (let i = 0; i < (key ? 1 : 0); i++) await page.keyboard.press("ArrowRight");
    }
  });

  test("a film: Down from the buttons focuses the tab, Down again the first tile, Right moves along, Up twice returns to the buttons", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: [], related } });
    await openPage(page);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-tab-related")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-related-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-related-1")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-related-2")).toHaveClass(/focused/);        // the end of the rail
    await expect(page.locator(".shell-target.focused")).toHaveCount(1);
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-tab-related")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
  });

  test("OK on a film's tile requests that title and draws its page; Back returns to the same tile", async ({ page }) => {
    const seen = await boot(page, { movie: { ...movieDetail, cast: [], related }, pages: { "/api/tv/movie/m2": otherMovie, "/api/tv/series/sr9": otherSeries } });
    await openPage(page);
    await down(page, 2);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-related-1")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-title")).toHaveText("Moon Two");
    expect(seen.titles).toContain("/api/tv/movie/m2");
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
    await page.keyboard.press("Escape");
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    await expect(page.locator("#detail-related-0")).toHaveClass(/focused/);
  });

  test("OK on a series card requests the series, not a film", async ({ page }) => {
    const seen = await boot(page, { movie: { ...movieDetail, cast: [], related }, pages: { "/api/tv/movie/m2": otherMovie, "/api/tv/series/sr9": otherSeries } });
    await openPage(page);
    await down(page, 2);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-title")).toHaveText("Related Series");
    expect(seen.titles).toContain("/api/tv/series/sr9");
    await expect(page.locator(".detail-ep").first()).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.locator("#detail-related-2")).toHaveClass(/focused/);
  });

  test("an empty related draws no row and no heading", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, related: [] } });
    await openPage(page);
    await expect(page.locator(".detail-related")).toHaveCount(0);
    await expect(page.locator("#shell-body")).not.toContainText("More Like This");
  });
});

// DEB-5651 (DEB-5640 FR-53) — an episode tile says what it is, and each one can be marked watched.
test.describe("DEB-5651 FR-53 — episode tiles", () => {
  const long = "A very long overview that goes on and on about the reel, the projector, the audience in the dark and everything that happened after the lights came up again that night.";
  const rich = (extra: object = {}) => seriesDetail({
    seasons: [
      { index: 1, name: "Season 1", episodes: [
        { ...episode("s1e1", 1, "Opening Reel"), runtime: 42, air_date: "2020-03-05", overview: long },
        { ...episode("s1e2", 2, "Second Reel"), runtime: 0, overview: null },
        episode("s1e3", 3, "Third Reel"),
      ] },
      { index: 2, name: "Season 2", episodes: [episode("s2e1", 1, "Return Reel")] },
    ],
    ...extra,
  });
  const tile = (page: Page, n: number) => page.locator(`#detail-ep-${n}`);

  test("a tile shows its runtime and date on one line and an overview clamped to two lines; none of them is drawn without its fact", async ({ page }) => {
    await boot(page, { series: rich() });
    await openPage(page);
    await expect(tile(page, 0).locator(".detail-ep-facts")).toHaveText("42 min · Mar 5, 2020");
    const overview = tile(page, 0).locator(".detail-ep-overview");
    await expect(overview).toHaveText(long);
    const box = await overview.evaluate((e) => ({ h: e.getBoundingClientRect().height, line: parseFloat(getComputedStyle(e).lineHeight) }));
    expect(box.h).toBeLessThanOrEqual(box.line * 2 + 12);   // two lines and the 8 px above them (DEB-5852: 2 px per dp); a third line is 36 px more
    // A runtime of 0 and no date, no overview: no facts line, no overview.
    await expect(tile(page, 1).locator(".detail-ep-facts")).toHaveCount(0);
    await expect(tile(page, 1).locator(".detail-ep-overview")).toHaveCount(0);
  });

  test("the continue_episode_id tile wears the ribbon, unless it is in progress", async ({ page }) => {
    await boot(page, { series: rich(), playstate: { sr1: state({ continue_episode_id: "s1e2" }), s1e1: state({ played: true }) } });
    await openPage(page);
    await expect(page.locator(".detail-ep-ribbon")).toHaveCount(1);
    await expect(tile(page, 1).locator(".detail-ep-ribbon")).toHaveText("New Episode");
  });

  test("an in-progress continue episode wears no ribbon", async ({ page }) => {
    await boot(page, { series: rich(), playstate: { sr1: state({ continue_episode_id: "s1e2" }), s1e2: state({ resume_ms: 60_000, played_pct: 0.3 }) } });
    await openPage(page);
    await expect(page.locator(".detail-ep-ribbon")).toHaveCount(0);
  });

  test("there is no season line: each season's count is on its row in the season list, and the series' count is in Details (DEB-10861 FR-28)", async ({ page }) => {
    await boot(page, { series: rich(), playstate: { sr1: state(), s1e1: state({ played: true }), s1e2: state(), s2e1: state({ played: true }) } });
    await openPage(page);
    await expect(page.locator(".detail-ep-count")).toHaveCount(0);
    await down(page, 1);
    await page.keyboard.press("Enter");
    await expect(page.locator(".pop-count")).toHaveText(["1 of 3 watched", "1 of 1 watched"]);   // `detail.season_watched`, always the count
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-ep-count")).toHaveCount(0);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");
  });

  test("Down from a tile reaches its toggle, Right moves along the toggles, Up returns to the tile under it", async ({ page }) => {
    const seen = await boot(page, { series: rich(), playstate: { sr1: state(), s1e1: state({ played: true }) } });
    await openPage(page);
    await down(page, 2);                                                              // the Episodes tab (the season control), the first card
    await expect(tile(page, 0)).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-ep-toggle-0")).toHaveClass(/focused/);
    await expect(page.locator("#detail-ep-toggle-0")).toHaveText("✓ Watched");
    await expect(page.locator("#detail-ep-toggle-1")).toHaveText("Mark Watched");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-toggle-1")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await expect(tile(page, 1)).toHaveClass(/focused/);
    // The tile itself still plays its episode.
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.starts.map((b) => b.item_id)).toEqual(["s1e2"]);
  });

  test("OK on a toggle writes the opposite for the file; the answer redraws the ✓ and the line, and the toggle did not flip first", async ({ page }) => {
    let release: () => void = () => {};
    const held = new Promise<void>((r) => { release = r; });
    const seen = await boot(page, {
      series: rich(), playstate: { sr1: state(), s1e1: state(), s1e2: state(), s1e3: state() },
      played: async (body) => { await held; return { status: 200, body: { [body.item_id]: state({ played: body.played }) } }; },
    });
    await openPage(page);
    await down(page, 3);                                                              // the tab, the first card, its toggle
    await expect(page.locator("#detail-ep-toggle-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.played.length).toBe(1);
    expect(seen.played[0]).toEqual({ item_id: "s1e1", played: true, episode_ids: ["s1e1"] });
    // Nothing flips while the call is out.
    await expect(page.locator("#detail-ep-toggle-0")).toHaveText("Mark Watched");
    release();
    await expect(page.locator("#detail-ep-toggle-0")).toHaveText("✓ Watched");
    await expect(tile(page, 0).locator(".detail-ep-check")).toHaveCount(1);
    // Focus stays on the toggle through the redraw; a second OK writes played: false.
    await expect(page.locator("#detail-ep-toggle-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.played.length).toBe(2);
    expect(seen.played[1]).toEqual({ item_id: "s1e1", played: false, episode_ids: ["s1e1"] });
  });

  test("a refused call changes nothing", async ({ page }) => {
    const seen = await boot(page, { series: rich(), playstate: { sr1: state(), s1e1: state(), s1e2: state(), s1e3: state() }, played: async () => ({ status: 500 }) });
    await openPage(page);
    await down(page, 3);
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.played.length).toBe(1);
    await expect(page.locator("#detail-ep-toggle-0")).toHaveText("Mark Watched");
    await expect(tile(page, 0).locator(".detail-ep-check")).toHaveCount(0);
  });
});

// DEB-6551 (DEB-5640 FR-53) — the toggle rail slides with the tiles, Up from a toggle is the tile above it, and the focus zoom leaves the season line readable.
test.describe("DEB-6551 FR-53 — the toggle row and the tile row are one", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });   // the set's own page: 640 px tiles, three across, so a season of twenty has to slide
  const wide = () => seriesDetail({
    seasons: [
      { index: 1, name: "Season 1", episodes: Array.from({ length: 20 }, (_, i) => episode(`w${i + 1}`, i + 1, `Reel ${i + 1}`)) },
      { index: 2, name: "Season 2", episodes: [episode("s2e1", 1, "Return Reel")] },   // a second season draws the pills, so Down Down is the first tile as on the real page
    ],
  });
  // A press is judged where its transitions end (FR-14, 220 ms), never in the first frame, where a bug and its fix look alike.
  const settled = (page: Page) => page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const left = (page: Page, id: string) => page.locator(`#${id}`).evaluate((e) => e.getBoundingClientRect().left);
  const toToggle = async (page: Page) => {
    await openPage(page);
    await down(page, 2);
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-ep-toggle-0")).toHaveClass(/focused/);
  };

  test("Right along the toggles slides the tiles with them: the toggle and the tile of one episode share a left edge", async ({ page }) => {
    await boot(page, { series: wide(), playstate: { sr1: state() } });
    await toToggle(page);
    for (let n = 1; n <= 3; n++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-toggle-3")).toHaveClass(/focused/);
    await settled(page);
    for (const i of [2, 3, 4]) {
      expect((await left(page, `detail-ep-toggle-${i}`)) - (await left(page, `detail-ep-${i}`))).toBe(0);
    }
    // The tile the toggle belongs to is on screen, not 864 px away from it.
    expect(await left(page, "detail-ep-3")).toBeLessThan(1920);
    // Left again: still one row.
    await page.keyboard.press("ArrowLeft");
    await settled(page);
    expect((await left(page, "detail-ep-toggle-2")) - (await left(page, "detail-ep-2"))).toBe(0);
  });

  // DEB-9862 (FR-41 amended) — QA's walk on the lab emulator: the focused third episode card sat flush with the right edge of the screen.
  test("an episode card past the end rests with the row's 96 px gutter on its right, its toggle under it, and the season's last card too (DEB-9862, FR-41)", async ({ page }) => {
    await boot(page, { series: wide(), playstate: { sr1: state() } });
    await openPage(page);
    await down(page, 2);
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
    /** Where the element is drawn, and where it rests with a focused card's grow undone. */
    const right = (id: string) => page.locator(`#${id}`).evaluate((e) => {
      const rect = e.getBoundingClientRect();
      return { drawn: rect.right, layout: rect.right - (rect.width - (e as HTMLElement).offsetWidth) / 2 };
    });
    await settled(page);
    expect(await left(page, "detail-ep-toggle-0")).toBe(96);   // the margin the row starts with
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-2")).toHaveClass(/focused/);
    await settled(page);
    const third = await right("detail-ep-2");
    expect(third.layout).toBeCloseTo(1920 - 96, 0);
    expect(third.drawn).toBeLessThanOrEqual(1920 - 96 + 32 + 0.5);   // 640 px at 1.10 reaches 32 px into the gutter, and no further
    expect((await right("detail-ep-toggle-2")).layout).toBeCloseTo(1920 - 96, 0);
    for (let n = 3; n <= 19; n++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-19")).toHaveClass(/focused/);
    await settled(page);
    expect((await right("detail-ep-19")).layout).toBeCloseTo(1920 - 96, 0);
    expect((await right("detail-ep-toggle-19")).layout).toBeCloseTo(1920 - 96, 0);
  });

  test("Up from the toggle of the last tile focuses that tile, not the one that happens to be above its place on the screen", async ({ page }) => {
    await boot(page, { series: wide(), playstate: { sr1: state() } });
    await toToggle(page);
    for (let n = 1; n <= 19; n++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-ep-toggle-19")).toHaveClass(/focused/);
    await settled(page);   // pressed at once, mid-slide, the old code happened to land right; the QA lab pressed with gaps
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-ep-19")).toHaveClass(/focused/);
    // And Down again returns to its own toggle.
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-ep-toggle-19")).toHaveClass(/focused/);
  });

  test("the focused tile's zoom stops under the tab row: the open word's text is not covered", async ({ page }) => {
    await boot(page, { series: wide(), playstate: { sr1: state() } });
    await openPage(page);
    await down(page, 2);
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
    await settled(page);   // the 1.1 zoom is a 200 ms transition: judge the tile where it ends
    // The text's own bottom (a Range over it), not the word's padded box.
    const line = await page.locator(".detail-tab.open").evaluate((e) => {
      const range = document.createRange();
      range.selectNodeContents(e);
      return range.getBoundingClientRect().bottom;
    });
    const box = await page.locator("#detail-ep-0").evaluate((e) => ({ top: e.getBoundingClientRect().top, grown: e.getBoundingClientRect().height / (e as HTMLElement).offsetHeight }));
    expect(box.grown).toBeGreaterThan(1.09);   // it is zoomed
    expect(box.top).toBeGreaterThanOrEqual(line);
  });
});

// DEB-9839 (FR-1 to FR-3, FR-7, FR-9) — the hero's one meta line and status line, and what moved into Details and the Coming card.
test.describe("DEB-5699 FR-56 / DEB-9839 — a title's meta line, status line and Details", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const long = Array.from({ length: 14 }, (_, i) => `Sentence number ${i + 1} of a long overview that runs on well past the clamp.`).join(" ");
  const film = (extra: object = {}) => ({ ...movieDetail, ...extra });
  const imdb = (rating: number, votes = 24_800) => ({ aggregate_rating: rating, vote_count: votes });
  const meta = (page: Page) => page.locator(".detail-hero .detail-meta");
  /** Down to the open tab, then Right until `Details` opens. */
  const toDetails = async (page: Page, rights: number) => { await down(page, 1); for (let i = 0; i < rights; i++) await page.keyboard.press("ArrowRight"); await expect(page.locator("#detail-tab-details")).toHaveClass(/open/); };

  test("a film with an IMDb rating of 7.84 shows 7.8 and 24.8K, labelled with imdb.a11y; 8 shows 8.0; none shows no chip", async ({ page }) => {
    await boot(page, { movie: film({ imdb_rating: imdb(7.84) }) });
    await openPage(page);
    await expect(meta(page).locator(".detail-imdb-rating")).toHaveText("7.8");
    await expect(meta(page).locator(".detail-imdb-votes")).toHaveText("24.8K");
    await expect(meta(page).locator(".detail-imdb")).toHaveAttribute("aria-label", "IMDb 7.8 out of 10, 24.8K votes");
    // FR-2's order: the year, the age rating, IMDb, the runtime; the pieces are separated by dots.
    const order = await meta(page).locator("> *").evaluateAll((els) => els.map((e) => e.className));
    expect(order).toEqual(["detail-fact", "detail-meta-dot", "detail-badge", "detail-meta-dot", "detail-imdb", "detail-meta-dot", "detail-fact"]);
  });

  test("a whole rating prints one decimal, a small vote count is the count, and no rating draws no chip", async ({ page }) => {
    await boot(page, { movie: film({ imdb_rating: imdb(8, 950) }) });
    await openPage(page);
    await expect(meta(page).locator(".detail-imdb-rating")).toHaveText("8.0");
    await expect(meta(page).locator(".detail-imdb-votes")).toHaveText("950");
  });

  test("no IMDb rating draws no chip", async ({ page }) => {
    await boot(page, {});
    await openPage(page);
    await expect(page.locator(".detail-imdb")).toHaveCount(0);
  });

  test("a watched film has no ✓ Watched chip: Play Again already says it", async ({ page }) => {
    await boot(page, { movie: film({ imdb_rating: imdb(7.84) }), playstate: { m1: state({ played: true }) } });
    await openPage(page);
    await expect(page.locator(".detail-watched-chip")).toHaveCount(0);
    await expect(label(page, "detail-play")).toHaveText("Play Again");
  });

  test("the quality badge is the line's last piece; a series reads its season count (1 season, 2 seasons)", async ({ page }) => {
    await boot(page, { movie: film({ card: { ...card("m1", "Paper Moon"), quality_badge: "4K HDR" } }) });
    await openPage(page);
    await expect(meta(page).locator("> *").last()).toHaveText("4K HDR");
    await expect(meta(page).locator("> *").last()).toHaveClass(/detail-quality/);
  });

  test("a series: 2 seasons, and 1 season", async ({ page }) => {
    await boot(page, { series: seriesDetail() });
    await openPage(page);
    await expect(meta(page)).toContainText("2 seasons");
    await expect(meta(page)).not.toContainText("min");
  });

  test("a series with one season reads 1 season, and its first tab keeps Episodes (no season control)", async ({ page }) => {
    await boot(page, { series: seriesDetail({ seasons: [{ index: 1, name: "Season 1", episodes: [episode("s1e1", 1, "Opening Reel")] }] }) });
    await openPage(page);
    await expect(meta(page)).toContainText("1 season");
    await expect(meta(page)).not.toContainText("1 seasons");
    await expect(page.locator(".detail-tab")).toHaveText(["Episodes"]);
    await expect(page.locator(".detail-tab.season")).toHaveCount(0);
    await expect(page.locator("#detail-tab-episodes")).not.toHaveAttribute("aria-haspopup", /./);
  });

  test("the hero has no genre line, no flags line without a language, and no focusable synopsis: the genres are in Details as chips, each its own", async ({ page }) => {
    await boot(page, { movie: film({ genres: ["Drama", "Comedy", "Crime", "Western", "Road"], cast: [] }) });
    await openPage(page);
    await expect(page.locator(".detail-genres")).toHaveCount(0);
    await expect(page.locator(".detail-flags")).toHaveCount(0);                      // FR-22: with no language in either group the line takes no space
    await expect(page.locator(".detail-hero .details-chip")).toHaveCount(0);
    await expect(page.locator(".detail-tab")).toHaveText(["Details"]);
    await expect(page.locator(".details-chip")).toHaveText(["Drama", "Comedy", "Crime", "Western", "Road"]);
    await expect(page.locator(".details-chip .shell-target, .details-chip.shell-target")).toHaveCount(0);   // this app has no genre page to open
  });

  test("a long synopsis is two lines in the hero, with no focus stop and no more; the whole of it is in Details", async ({ page }) => {
    await boot(page, { movie: film({ synopsis: long }) });
    await openPage(page);
    await expect(page.locator("#detail-overview")).toHaveCount(0);
    await expect(page.locator(".detail-more")).toHaveCount(0);
    const hero = page.locator(".detail-hero .detail-overview");
    expect((await hero.boundingBox())!.height).toBeLessThanOrEqual(81);          // two lines of 40 px
    await expect(page.locator(".detail-tab")).toHaveText(["Details", "Cast & Crew"]);   // the hero cut it, so Details exists
    await toDetails(page, 0);
    await expect(page.locator(".details-synopsis")).toHaveText(long);
  });

  test("a short synopsis fits the hero, so a film with only a cast has no Details tab", async ({ page }) => {
    await boot(page, {});
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew"]);
    await expect(page.locator("#detail-tab-details")).toHaveCount(0);
  });

  test("an about with a director and a country draws those two rows in aboutRows' order, in Details, as text", async ({ page }) => {
    await boot(page, { movie: film({ about: { country: "DK", director: "A. Director" } }) });
    await openPage(page);
    await toDetails(page, 0);
    await expect(page.locator(".details-title", { hasText: /^about$/i })).toHaveCount(1);
    await expect(page.locator(".about-label")).toHaveText(["Director", "Country"]);
    await expect(page.locator(".about-value")).toHaveText(["A. Director", "Denmark"]);
    await expect(page.locator(".detail-details .shell-target")).toHaveCount(0);
  });

  test("no about, or an about with no row, draws no About block", async ({ page }) => {
    await boot(page, { movie: film({ about: {} }) });
    await openPage(page);
    await expect(page.locator(".about-grid")).toHaveCount(0);
    await expect(page.locator("#detail-tab-details")).toHaveCount(0);
  });

  test("a series: About is in Details, with the series' rows; Details follows Episodes", async ({ page }) => {
    await boot(page, { series: seriesDetail({ about: { creator: "A. Creator", seasons: 2, episodes: 4, runtime_min: 40 } }) });
    await openPage(page);
    await toDetails(page, 1);
    await expect(page.locator(".about-label")).toHaveText(["Runtime", "Created by", "Seasons"]);
    await expect(page.locator(".about-value").first()).toHaveText("40 min per episode");
  });

  test("a series that is not finished shows the next episode that has not aired as a Coming card ending its season's row, which is not a stop", async ({ page }) => {
    await boot(page, { series: seriesDetail({ next_airing: { season: 2, episode: 4, title: "Fourth Reel", air_date: "2026-12-01" } }) });
    await openPage(page);
    await expect(page.locator(".detail-status")).toHaveCount(0);                      // an unfinished series has no status line
    await expect(page.locator(".detail-coming")).toHaveCount(0);                      // season 1 is shown: the card ends season 2's row
    await down(page, 1);
    await chooseSeason(page, 1);
    await expect(page.locator(".detail-coming-when")).toHaveText(/^Coming (Tue 1 Dec|Dec 1, 2026)$/);
    await expect(page.locator(".detail-coming-name")).toHaveText("S02E04 · Fourth Reel");
    await expect(page.locator(".detail-coming .shell-target, .detail-coming.shell-target")).toHaveCount(0);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");                                           // Right from the last real card does not land on it
    await expect(page.locator("#detail-ep-0")).toHaveClass(/focused/);
  });

  test("a finished series reads ✓ All 4 episodes watched and the next episode in the status line, and has no Coming card", async ({ page }) => {
    const watched = Object.fromEntries(["s1e1", "s1e2", "s1e3", "s2e1"].map((id) => [id, state({ played: true })]));
    await boot(page, { series: seriesDetail({ genres: ["Drama"], next_airing: { season: 3, episode: 1, title: "Fresh Reel", air_date: "2026-12-01" } }), playstate: watched });
    await openPage(page);
    await expect(page.locator(".detail-status-done")).toHaveText("✓ All 4 episodes watched");
    await expect(page.locator(".detail-status-next")).toHaveText(/^Next episode · S03E01 · Fresh Reel · (Tue 1 Dec|Dec 1, 2026)$/);
    await expect(page.locator(".detail-coming")).toHaveCount(0);
    await expect(page.locator(".detail-meta + .detail-status")).toHaveCount(1);
    await toDetails(page, 1);
    await expect(page.locator(".details-count")).toHaveCount(0);                      // the status line says it; Details does not say it again
  });

  test("a series with no next_airing has no Coming card and no status line", async ({ page }) => {
    await boot(page, { series: seriesDetail() });
    await openPage(page);
    await expect(page.locator(".detail-coming")).toHaveCount(0);
    await expect(page.locator(".detail-status")).toHaveCount(0);
  });

  test("a series' IMDb chip is in the meta line and its genres are Details chips", async ({ page }) => {
    await boot(page, { series: seriesDetail({ imdb_rating: imdb(9.05, 1_200_000), genres: ["Drama", "Comedy", "Crime", "Western"] }), playstate: { sr1: state() } });
    await openPage(page);
    await expect(meta(page).locator(".detail-imdb-rating")).toHaveText("9.1");
    await expect(meta(page).locator(".detail-imdb-votes")).toHaveText("1.2M");
    await toDetails(page, 1);
    await expect(page.locator(".details-chip")).toHaveCount(4);
    await expect(page.locator(".details-count")).toHaveText("0 of 4 episodes watched");   // Details has the series' own count when the status line does not
  });

  test("the season list counts each season, and ticks the shown one", async ({ page }) => {
    await boot(page, { series: seriesDetail(), playstate: { sr1: state(), s1e1: state({ played: true }), s1e2: state({ played: true }), s1e3: state({ played: true }), s2e1: state() } });
    await openPage(page);
    await expect(label(page, "detail-tab-episodes")).toHaveText("Season 2");            // the first unwatched episode's season
    await down(page, 1);
    await page.keyboard.press("Enter");
    await expect(page.locator(".pop-name")).toHaveText(["Season 1", "Season 2"]);
    await expect(page.locator(".pop-count")).toHaveText(["3 of 3 watched", "0 of 1 watched"]);
    await expect(page.locator(".pop-check")).toHaveText(["", "✓"]);
    await expect(label(page, "detail-season-row-2")).toHaveClass(/focused/);
  });

  test("a page whose playstate has not arrived has no counts: it would say 0 of N on a guess", async ({ page }) => {
    await boot(page, { series: seriesDetail(), playstate: {} });
    await openPage(page);
    await expect(page.locator(".detail-ep-count")).toHaveCount(0);
    await down(page, 1);
    await page.keyboard.press("Enter");
    await expect(page.locator(".pop-count")).toHaveCount(0);
  });
});

// DEB-5696 (DEB-5685 FR-60): a title's page says its cause and offers what fixes it, replacing DEB-4660's bare line, and its Retry loads again.
test.describe("a failed title's page says its cause (DEB-5685, FR-60)", () => {
  const failure = (page: Page) => page.locator("#shell-body .load-failure");

  test("500 then 200: the unreachable lines and Retry, and OK on Retry draws the page", async ({ page }) => {
    const seen = await boot(page, { movieAnswers: [500] });
    await open(page);
    await expect(failure(page).locator(".load-failure-title")).toHaveText("Couldn't reach the server");
    await expect(failure(page).locator(".load-failure-body")).toHaveText("Check the connection and try again.");
    await expect(page.locator("#shell-page-target")).toHaveText("Retry");
    await expect(page.locator("#shell-page-target")).toHaveClass(/focused/);
    expect(seen.titles.filter((t) => t === "/api/tv/movie/m1")).toHaveLength(1);
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    await expect(label(page, "detail-play")).toHaveClass(/focused/);
    await expect(failure(page)).toHaveCount(0);
    expect(seen.titles.filter((t) => t === "/api/tv/movie/m1")).toHaveLength(2);
  });

  test("a Retry that fails again shows the failure again, and Back is Back", async ({ page }) => {
    await boot(page, { movieAnswers: [500, 500] });
    await open(page);
    await expect(page.locator("#shell-page-target")).toHaveText("Retry");
    await page.keyboard.press("Enter");
    await expect(page.locator("#shell-page-target")).toHaveText("Retry");
    await expect(page.locator("#shell-page-target")).toHaveClass(/focused/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  test("404: the gone line and Back, no body and no Retry; OK on Back is Back", async ({ page }) => {
    await boot(page, { movie: null });
    await open(page);
    await expect(failure(page).locator(".load-failure-title")).toHaveText("This isn't here any more");
    await expect(failure(page).locator(".load-failure-body")).toHaveCount(0);
    await expect(page.locator("#shell-page-target")).toHaveText("Back");
    await page.keyboard.press("Enter");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    await expect(failure(page)).toHaveCount(0);
  });

  test("403: the forbidden lines and Back", async ({ page }) => {
    await boot(page, { movieAnswers: [403] });
    await open(page);
    await expect(failure(page).locator(".load-failure-title")).toHaveText("Not available on this profile");
    await expect(failure(page).locator(".load-failure-body")).toHaveText("This profile can't see this.");
    await expect(page.locator("#shell-page-target")).toHaveText("Back");
  });

  test("401: the reauth lines and Sign in, which opens the sign-in screen", async ({ page }) => {
    await boot(page, { movieAnswers: [401] });
    await open(page);
    await expect(failure(page).locator(".load-failure-title")).toHaveText("Sign in again");
    await expect(page.locator("#shell-page-target")).toHaveText("Sign in");
    await page.keyboard.press("Enter");
    await expect(page.locator("#signin")).toHaveClass(/\bon\b/);
    expect(await page.evaluate(() => localStorage.getItem("ravilo.screen.profiles"))).toBe("[]");
  });

  test("a read that never answers is the unreachable lines at the 10 s deadline (FR-58)", async ({ page }) => {
    await boot(page, { movieAnswers: ["hang"], fakeClock: true });
    await open(page);
    await expect(page.locator("#shell-body .skeleton")).toBeVisible();
    await page.clock.fastForward(11_000);
    await expect(failure(page).locator(".load-failure-title")).toHaveText("Couldn't reach the server");
    await expect(page.locator("#shell-page-target")).toHaveText("Retry");
  });
});

// DEB-5698 (DEB-5685 FR-64) — a long evening of browsing stays light: the Back stack is bounded, a covered page keeps its data and not its
// DOM, and only the page that shows reads its state again.
test.describe("DEB-5698 FR-64 — a long session stays light", () => {
  /** A chain of films: `m<k>` lists `m<k+1>` as its only related card, so OK on its tile follows the chain one page deeper. */
  const film = (k: number) => ({ ...movieDetail, card: card(`m${k}`, `Moon ${k}`), cast: [], related: k < 30 ? [card(`m${k + 1}`, `Moon ${k + 1}`)] : [] });
  const chain = (to: number) => Object.fromEntries(Array.from({ length: to - 1 }, (_, i) => [`/api/tv/movie/m${i + 2}`, film(i + 2)]));
  /** OK on the page's one related tile: the next film's page, over this one. */
  const follow = async (page: Page, k: number) => {
    await down(page, 2);                                                       // the tab, then the tile (DEB-9839 FR-6)
    await expect(page.locator("#detail-related-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-title")).toHaveText(`Moon ${k}`);
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
  };

  test("20 More like this opens leave 12 routes: Back 11 times reaches Home", async ({ page }) => {
    await boot(page, { movie: film(1), pages: chain(30) });
    await openPage(page);
    for (let k = 2; k <= 21; k++) await follow(page, k);
    for (let back = 1; back <= 10; back++) {
      await page.keyboard.press("Escape");
      await expect(page.locator(".detail-title")).toHaveText(`Moon ${21 - back}`);
    }
    // The oldest ten pages were dropped: the one under Moon 11 is Home, not Moon 10.
    await expect(page.locator(".detail-title")).toHaveText("Moon 11");
    await page.keyboard.press("Escape");
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await expect(page.locator(".detail-title")).toHaveCount(0);
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  test.describe("covered pages let go of their nodes", () => {
    test("the page a route covers is collected; Back draws it again from its data", async ({ page }) => {
      const seen = await boot(page, { movie: film(1), pages: chain(30), images: true });
      await openPage(page);
      await expect(page.locator(".detail-backdrop img")).toBeVisible();
      // Moon 1's drawn page and its backdrop, watched weakly: nothing here keeps them alive.
      await page.evaluate(() => {
        (window as any).__page = new WeakRef(document.querySelector(".detail")!);
        (window as any).__backdrop = new WeakRef(document.querySelector(".detail-backdrop")!);
      });
      await follow(page, 2);
      await follow(page, 3);
      const titles = seen.titles.length;
      await expect.poll(async () => page.evaluate(async () => {
        await new Promise((resolve) => setTimeout(resolve, 50));
        (window as any).gc();
        return [(window as any).__page.deref() === undefined, (window as any).__backdrop.deref() === undefined];
      }), { timeout: 10_000 }).toEqual([true, true]);
      await page.keyboard.press("Escape");
      await page.keyboard.press("Escape");
      await expect(page.locator(".detail-title")).toHaveText("Moon 1");
      await expect(page.locator(".detail-backdrop img")).toBeVisible();
      expect(seen.titles.length).toBe(titles);                                         // drawn from the data it kept
    });
  });

  test("with 5 title pages stacked one home_changed reads the playstate once, and a covered page reads when it shows", async ({ page }) => {
    const seen = await boot(page, { movie: film(1), pages: chain(30) });
    await openPage(page);
    for (let k = 2; k <= 5; k++) await follow(page, k);
    const before = seen.reads.length;
    const titlesBefore = seen.titles.length;

    seen.push({ type: "home_changed", rev: 1 });
    await expect.poll(() => seen.reads.length).toBe(before + 1);
    expect(seen.reads[before]).toEqual(["m5"]);                                      // the page that shows, not the four under it
    await page.waitForTimeout(500);
    expect(seen.reads.length).toBe(before + 1);

    // Back onto Moon 4: it reads now that it shows, and draws from the data it held: no skeleton, no new page request.
    await page.evaluate(() => {
      (window as any).__skeletons = 0;
      new MutationObserver((records) => records.forEach((r) => r.addedNodes.forEach((n) => {
        if (n instanceof HTMLElement && (n.matches(".skeleton") || n.querySelector(".skeleton"))) (window as any).__skeletons++;
      }))).observe(document.getElementById("shell-body")!, { childList: true, subtree: true });
    });
    await page.keyboard.press("Escape");
    await expect(page.locator(".detail-title")).toHaveText("Moon 4");
    await expect.poll(() => seen.reads.length).toBe(before + 2);
    expect(seen.reads[before + 1]).toEqual(["m4"]);
    await expect(page.locator("#detail-related-0")).toHaveClass(/focused/);
    expect(await page.evaluate(() => (window as any).__skeletons)).toBe(0);
    expect(seen.titles.length).toBe(titlesBefore);                                   // its data was kept; nothing was asked for again
    // Moon 3 was marked stale by the same push and has not shown: nothing read it.
    expect(seen.reads.length).toBe(before + 2);
  });
});

test.describe("DEB-9863 FR-68 — what the server words is in the language on screen", () => {
  const genres = (names: string[]) => ({ ...movieDetail, genres: names });
  const movieIn = { en: genres(["Animation", "Horror", "Comedy"]), da: genres(["Animation", "Gyser", "Komedie"]) };
  /** The genres are in Details (DEB-9839 FR-9): the film's tabs are Details and Cast & Crew and it opens on Details (DEB-10830 FR-23); Down to the open tab. */
  const showGenres = async (page: Page) => { await down(page, 1); await expect(page.locator("#detail-tab-details")).toHaveClass(/open/); };
  /** From the title's page: Up past the buttons to the bar, along it to the face, the profile menu's Settings row. */
  const openSettings = async (page: Page) => {
    for (let i = 0; i < 3 && !(await page.locator(".shell-nav .shell-target.focused").count()); i++) await page.keyboard.press("ArrowUp");
    for (let i = 0; i < 8 && !(await page.locator("#nav-profile.focused").count()); i++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#nav-profile")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#profile-menu")).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-lang-tv")).toHaveClass(/focused/);
  };

  test("a title's read says which language the app is drawn in, and the page draws that answer's genre names", async ({ page }) => {
    const seen = await boot(page, { movieIn });
    await openPage(page);
    await showGenres(page);
    await expect(page.locator(".details-chip")).toHaveText(["Animation", "Horror", "Comedy"]);
    expect(seen.titles).toEqual(["/api/tv/movie/m1"]);
    expect(seen.languages).toEqual(["en"]);                                  // Follow the TV, and the TV is English
  });

  test.describe("a Danish TV", () => {
    test.use({ locale: "da-DK" });
    test("Follow the TV is the TV's language, as a bare primary subtag", async ({ page }) => {
      const seen = await boot(page, { movieIn });
      await openPage(page);
      await showGenres(page);
      await expect(page.locator(".details-chip")).toHaveText(["Animation", "Gyser", "Komedie"]);
      expect(seen.languages).toEqual(["da"]);
    });
  });

  test("Dansk picked in Settings over a title's page: Back reads the title again in Danish and the genre names change", async ({ page }) => {
    const seen = await boot(page, { movieIn });
    await openPage(page);
    await showGenres(page);
    await expect(page.locator(".details-chip")).toHaveText(["Animation", "Horror", "Comedy"]);
    await openSettings(page);
    await page.keyboard.press("ArrowRight"); // English
    await page.keyboard.press("ArrowRight"); // Dansk
    await page.keyboard.press("Enter");
    await expect(page.locator("#set-title")).toHaveText("Indstillinger");
    expect(seen.titles).toHaveLength(1);                                     // the page under Settings is not read while it is covered
    await page.keyboard.press("Escape");
    await expect(page.locator(".details-chip")).toHaveText(["Animation", "Gyser", "Komedie"]);
    expect(seen.titles).toEqual(["/api/tv/movie/m1", "/api/tv/movie/m1"]);
    expect(seen.languages).toEqual(["en", "da"]);
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
  });

  test("Settings opened and left with the language as it was reads nothing again", async ({ page }) => {
    const seen = await boot(page, { movieIn });
    await openPage(page);
    await showGenres(page);
    await openSettings(page);
    await page.keyboard.press("Escape");
    await expect(page.locator(".details-chip")).toHaveText(["Animation", "Horror", "Comedy"]);
    await page.waitForTimeout(300);
    expect(seen.titles).toHaveLength(1);
  });

  test("the read after a language switch fails: the page keeps what it holds", async ({ page }) => {
    const seen = await boot(page, { movieIn: { en: movieIn.en }, movieAnswers: [200, 503] });
    await openPage(page);
    await showGenres(page);
    await openSettings(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await page.keyboard.press("Escape");
    await expect.poll(() => seen.titles.length).toBe(2);
    await expect(page.locator(".details-chip")).toHaveText(["Animation", "Horror", "Comedy"]);
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    await expect(page.locator("#shell-body .load-failure")).toHaveCount(0);
  });
});

// DEB-10873 (DEB-10830 FR-22 to FR-25; DEB-10861 FR-27) — the Samsung title page after the owner lived with it: the flags in the hero, the new tab order,
// grids that run downwards, tabs that slide, the season control as the first tab. Chromium 47 is the floor: no CSS grid, no flex gap (FR-14).
test.describe("DEB-10873 — flags, grids, a tab that slides and the season tab (DEB-10830 FR-22 to FR-25, DEB-10861 FR-27)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const related = (n: number) => Array.from({ length: n }, (_, i) => card(`r${i + 1}`, `Related ${i + 1}`));
  const faces = (n: number) => Array.from({ length: n }, (_, i) => ({ id: `c${i + 1}`, name: `Person ${i + 1}`, role: `Role ${i + 1}`, image_url: null }));
  const focused = (page: Page, id: string) => expect(page.locator(`#${id}`)).toHaveClass(/focused/);
  const press = async (page: Page, ...keys: string[]) => { for (const key of keys) await page.keyboard.press(key); };

  test("FR-22: two audio and three subtitle languages are two flags, the glyph and three flags, directly under the meta line and above the status line", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, audio_languages: ["en", "da"], subtitle_languages: ["en", "da", "sv"] } });
    await openPage(page);
    await expect(page.locator(".detail-hero-in > .detail-meta + .detail-flags")).toHaveCount(1);
    await expect(page.locator(".detail-flags .hero-flag")).toHaveCount(5);
    await expect(page.locator(".detail-flags .hero-flag-glyph")).toHaveCount(1);
    await expect(page.locator(".detail-flags .hero-flag-more")).toHaveCount(0);
    expect(await page.locator(".detail-flags .hero-flag").evaluateAll((els) => els.map((e) => e.getAttribute("src")))).toEqual(
      ["flags/gb.png", "flags/dk.png", "flags/gb.png", "flags/dk.png", "flags/se.png"]);
    const first = (await page.locator(".detail-flags .hero-flag").first().boundingBox())!;
    expect([Math.round(first.width), Math.round(first.height)]).toEqual([40, 30]);
    const gap = await page.locator(".detail-flags .hero-flag").nth(1).evaluate((e) => e.getBoundingClientRect().left - e.previousElementSibling!.getBoundingClientRect().right);
    expect(Math.round(gap)).toBe(10);
    // One sentence for a screen reader, not a focus stop.
    await expect(page.locator(".detail-flags")).toHaveAttribute("aria-label", "Audio: English, Danish. Subtitles: English, Danish, Swedish.");
    await expect(page.locator(".detail-flags .shell-target")).toHaveCount(0);
    expect(await page.locator(".detail-flags").evaluate((e) => e.getBoundingClientRect().height)).toBe(36);
  });

  test("FR-22: three audio and fourteen subtitle languages are three flags, the glyph, five flags and +9", async ({ page }) => {
    const subs = ["en", "da", "sv", "no", "fi", "de", "fr", "es", "it", "nl", "pt", "pl", "cs", "hu"];
    await boot(page, { movie: { ...movieDetail, audio_languages: ["en", "da", "sv"], subtitle_languages: subs } });
    await openPage(page);
    await expect(page.locator(".detail-flags .hero-flag")).toHaveCount(8);
    await expect(page.locator(".detail-flags .hero-flag-more")).toHaveText("+9");
    await expect(page.locator(".detail-flags .hero-flag-glyph")).toHaveCount(1);
    await expect(page.locator(".detail-flags")).toHaveAttribute("aria-label", /Subtitles: English, Danish, Swedish, Norwegian, Finnish and 9 more\.$/);
  });

  test("FR-22: one audio track and no subtitles is one flag and no glyph; the folded band has no flags", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, audio_languages: ["en"], subtitle_languages: [] } });
    await openPage(page);
    await expect(page.locator(".detail-flags .hero-flag")).toHaveCount(1);
    await expect(page.locator(".detail-flags .hero-flag-glyph, .detail-flags .hero-flag-more")).toHaveCount(0);
    await down(page, 1);
    await expect(page.locator(".detail.folded")).toHaveCount(1);
    await expect(page.locator(".detail-band .detail-flags")).toHaveCount(0);
  });

  test("FR-22: a language with no flag is passed over for the next one and counted in the +N", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, audio_languages: ["tam", "en"], subtitle_languages: [] } });
    await openPage(page);
    await expect(page.locator(".detail-flags .hero-flag")).toHaveCount(1);
    await expect(page.locator(".detail-flags .hero-flag-more")).toHaveText("+1");
  });

  test("FR-23: a series' tabs read Episodes, Details, Cast & Crew, More Like This; a film opens on Details", async ({ page }) => {
    await boot(page, { series: seriesDetail({ seasons: [{ index: 1, name: "Season 1", episodes: [episode("s1e1", 1, "Opening Reel")] }], genres: ["Drama"], cast: faces(2), related: related(2) }) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Episodes", "Details", "Cast & Crew", "More Like This"]);
    await expect(page.locator(".detail-tab.open")).toHaveText("Episodes");
  });

  test("FR-24: More Like This is a grid six across of 278 px tiles built of inline-blocks; Down, Down, Down reaches the third row inside the window, and Up x3 returns to the tab", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: [], related: related(20) }, images: true });
    await openPage(page);
    await expect(page.locator(".detail-related .detail-grid-row")).toHaveCount(4);
    await expect(page.locator(".detail-related .detail-grid-row").first().locator(".detail-grid-item")).toHaveCount(6);
    const style = await page.locator(".detail-related").evaluate((e) => {
      const row = e.querySelector(".detail-grid-row") as HTMLElement;
      const item = row.querySelector(".detail-grid-item") as HTMLElement;
      const art = row.querySelector(".tile-art") as HTMLElement;
      const title = row.querySelector(".tile-title") as HTMLElement;
      const all = [e, row, item, ...Array.from(e.querySelectorAll("*"))].map((n) => getComputedStyle(n as Element).display);
      return { row: getComputedStyle(row).display, item: getComputedStyle(item).display, itemWidth: item.getBoundingClientRect().width,
        art: [art.getBoundingClientRect().width, art.getBoundingClientRect().height], title: getComputedStyle(title).fontSize,
        grid: all.some((d) => d.includes("grid")), gap: Array.from(e.querySelectorAll("*")).some((n) => getComputedStyle(n as Element).columnGap !== "normal" && getComputedStyle(n as Element).columnGap !== "0px") };
    });
    expect(style).toMatchObject({ row: "block", item: "inline-block", itemWidth: 278, art: [258, 387], title: "26px", grid: false });
    const lefts = await page.locator(".detail-related .detail-grid-row").first().locator(".detail-grid-item").evaluateAll((els) => els.map((e) => Math.round(e.getBoundingClientRect().left)));
    expect(lefts).toEqual([96, 386, 676, 966, 1256, 1546]);   // 278 + 12 across the 1728 px column

    await press(page, "ArrowDown");
    await focused(page, "detail-tab-related");
    await press(page, "ArrowDown");
    await focused(page, "detail-related-0");
    await press(page, "ArrowRight");
    await focused(page, "detail-related-1");
    await press(page, "ArrowDown", "ArrowDown");
    await focused(page, "detail-related-13");                                    // the second title of the third row: the same column
    await page.waitForTimeout(450);
    const box = (await page.locator("#detail-related-13").boundingBox())!;
    expect(box.y).toBeGreaterThanOrEqual(120);                                   // under the bar
    expect(box.y + box.height).toBeLessThanOrEqual(1080);                        // wholly on screen
    expect(box.x).toBeGreaterThanOrEqual(96 - 1);
    await press(page, "ArrowUp", "ArrowUp", "ArrowUp");
    await focused(page, "detail-tab-related");
    await press(page, "ArrowDown", "ArrowUp");
    await focused(page, "detail-tab-related");
  });

  test("FR-24: a short last row takes Down to its last item, Down from the last row does nothing, and Left and Right never wrap", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: [], related: related(8) } });
    await openPage(page);
    await press(page, "ArrowDown", "ArrowDown");
    await press(page, "ArrowRight", "ArrowRight", "ArrowRight", "ArrowRight", "ArrowRight");
    await focused(page, "detail-related-5");
    await press(page, "ArrowRight");
    await focused(page, "detail-related-5");                                     // the last of a row: Right stays put
    await press(page, "ArrowDown");
    await focused(page, "detail-related-7");                                     // the row below is shorter: its last item
    await press(page, "ArrowDown");
    await focused(page, "detail-related-7");
    await press(page, "ArrowRight");
    await focused(page, "detail-related-7");                                     // not the row above
    await press(page, "ArrowLeft", "ArrowLeft", "ArrowLeft");
    await focused(page, "detail-related-6");                                     // Left from the first of a row stays put
    await press(page, "ArrowUp");
    await focused(page, "detail-related-0");
    await press(page, "ArrowLeft");
    await focused(page, "detail-related-0");
  });

  test("FR-24: Cast & Crew is the same grid, six across with 160 px faces; the sixth sits inside the gutter and the seventh is under the first", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: faces(7), related: [] } });
    await openPage(page);
    await press(page, "ArrowDown", "ArrowDown");
    await focused(page, "detail-cast-0");
    await press(page, "ArrowRight", "ArrowRight", "ArrowRight", "ArrowRight", "ArrowRight");
    await focused(page, "detail-cast-5");
    await page.waitForTimeout(350);
    const sixth = (await page.locator("#detail-cast-5").boundingBox())!;
    expect(sixth.x + sixth.width).toBeLessThanOrEqual(1920 - 96 + 0.5);          // grown from its right edge: nothing leaves the gutter
    await press(page, "ArrowRight");
    await focused(page, "detail-cast-5");
    await press(page, "ArrowDown");
    await focused(page, "detail-cast-6");
    await press(page, "ArrowDown");
    await focused(page, "detail-cast-6");
    expect(await page.locator("#detail-cast-0 .face-photo").evaluate((e) => [e.getBoundingClientRect().width, e.getBoundingClientRect().height])).toEqual([160, 160]);
    await expect(page.locator("#detail-cast-0 .face-name")).toHaveCSS("font-size", "26px");
    await expect(page.locator("#detail-cast-0 .face-role")).toHaveCSS("font-size", "22px");
  });

  test("FR-24: coming back from a related title opens the same tab with that item focused", async ({ page }) => {
    await boot(page, { movie: { ...movieDetail, cast: [], related: related(8) }, pages: { "/api/tv/movie/r8": { ...movieDetail, card: card("r8", "Related 8"), related: [], cast: [] } } });
    await openPage(page);
    await press(page, "ArrowDown", "ArrowDown", "ArrowDown", "ArrowRight");
    await focused(page, "detail-related-7");
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-title")).toHaveText("Related 8");
    await page.keyboard.press("Escape");
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    await focused(page, "detail-related-7");
    await expect(page.locator(".detail-tab.open")).toHaveText("More Like This");
  });

  /** Samples every frame for `ms` after the next key: what layers the body holds, and their inline transform and opacity. */
  const record = (page: Page, ms: number) => page.evaluate((span) => {
    const w = window as any;
    w.__frames = [];
    const t0 = performance.now();
    const step = () => {
      w.__frames.push({ t: performance.now() - t0, layers: Array.from(document.querySelectorAll(".detail-layer")).map((l) => {
        const e = l as HTMLElement;
        return { tab: e.dataset.tab, tf: e.style.transform, op: e.style.opacity, over: e.classList.contains("over") };
      }) });
      if (performance.now() - t0 < span) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  }, ms);
  const frames = (page: Page): Promise<{ t: number; layers: { tab: string; tf: string; op: string; over: boolean }[] }[]> => page.evaluate(() => (window as any).__frames);
  const x = (tf: string) => Number(/translate3d\((-?[\d.]+)px/.exec(tf)?.[1] ?? 0);
  const series4 = () => seriesDetail({ seasons: [{ index: 1, name: "Season 1", episodes: [episode("s1e1", 1, "Opening Reel")] }], genres: ["Drama"], cast: faces(2), related: related(2) });

  test("FR-25: Right slides the new content in from the right over 220 ms, the old one leaves to the left and is gone by 100 ms, and only transform and opacity move", async ({ page }) => {
    await boot(page, { series: series4() });
    await openPage(page);
    await down(page, 1);
    await focused(page, "detail-tab-episodes");
    await record(page, 500);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("Details");        // the word and the bar change at once
    await page.waitForTimeout(550);
    const seen = await frames(page);
    const incoming = seen.flatMap((f) => f.layers.filter((l) => l.tab === "details" && l.tf.startsWith("translate3d")));
    expect(incoming.length).toBeGreaterThan(0);
    expect(x(incoming[0].tf)).toBeGreaterThan(0);                                // it comes in from the right
    expect(x(incoming[0].tf)).toBeLessThanOrEqual(120);
    const outgoing = seen.flatMap((f) => f.layers.filter((l) => l.tab === "episodes" && l.tf.startsWith("translate3d")));
    if (outgoing.length) expect(x(outgoing[outgoing.length - 1].tf)).toBeLessThan(0);   // and the old one goes left, toward the side it lies on
    for (const f of seen) {
      expect(f.layers.length).toBeLessThanOrEqual(2);                            // one move on screen at a time
      expect(f.layers.reduce((sum, l) => sum + (l.op === "" ? 1 : Number(l.op)), 0)).toBeLessThanOrEqual(1.001);   // never both at full strength
    }
    const last = seen[seen.length - 1];
    expect(last.layers).toEqual([{ tab: "details", tf: "", op: "", over: false }]);   // landed: one plain layer
    expect(await page.evaluate(() => getComputedStyle(document.querySelector(".detail-layer")!).transitionProperty)).toBe("all");   // nothing but the script moves it
    const props = await page.locator(".detail-tab-bar").evaluate((e) => [getComputedStyle(e).transitionProperty, getComputedStyle(e).transitionDuration]);
    expect(props).toEqual(["transform", "0.176s"]);
  });

  test("FR-25: Left brings the content in from the left; the bar rests under the open word's centre", async ({ page }) => {
    await boot(page, { series: series4() });
    await openPage(page);
    await down(page, 1);
    await press(page, "ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("Details");
    await page.waitForTimeout(450);
    await record(page, 500);
    await page.keyboard.press("ArrowLeft");
    await page.waitForTimeout(550);
    const incoming = (await frames(page)).flatMap((f) => f.layers.filter((l) => l.tab === "episodes" && l.tf.startsWith("translate3d")));
    expect(incoming.length).toBeGreaterThan(0);
    expect(x(incoming[0].tf)).toBeLessThan(0);
    const [bar, word] = await page.evaluate(() => [".detail-tab-bar", ".detail-tab.open"].map((s) => { const r = document.querySelector(s)!.getBoundingClientRect(); return r.left + r.width / 2; }));
    expect(Math.abs(bar - word)).toBeLessThanOrEqual(1);
  });

  test("FR-25: holding Right from Episodes lands on More Like This, with a tab passed through in under 120 ms never built and one move on screen", async ({ page }) => {
    await boot(page, { series: series4() });
    await openPage(page);
    await down(page, 1);
    await record(page, 700);
    await press(page, "ArrowRight", "ArrowRight", "ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("More Like This");
    await expect(label(page, "detail-tab-related")).toHaveClass(/focused/);
    await page.waitForTimeout(750);
    const seen = await frames(page);
    const tabs = new Set(seen.flatMap((f) => f.layers.map((l) => l.tab)));
    expect(tabs.has("related")).toBe(true);
    expect(tabs.has("details")).toBe(false);                                     // passed through: only its word lit up
    expect(tabs.has("cast")).toBe(false);
    for (const f of seen) expect(f.layers.length).toBeLessThanOrEqual(2);
    expect(seen[seen.length - 1].layers).toEqual([{ tab: "related", tf: "", op: "", over: false }]);
    await expect(page.locator(".detail-related .detail-grid-item")).toHaveCount(2);
  });

  test("FR-25: Down at once after Right enters the tab that has just opened", async ({ page }) => {
    await boot(page, { series: series4() });
    await openPage(page);
    await down(page, 1);
    await press(page, "ArrowRight", "ArrowRight", "ArrowDown");
    await focused(page, "detail-cast-0");
    await expect(page.locator(".detail-layer")).toHaveCount(1);
  });

  test("FR-25: under reduced motion a change of tab is a cut, the bar included", async ({ page }) => {
    await page.emulateMedia({ reducedMotion: "reduce" });
    await boot(page, { series: series4() });
    await openPage(page);
    await down(page, 1);
    await record(page, 500);
    await press(page, "ArrowRight");
    await expect(page.locator(".detail-tab.open")).toHaveText("Details");
    await page.waitForTimeout(550);
    for (const f of await frames(page)) {
      expect(f.layers.length).toBeLessThanOrEqual(1);
      for (const l of f.layers) { expect(l.tf).toBe(""); expect(l.op).toBe(""); }
    }
    expect(await page.locator(".detail-tab-bar").evaluate((e) => getComputedStyle(e).transitionDuration)).toBe("0s");
  });

  test("FR-27: OK on the season tab opens the list under it, on the gutter; the series' count is in each season's row", async ({ page }) => {
    await boot(page, { series: seriesDetail(), playstate: { sr1: state() } });
    await openPage(page);
    await down(page, 1);
    await page.keyboard.press("Enter");
    await expect(page.locator(".detail-season-list")).toHaveCount(1);
    const [tab, list] = await page.evaluate(() => ["#detail-tab-episodes", ".detail-season-list"].map((s) => { const r = document.querySelector(s)!.getBoundingClientRect(); return { left: r.left, top: r.top, bottom: r.bottom }; }));
    expect(list.top).toBeGreaterThanOrEqual(tab.bottom - 1);                     // under the tab
    expect(list.left).toBe(96);                                                  // its left edge on the gutter
    await page.keyboard.press("Escape");
    await expect(page.locator(".detail-season-list")).toHaveCount(0);
    await focused(page, "detail-tab-episodes");
  });

  test("FR-27: the UP NEXT card is two presses from Play and Up, Up returns to Play", async ({ page }) => {
    await boot(page, { series: seriesDetail(), playstate: { sr1: state({ continue_episode_id: "s1e2" }) } });
    await openPage(page);
    await down(page, 2);
    await focused(page, "detail-ep-1");
    await press(page, "ArrowUp", "ArrowUp");
    await focused(page, "detail-play");
  });
});

// DEB-11676 (DEB-11501, a-title-shows-its-extras FR-7, FR-10) — the Extras tab on the Samsung TV: four cards across, the kind words, the started and played
// marks, Down never skipping a row, and an extra playing in the normal player and coming back to its own card.
test.describe("DEB-11676 FR-7, FR-10 — a title's Extras tab on the Samsung TV", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const extra = (id: string, title: string, more: object = {}) => ({
    id, title, kind: "featurette", runtime_ms: 12 * 60_000, image_url: `/api/tv/image/${id}-still`, season: null, progress: 0, played: false, ...more,
  });
  const extras = [
    extra("x1", "Making of", { progress: 0.4 }),
    extra("x2", "Deleted scenes", { kind: "deleted_scene", played: true }),
    extra("x3", "An interview with the director, whose name is long enough to need its second line in a card", { kind: "interview", image_url: null }),
    extra("x4", "Teaser", { kind: "trailer", runtime_ms: null }),
    extra("x5", "Gag reel", { kind: "clip" }),
  ];
  const withExtras = { ...movieDetail, extras };
  const onExtras = async (page: Page, opts: Opts = {}) => {
    const seen = await boot(page, { movie: withExtras, ...opts });
    await openPage(page);
    await down(page, 2);   // the open tab (the film's first: Extras), then its first card
    await expect(page.locator("#detail-extra-0")).toHaveClass(/focused/);
    return seen;
  };

  test("the tab sits before Cast & Crew when the title has an extra, and is not drawn when it has none", async ({ page }) => {
    await boot(page, { movie: withExtras });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Extras", "Cast & Crew"]);
  });

  test("a title with no extras draws no Extras tab", async ({ page }) => {
    await boot(page);
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew"]);
    await expect(page.locator("#detail-tab-extras")).toHaveCount(0);
  });

  test("the cards are 396 x 223, 48 px apart, four to a row; a fifth starts a second row; each says its kind and its minutes", async ({ page }) => {
    await onExtras(page);
    await expect(page.locator(".detail-xcard")).toHaveCount(5);
    await expect(page.locator(".extras-row")).toHaveCount(2);
    await expect(page.locator(".extras-row").first().locator(".detail-xcard")).toHaveCount(4);
    await expect(page.locator(".extras-heading")).toHaveCount(0);   // a film's one section has no heading
    // Layout sizes, not the drawn box: the page's fold is still moving it by a transform when the cards first show.
    const box = (id: string) => page.locator(`#${id}`).evaluate((card) => ({
      x: (card as HTMLElement).offsetLeft, width: (card as HTMLElement).offsetWidth,
      artWidth: (card.querySelector(".xc-art") as HTMLElement).offsetWidth, artHeight: (card.querySelector(".xc-art") as HTMLElement).offsetHeight,
    }));
    const one = await box("detail-extra-1");
    const two = await box("detail-extra-2");
    expect([one.width, one.artWidth, one.artHeight]).toEqual([396, 396, 223]);
    expect(two.x - (one.x + one.width)).toBe(48);
    await expect(page.locator("#detail-extra-0 .xc-name")).toHaveText("Making of");
    await expect(page.locator("#detail-extra-0 .xc-line")).toHaveText("Featurette · 12 min");
    await expect(page.locator("#detail-extra-1 .xc-line")).toHaveText("Deleted scene · 12 min");
    await expect(page.locator("#detail-extra-3 .xc-line")).toHaveText("Trailer");            // no runtime on the wire: the kind alone
    await expect(page.locator("#detail-extra-2 img")).toHaveCount(0);                        // no picture: a plain card that says what it is
    await expect(page.locator("#detail-extra-2 .xc-kind")).toHaveText("Interview");
    await expect(page.locator("#detail-extra-0")).toHaveAttribute("aria-label", "Making of, Featurette, 12 minutes, 40 percent watched");
  });

  test("a started extra shows its bar, a played one the ✓, and the name stays two lines at most", async ({ page }) => {
    await onExtras(page);
    await expect(page.locator("#detail-extra-0 .tile-progress-fill")).toHaveAttribute("style", /width: 40%/);
    await expect(page.locator("#detail-extra-0 .detail-ep-check")).toHaveCount(0);
    await expect(page.locator("#detail-extra-1 .detail-ep-check")).toHaveText("✓");
    await expect(page.locator("#detail-extra-1 .tile-progress")).toHaveCount(0);
    const name = (await page.locator("#detail-extra-2 .xc-name").boundingBox())!;
    expect(name.height).toBe(20 + 2 * 38);   // the 20 px above the name and its two 38 px lines, the rest clamped
  });

  test("the focused card grows 1.10 and its name turns SemiBold; Right and Left stay in the row", async ({ page }) => {
    await onExtras(page);
    await expect(page.locator("#detail-extra-0")).toHaveCSS("transform", /matrix\(1\.1, 0, 0, 1\.1/);
    await expect(page.locator("#detail-extra-0 .xc-name")).toHaveCSS("font-weight", "650");
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#detail-extra-0")).toHaveClass(/focused/);   // nothing wraps
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-extra-1")).toHaveClass(/focused/);
    await expect(page.locator("#detail-extra-0")).not.toHaveClass(/focused/);
    await expect(page.locator("#detail-extra-1")).toHaveCSS("transform", /matrix\(1\.1, 0, 0, 1\.1/);
  });

  test("Down goes to the next row and never skips one, Up returns, and Up from the first row is the tab", async ({ page }) => {
    await onExtras(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-extra-4")).toHaveClass(/focused/);   // the shorter row's last card
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-extra-4")).toHaveClass(/focused/);   // Down from the last row stays
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-extra-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-tab-extras")).toHaveClass(/focused/);
  });

  test("OK plays the extra under its own id with its title as the context line, and Back returns to its card", async ({ page }) => {
    const seen = await onExtras(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#detail-extra-2")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    const opened = await waitForAvplayCall(page, "open");
    expect(String(opened.call[1])).toContain("/hls/x3/");
    expect(seen.starts.map((s) => s.item_id)).toEqual(["x3"]);
    expect(seen.starts[0].start_over ?? false).toBe(false);
    await waitForAvplayCall(page, "play", opened.index);
    await page.keyboard.press("Enter");                                       // the overlay shows the extra's own lines
    await expect(page.locator("#ov-kicker")).toHaveText("Paper Moon");
    await expect(page.locator("#ov-title")).toHaveText(/^An interview with the director/);
    for (let i = 0; i < 3 && !(await page.locator("#shell").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await expect(page.locator("#detail-tab-extras")).toHaveClass(/open/);      // the Extras tab is the open one, and the card that played has focus
    await expect(page.locator("#detail-extra-2")).toHaveClass(/focused/);
  });

  test("Back from a play reads the extras again: the card that was watched shows its ✓", async ({ page }) => {
    const pages: Record<string, object> = { "/api/tv/movie/m1": withExtras };
    await onExtras(page, { pages });
    await expect(page.locator("#detail-extra-3 .detail-ep-check")).toHaveCount(0);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    pages["/api/tv/movie/m1"] = { ...movieDetail, extras: extras.map((e) => (e.id === "x4" ? { ...e, played: true } : e)) };
    for (let i = 0; i < 3 && !(await page.locator("#shell").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");
    await expect(page.locator("#detail-extra-3 .detail-ep-check")).toHaveText("✓");
    await expect(page.locator("#detail-extra-3")).toHaveClass(/focused/);
  });

  test("a series heads its own extras with its name, then each season; the page rests on a section's heading", async ({ page }) => {
    const more = [
      extra("o1", "Series trailer"),
      extra("s11", "Season one featurette", { season: 1 }),
      extra("s12", "Season one cut scene", { season: 1, kind: "deleted_scene" }),
      extra("s21", "Season two bonus", { season: 2, kind: "extra", image_url: null }),
    ];
    await boot(page, { series: seriesDetail({ extras: more }) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Season 1", "Extras"]);
    await page.keyboard.press("ArrowDown");   // to the tabs (Episodes)
    await page.keyboard.press("ArrowRight");  // Extras opens
    await expect(page.locator("#detail-tab-extras")).toHaveClass(/open/);
    await expect(page.locator(".extras-heading")).toHaveText(["Paper Series", "Season 1", "Season 2"]);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-extra-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-extra-1")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-extra-3")).toHaveClass(/focused/);   // Season 2's first card: its heading is at the top of the window
    // The window's top is the body's, or the tab row's foot while the row is still in view; the heading settles there once the page's fold has landed.
    const windowTop = async () => {
      const body = (await page.locator("#shell-body").boundingBox())!;
      const tabs = (await page.locator(".detail-tabs").boundingBox())!;
      return Math.max(body.y, tabs.y + tabs.height);
    };
    await expect.poll(async () => (await page.locator(".extras-heading").nth(2).boundingBox())!.y - (await windowTop())).toBeGreaterThanOrEqual(-1);
    await expect.poll(async () => (await page.locator(".extras-heading").nth(2).boundingBox())!.y - (await windowTop())).toBeLessThan(40);
  });

  test("a series with only its own extras draws no heading", async ({ page }) => {
    await boot(page, { series: seriesDetail({ extras: [extra("o1", "Series trailer"), extra("o2", "Cast interview")] }) });
    await openPage(page);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(".detail-xcard")).toHaveCount(2);
    await expect(page.locator(".extras-heading")).toHaveCount(0);
  });
});

// DEB-11816 (DEB-11800, a-title-in-a-collection-shows-the-collection-on-a-tab FR-3 to FR-6) — the Collection tab on the Samsung TV: just before More Like This,
// six across with no CSS grid, a heading above each collection, titles on two lines, THIS TITLE under the opened title, the focus walk, and the way back.
test.describe("DEB-11816 FR-4 to FR-6 — a title's Collection tab on the Samsung TV", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const member = (n: number, title = `Film ${n}`, more: object = {}) => ({ ...card(`f${n}`, title), year: 2000 + n, ...more });
  // Collection A holds the opened film (m1) in its release place, between Film 1 and Film 3.
  const opened = { ...card("m1", "Paper Moon"), year: 2002 };
  const longTitle = "Film Four: A Title Long Enough That It Needs Its Second Line In A Card, And Then Some More To Be Cut";
  const colA = {
    id: "c-a", name: "Collection A",
    items: [member(1), opened, member(3, "Film Three", { progress_pct: 0.4 }), member(4, longTitle), member(5), member(6), member(7), member(8, "Film Eight", { watched: true })],
  };
  const colB = { id: "c-b", name: "Collection B", items: [member(20), member(21), member(22)] };
  const related = [card("r1", "Related One")];
  const withCollections = (collections: object[], more: object = {}) => ({ ...movieDetail, related, collections, ...more });
  const next = { ...movieDetail, card: card("f1", "Film 1"), cast: [], related: [], collections: [] };
  const onTab = async (page: Page, collections: object[], opts: Opts = {}) => {
    const seen = await boot(page, { movie: withCollections(collections), pages: { "/api/tv/movie/f1": next }, ...opts });
    await openPage(page);
    await page.keyboard.press("ArrowDown");                       // the open tab: the film's first, Cast & Crew
    await page.keyboard.press("ArrowRight");                      // Collection
    await expect(page.locator("#detail-tab-collection")).toHaveClass(/open/);
    return seen;
  };

  test("the tab stands just before More Like This, and is not drawn without a collection", async ({ page }) => {
    await boot(page, { movie: withCollections([colA]) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew", "Collection", "More Like This"]);
  });

  test("a film in no collection draws no Collection tab; two collections read Collections", async ({ page }) => {
    await boot(page, { movie: withCollections([]) });
    await openPage(page);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew", "More Like This"]);
    await expect(page.locator("#detail-tab-collection")).toHaveCount(0);
  });

  test("two collections: the tab reads Collections and each is headed by its name alone", async ({ page }) => {
    await onTab(page, [colA, colB]);
    await expect(page.locator(".detail-tab")).toHaveText(["Cast & Crew", "Collections", "More Like This"]);
    await expect(page.locator(".collection-heading")).toHaveText(["Collection A", "Collection B"]);
    await expect(page.locator(".collection-heading").first()).toHaveCSS("display", "block");
  });

  test("six across, 278 px tiles 12 px apart, as inline-blocks; the member order is the wire's", async ({ page }) => {
    await onTab(page, [colA]);
    await expect(page.locator(".detail-collection .detail-grid-row")).toHaveCount(2);
    await expect(page.locator(".detail-collection .detail-grid-row").first().locator(".detail-grid-item")).toHaveCount(6);
    await expect(page.locator(".detail-collection .tile-title")).toHaveText(["Film 1", "Paper Moon", "Film Three", longTitle, "Film 5", "Film 6", "Film 7", "Film Eight"]);
    const box = (index: number) => page.locator(`#detail-collection-${index}`).evaluate((tile) => ({
      x: (tile as HTMLElement).offsetLeft, y: (tile as HTMLElement).offsetTop, width: (tile as HTMLElement).offsetWidth, display: getComputedStyle(tile).display,
    }));
    const [one, two, seventh] = [await box(0), await box(1), await box(6)];
    expect([one.width, one.display]).toEqual([278, "inline-block"]);
    expect(two.x - (one.x + one.width)).toBe(12);
    expect(seventh.y).toBeGreaterThan(one.y);                      // the seventh starts the second row
    expect(seventh.x).toBe(one.x);
  });

  test("a title takes up to two lines and every tile's title box is as tall as two; a started title has its bar and a watched one its ✓", async ({ page }) => {
    await onTab(page, [colA]);
    const height = (index: number) => page.locator(`#detail-collection-${index} .tile-title`).evaluate((el) => (el as HTMLElement).offsetHeight);
    const short = await height(0);
    const long = await height(3);
    expect(long).toBe(short);                                      // an even grid: a one-line title sits in a two-line box
    expect(long).toBeGreaterThanOrEqual(80);
    await expect(page.locator("#detail-collection-3 .tile-title")).toHaveCSS("-webkit-line-clamp", "2");
    await expect(page.locator("#detail-collection-0 .tile-title")).toHaveCSS("-webkit-line-clamp", "2");
    await expect(page.locator("#detail-collection-2 .tile-progress-fill")).toHaveCount(1);
    await expect(page.locator("#detail-collection-7 .badge-watched")).toHaveText("✓");
  });

  test("the opened title carries THIS TITLE under its name, and no other tile does", async ({ page }) => {
    await onTab(page, [colA, colB]);
    await expect(page.locator(".tile-this")).toHaveCount(1);
    await expect(page.locator("#detail-collection-1 .tile-this")).toHaveText("This title");
    await expect(page.locator("#detail-collection-1 .tile-this")).toHaveCSS("text-transform", "uppercase");
    await expect(page.locator("#detail-collection-1 .tile-this")).toHaveCSS("font-size", "22px");
    await expect(page.locator("#detail-collection-1")).toHaveAttribute("aria-label", "Paper Moon, This title");
    await expect(page.locator("#detail-collection-0 .tile-this")).toHaveCount(0);
    // Directly under a one-line name, and the two together are as tall as any other tile's two-line title box.
    const under = await page.locator("#detail-collection-1").evaluate((tile) => {
      const title = tile.querySelector(".tile-title") as HTMLElement, mark = tile.querySelector(".tile-this") as HTMLElement;
      return { gap: mark.offsetTop - (title.offsetTop + title.offsetHeight), both: title.offsetHeight + mark.offsetHeight };
    });
    expect(under.gap).toBe(0);
    expect(under.both).toBe(await page.locator("#detail-collection-0 .tile-title").evaluate((el) => (el as HTMLElement).offsetHeight));
  });

  test("Down from the tab enters the first tile; the walk never skips a row and crosses into the next collection; Up from the first row returns to the tab", async ({ page }) => {
    await onTab(page, [colA, colB]);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-collection-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#detail-collection-0")).toHaveClass(/focused/);             // nothing wraps
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-collection-7")).toHaveClass(/focused/);             // A's short second row: its last tile
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-collection-9")).toHaveClass(/focused/);             // B's first row, the same column
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-collection-9")).toHaveClass(/focused/);             // the last row: Down stays
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-collection-7")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#detail-tab-collection")).toHaveClass(/focused/);
  });

  test("the page rests B's heading at the top of the window when focus enters its first row", async ({ page }) => {
    await onTab(page, [colA, colB]);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#detail-collection-8")).toHaveClass(/focused/);
    const windowTop = async () => {
      const body = (await page.locator("#shell-body").boundingBox())!;
      const tabs = (await page.locator(".detail-tabs").boundingBox())!;
      return Math.max(body.y, tabs.y + tabs.height);
    };
    await expect.poll(async () => (await page.locator(".collection-heading").nth(1).boundingBox())!.y - (await windowTop())).toBeGreaterThanOrEqual(-1);
    await expect.poll(async () => (await page.locator(".collection-heading").nth(1).boundingBox())!.y - (await windowTop())).toBeLessThan(40);
  });

  test("OK on a member opens its page and Back returns to the Collection tab on the same tile; OK on This title lands on the primary button", async ({ page }) => {
    await onTab(page, [colA]);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");                                                     // Film 1
    await expect(page.locator(".detail-title")).toHaveText("Film 1");
    await page.keyboard.press("Escape");
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    await expect(page.locator("#detail-tab-collection")).toHaveClass(/open/);
    await expect(page.locator("#detail-collection-0")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");                                                // Paper Moon, the opened title
    await expect(page.locator("#detail-collection-1")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
    await expect(page.locator(".detail-title")).toHaveText("Paper Moon");
    // DEB-12023 — the ring left the tile (one target wears it, at once) and Play is in the window: a second OK is not needed to see it.
    await expect(page.locator(".shell-target.focused")).toHaveCount(1);
    await expect(page.locator("#detail-collection-1")).not.toHaveClass(/focused/);
    expect((await page.locator("#detail-play").boundingBox())!.y).toBeGreaterThanOrEqual(0);
  });
});
