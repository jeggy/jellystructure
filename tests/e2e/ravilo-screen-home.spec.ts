import { test, expect, Page } from "@playwright/test";
import { deflateSync } from "node:zlib";
import { fakeAvPlayInitScript } from "./helpers/screen-cast";
import { paintedAt } from "./helpers/painted-at";

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";

const near = (got: number[], want: number[], by = 3) => got.every((v, i) => Math.abs(v - want[i]) <= by);

const card = (id: string, title: string) => ({
  id, kind: "MOVIE", title, year: 2024, genre: null, rating: null,
  poster_url: `/api/tv/image/${id}-poster`, backdrop_url: `/api/tv/image/${id}-backdrop`,
});

const homeFeed = {
  heroes: [{ item: card("hero-a", "Harbor Lights"), tagline_kicker: "Featured",
    backdrop_url: "/api/tv/image/hero-a-backdrop", logo_url: null, badge: null, synopsis: "A voyage begins." }],
  channels: [{ id: "forest", name: "Forest Stories", logo_url: "/api/tv/image/forest-logo",
    style: "TEXT", brand_color: null }],
  rows: [
    { id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [card("new-a", "Paper Moon")] },
    { id: "future", title: "Future Shelf", kind: "FUTURE_KIND", items: [card("future-a", "Copper River")] },
    { id: "continue", title: "Keep Watching", kind: "CONTINUE", items: [card("continue-a", "Blue Orchard")] },
  ],
  tile_shape: "SQUARE", hero_height_pct: 48, focus_detail: "none",
  live_tv_home: { on_now_row_position: 0 },
};

async function boot(page: Page, feed: object = homeFeed, fakeClock = false) {
  await page.route("**/api/tv/home", route => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(feed) }));
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
  });
  if (fakeClock) await page.clock.install();
  await page.goto(SCREEN_URL);
  await expect(page.locator("#shell-body .home-feed")).toBeVisible();
}

// DEB-5632 (DEB-5621 FR-5): a Continue Watching tile draws its progress bar only while show_continue_progress is true.
test.describe("Continue Watching progress follows show_continue_progress (DEB-5621 FR-5)", () => {
  const withProgress = { ...homeFeed, rows: [
    { id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [{ ...card("new-a", "Paper Moon"), progress_pct: 0.25 }] },
    { id: "continue", title: "Keep Watching", kind: "CONTINUE", items: [
      { ...card("continue-a", "Blue Orchard"), progress_pct: 0.4 }, { ...card("continue-b", "Red Meadow"), progress_pct: 0.7 }] },
  ] };
  const config = (page: Page, body: object, delayMs = 0) => page.route("**/api/tv/config", async route => {
    if (delayMs) await new Promise(resolve => setTimeout(resolve, delayMs));
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
  });

  test("true: every Continue Watching tile has its bar, and only those", async ({ page }) => {
    await config(page, { show_continue_progress: true });
    await boot(page, withProgress);
    await expect(page.locator("#home-row-1-tile-0 .tile-progress, #home-row-1-tile-1 .tile-progress")).toHaveCount(2);
    await expect(page.locator("#shell-body .tile-progress")).toHaveCount(2);
    await expect(page.locator("#home-row-1-tile-1 .tile-progress-fill")).toHaveAttribute("style", /width: 70%/);
  });

  // DEB-5852 (FR-4): Tile.kt's progress is 8 px, the accent violet over progressBg, drawn on the foot of the art.
  test("the bar is 8 px in the accent violet and sits on the art's last 8 px", async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    await config(page, { show_continue_progress: true });
    await boot(page, withProgress);
    const bar = page.locator("#home-row-1-tile-1 .tile-progress");
    await expect(bar).toHaveCSS("height", "8px");
    await expect(page.locator("#home-row-1-tile-1 .tile-progress-fill")).toHaveCSS("background-color", "rgb(123, 110, 240)");
    const [art, track] = await Promise.all([page.locator("#home-row-1-tile-1 .tile-art"), bar].map(l => l.evaluate(e => e.getBoundingClientRect().toJSON())));
    expect(Math.abs(track.bottom - art.bottom)).toBeLessThanOrEqual(1.5);
  });

  test("false: no tile has a bar", async ({ page }) => {
    await config(page, { show_continue_progress: false });
    await boot(page, withProgress);
    await expect(page.locator("#shell-body .home-heading")).toHaveText(["Collections", "New Arrivals", /^Keep Watching/]);   // FR-52: a two-item row carries its count
    await expect(page.locator("#home-row-1-tile-1")).toContainText("Red Meadow");
    await expect(page.locator("#shell-body .tile-progress")).toHaveCount(0);
  });

  test("false arriving after Home drew takes the bars off without a reload", async ({ page }) => {
    await config(page, { show_continue_progress: false }, 1_500);
    await boot(page, withProgress);
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await expect(page.locator("#shell-body .tile-progress")).toHaveCount(0, { timeout: 5_000 });
  });
});

test("Tizen Home draws server order, unknown kind as CUSTOM, and opens a channel feed (DEB-4658 FR-5)", async ({ page }) => {
  // DEB-9860 (FR-65): the channel's feed carries the whole rail, as `getChannelFeed` sends it.
  await page.route("**/api/tv/channel/forest", route => route.fulfill({
    status: 200, contentType: "application/json",
    body: JSON.stringify({ heroes: [], channels: homeFeed.channels, rows: [
      { id: "forest-row", title: "Forest Favorites", kind: "CUSTOM", items: [card("forest-a", "Moss House")] },
    ], tile_shape: "POSTER", hero_height_pct: 56, focus_detail: "none" }),
  }));
  await boot(page);
  await expect(page.locator(".home-hero")).toHaveCount(1);
  await expect(page.locator(".home-hero .hero-title")).toHaveText("Harbor Lights");
  const heroHeight = await page.locator(".home-hero").evaluate(element => element.getBoundingClientRect().height);
  expect(heroHeight).toBeCloseTo(page.viewportSize()!.height * 0.48, 0);
  await expect(page.locator("#shell-body .home-heading")).toHaveText([
    "Collections", "New Arrivals", "Future Shelf", "Keep Watching",
  ]);
  await expect(page.locator("#home-row-1-tile-0")).toContainText("Copper River");
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/tile-square/);
  await expect(page.locator("#home-row-2-tile-0")).toHaveClass(/tile-landscape/);
  await expect(page.locator("#shell-body [data-row=\"on_now\"]")).toHaveCount(0);
  await expect(page.locator("#shell-body .focus-detail")).toHaveCount(0);

  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell-body .home-heading")).toHaveText(["Forest Favorites"]);
  await expect(page.locator("#home-row-0-tile-0")).toContainText("Moss House");
  await expect(page.locator("#shell-body .home-channel")).toHaveCount(0);
  await page.keyboard.press("Escape");
  await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  // The title's page opened (its facts are not mocked, so it ends in DEB-4660's failure block, whichever title the backend's answer earns — the unmocked 401 is readable since DEB-6700; the loading state is a skeleton with no words, FR-20).
  await expect(page.locator("#shell-body .load-failure-title")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
});

// DEB-9860 (FR-65): a collection's page is Android TV's ChannelScreen — no channel buttons, its name in the bar, no tab current.
test.describe("Tizen a collection's page says which collection it is (DEB-9860 FR-65)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });   // the panel the bar is drawn for: a narrower page leaves the name no room
  const forest = { id: "forest", name: "Forest Stories", logo_url: null, style: "TEXT", brand_color: null };
  const meadow = { id: "meadow", name: "Meadow Evenings", logo_url: null, style: "TEXT", brand_color: null };
  const home = { ...homeFeed, channels: [forest, meadow] };
  const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
  /** The collection's feed as the server sends it: the whole rail beside its own hero and rows. */
  const channelFeed = (over: object = {}) => ({ heroes: [], channels: [forest, meadow], rows: [
    { id: "forest-row", title: "Forest Favorites", kind: "CUSTOM", items: [card("forest-a", "Moss House"), card("forest-b", "Fern Hollow")] },
  ], tile_shape: "POSTER", hero_height_pct: 56, focus_detail: "none", ...over });
  const context = (page: Page) => page.locator("#shell-context");

  /** Home, then Down to the Collections strip and OK on its first button. */
  async function openForest(page: Page, feed: object = channelFeed(), bootFeed: object = home) {
    await page.route("**/api/tv/channel/forest", route => json(route, 200, feed));
    await boot(page, bootFeed);
    await expect(context(page)).toBeHidden();
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
  }

  test("it draws no channel button, names itself in the bar with no tab current, and one Back is Home", async ({ page }) => {
    await openForest(page);
    await expect(page.locator("#shell-body .home-heading")).toHaveText([/^Forest Favorites/]);
    await expect(page.locator("#shell-body .home-channel")).toHaveCount(0);
    await expect(context(page)).toBeVisible();
    await expect(context(page)).toHaveText("· Forest Stories");
    await expect(page.locator(".shell-bar .cur")).toHaveCount(0);
    // Focus is on the collection's first tile, so a second OK opens a title, never the collection again.
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#shell-body .load-failure-title")).toBeVisible();   // the title's page (its facts are not mocked)
    await expect(context(page)).toBeHidden();
    await expect(page.locator("#nav-home")).toHaveClass(/cur/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    await expect(context(page)).toHaveText("· Forest Stories");
    await expect(page.locator(".shell-bar .cur")).toHaveCount(0);
    await page.keyboard.press("Escape");
    await expect(page.locator(".home-hero")).toHaveCount(1);   // Home, in one Back
    await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
    await expect(context(page)).toBeHidden();
    await expect(context(page)).toHaveText("");
    await expect(page.locator("#nav-home")).toHaveClass(/cur/);
  });

  test("a collection with a hero opens on its hero", async ({ page }) => {
    await openForest(page, channelFeed({ heroes: homeFeed.heroes }));
    await expect(page.locator(".home-hero .hero-title")).toHaveText("Harbor Lights");
    await expect(page.locator("#home-hero")).toHaveClass(/focused/);
    await expect(page.locator("#shell-body .home-channel")).toHaveCount(0);
    await expect(context(page)).toHaveText("· Forest Stories");
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  test("the name is in the bar while the feed loads, and on its failure", async ({ page }) => {
    let release!: () => void;
    const held = new Promise<void>(resolve => { release = resolve; });
    await page.route("**/api/tv/channel/forest", async route => { await held; await route.abort(); });
    await boot(page, home);
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.locator("#shell-body > .skeleton-home")).toBeVisible();
    await expect(context(page)).toHaveText("· Forest Stories");
    await expect(page.locator(".shell-bar .cur")).toHaveCount(0);
    release();
    await expect(page.locator("#shell-body .load-failure")).toBeVisible();
    await expect(context(page)).toHaveText("· Forest Stories");
  });

  test("an empty collection says so, with focus on the bar", async ({ page }) => {
    await openForest(page, channelFeed({ rows: [{ id: "forest-row", title: "Forest Favorites", kind: "CUSTOM", items: [] }] }));
    await expect(page.locator("#shell-body .browse-empty")).toHaveText("Nothing in this collection yet.");
    await expect(page.locator("#shell-body .home-heading")).toHaveCount(0);
    await expect(page.locator("#shell-body .shell-target")).toHaveCount(0);
    await expect(context(page)).toHaveText("· Forest Stories");
    await expect(page.locator("#nav-home")).toHaveClass(/focused/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
  });

  test("the name is PageContextLabel at 2 px per dp, moves no tab, and a long one ends before the viewer's face", async ({ page }) => {
    const long = { ...forest, name: "Stories from the Forest and the Meadow and the Harbour and the Hills beyond the Old Stone Bridge at Dusk" };
    const left = (id: string) => page.locator(id).evaluate(el => el.getBoundingClientRect().left);
    await page.route("**/api/tv/channel/forest", route => json(route, 200, channelFeed()));
    await boot(page, { ...home, channels: [long, meadow] });
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    const label = context(page);
    await expect(label).toHaveText(`· ${long.name}`);
    await expect(label).toHaveCSS("font-size", "32px");
    await expect(label).toHaveCSS("font-weight", "600");
    await expect(label).toHaveCSS("color", "rgb(174, 180, 203)");
    await expect(label).toHaveCSS("white-space", "nowrap");
    await expect(label).toHaveCSS("text-overflow", "ellipsis");
    // The tabs and the face stand where they stand with no name beside them.
    const [search, face] = [await left("#nav-search"), await left("#nav-profile")];
    await label.evaluate(el => { (el as HTMLElement).style.display = "none"; });
    expect(await left("#nav-search")).toBe(search);
    expect(await left("#nav-profile")).toBe(face);
    await label.evaluate(el => { (el as HTMLElement).style.display = ""; });
    expect(await page.locator("#nav-profile").evaluate(el => el.getBoundingClientRect().width)).toBe(80);
    const box = await label.evaluate(el => ({ right: el.getBoundingClientRect().right, left: el.getBoundingClientRect().left, cut: el.scrollWidth > el.clientWidth }));
    expect(box.cut).toBe(true);
    expect(box.left).toBeGreaterThan(await page.locator("#nav-search").evaluate(el => el.getBoundingClientRect().right));
    expect(box.right).toBeLessThanOrEqual(await left("#nav-profile"));
  });
});

test("Tizen Home delays distant artwork and keeps at most 60 tile images (DEB-4658 FR-14)", async ({ page }) => {
  // DEB-5693 FR-62: a tile whose image fails draws its letters, so these tiles are given pictures to keep.
  await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  const rows = Array.from({ length: 10 }, (_, row) => ({
    id: `row-${row}`, title: `Shelf ${row}`, kind: "CUSTOM",
    items: Array.from({ length: 12 }, (_, tile) => card(`r${row}-t${tile}`, `Story ${row}-${tile}`)),
  }));
  await boot(page, { heroes: homeFeed.heroes, channels: [], rows, tile_shape: "POSTER", hero_height_pct: 48 });
  const sourced = page.locator("#shell-body .tile-art img[src]");
  const before = await sourced.count();
  expect(before).toBeGreaterThan(0);
  expect(before).toBeLessThanOrEqual(60);
  await expect(page.locator("#home-row-9-tile-0 img[src]")).toHaveCount(0);
  for (let i = 0; i < 10; i++) await page.keyboard.press("ArrowDown");
  await expect(page.locator("#shell-body .home-tile.focused")).toHaveAttribute("data-row", "row-9");
  expect(await page.locator("#shell-body [data-row=\"row-9\"] img[src]").count()).toBeGreaterThan(0);
  expect(await sourced.count()).toBeLessThanOrEqual(60);
});

test("Tizen Home gives deep focused artwork priority in dense rows (DEB-4729, DEB-4658 FR-14)", async ({ page }) => {
  // DEB-5693 FR-62: a tile whose image fails draws its letters, so these tiles are given pictures to keep.
  await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  const rows = Array.from({ length: 20 }, (_, row) => ({
    id: `row-${row}`, title: `Shelf ${row}`, kind: "CUSTOM",
    items: Array.from({ length: 30 }, (_, tile) => card(`r${row}-t${tile}`, `Story ${row}-${tile}`)),
  }));
  await boot(page, { heroes: homeFeed.heroes, channels: [], rows, tile_shape: "POSTER", hero_height_pct: 48 });
  for (let i = 0; i < rows.length; i++) await page.keyboard.press("ArrowDown");
  const focused = page.locator("#shell-body .home-tile.focused");
  await expect(focused).toHaveAttribute("data-row", "row-19");
  await expect(focused.locator(".tile-art img[src]")).toHaveCount(1);
  expect(await page.locator("#shell-body .tile-art img[src]").count()).toBeLessThanOrEqual(60);
});

test("Tizen Up/Down visits a one-tile Continue Watching row before the long row below it, and Up returns (DEB-4888, DEB-4654 FR-4)", async ({ page }) => {
  // Home lands on the hero, which is centred; the one-tile Continue row sits far to its left. The old nearest-distance
  // pick weighed the sideways gap double and went straight past the short row to a tile of the long one.
  const feed = {
    heroes: homeFeed.heroes, channels: [],
    rows: [
      { id: "continue", title: "Keep Watching", kind: "CONTINUE", items: [card("continue-a", "Blue Orchard")] },
      { id: "long", title: "Long Shelf", kind: "CUSTOM",
        items: Array.from({ length: 14 }, (_, tile) => card(`long-${tile}`, `Story ${tile}`)) },
      { id: "after", title: "After Shelf", kind: "CUSTOM", items: [card("after-a", "Tail Light")] },
    ],
    tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
  };
  await boot(page, feed);
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);

  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#shell-body .home-tile.focused")).toHaveAttribute("data-row", "row-1");
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-row-2-tile-0")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#shell-body .home-tile.focused")).toHaveAttribute("data-row", "row-1");
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
});

test("Tizen Down from the hero lands on the leftmost tile of a first row wider than the screen (DEB-5487, FR-40)", async ({ page }) => {
  const feed = {
    heroes: homeFeed.heroes, channels: [],
    rows: [
      { id: "wide", title: "Wide Shelf", kind: "CUSTOM",
        items: Array.from({ length: 30 }, (_, tile) => card(`wide-${tile}`, `Story ${tile}`)) },
      { id: "after", title: "After Shelf", kind: "CUSTOM", items: [card("after-a", "Tail Light")] },
    ],
    tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
  };
  await boot(page, feed);
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
});

test("Tizen every on-screen tile keeps its poster while focus moves along a row (DEB-5487, FR-42)", async ({ page }) => {
  // DEB-5693 FR-62: a tile whose image fails draws its letters, so these tiles are given pictures to keep.
  await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  const rows = Array.from({ length: 4 }, (_, row) => ({
    id: `row-${row}`, title: `Shelf ${row}`, kind: "CUSTOM",
    items: Array.from({ length: 30 }, (_, tile) => card(`r${row}-t${tile}`, `Story ${row}-${tile}`)),
  }));
  await boot(page, { heroes: homeFeed.heroes, channels: [], rows, tile_shape: "POSTER", hero_height_pct: 48 });
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#shell-body .home-tile.focused")).toHaveAttribute("data-row", "row-1");
  for (let i = 0; i < 10; i++) await page.keyboard.press("ArrowRight");
  await expect(page.locator("#home-row-1-tile-10")).toHaveClass(/focused/);
  const bare = await page.evaluate(() => {
    const w = window.innerWidth, h = window.innerHeight;
    return Array.from(document.querySelectorAll("#shell-body .tile-art")).filter(art => {
      const r = art.getBoundingClientRect();
      return r.width > 0 && r.height > 0 && r.right > 0 && r.left < w && r.bottom > 0 && r.top < h && !art.querySelector("img[src]");
    }).length;
  });
  expect(bare).toBe(0);
  expect(await page.locator("#shell-body .tile-art img[src]").count()).toBeLessThanOrEqual(60);
});

// DEB-5487 FR-39/FR-41 — where the feed rests and how rails and tiles move. A tile's layout top is its rect with the grow undone.
const LINE_PX = 248;
const layoutTop = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
  const rect = element.getBoundingClientRect();
  return rect.top + (rect.height - (element as HTMLElement).offsetHeight) / 2;
});
const layoutLeft = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
  const rect = element.getBoundingClientRect();
  return rect.left + (rect.width - (element as HTMLElement).offsetWidth) / 2;
});
const layoutRight = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
  const rect = element.getBoundingClientRect();
  return rect.right - (rect.width - (element as HTMLElement).offsetWidth) / 2;
});
const trackShift = (page: Page, row: number) => page.locator(`#home-row-${row}-tile-0`).evaluate(
  tile => new DOMMatrix(getComputedStyle(tile.parentElement!).transform).m41);
async function onTheLine(page: Page, selector: string) {
  await expect.poll(async () => Math.abs(await layoutTop(page, selector) - LINE_PX), { timeout: 4000 }).toBeLessThanOrEqual(2);
}
const wideFeed = (rows: number, tiles: number, shape = "POSTER") => ({
  heroes: homeFeed.heroes, channels: [],
  rows: Array.from({ length: rows }, (_, row) => ({
    id: `row-${row}`, title: `Shelf ${row}`, kind: "CUSTOM",
    items: Array.from({ length: tiles }, (_, tile) => card(`r${row}-t${tile}`, `Story ${row}-${tile}`)),
  })),
  tile_shape: shape, hero_height_pct: 48, focus_detail: "none",
});

test("Tizen the focused row rests 248 px from the top, the last row too, and the hero brings the feed back (DEB-5487, FR-39)", async ({ page }) => {
  await boot(page, wideFeed(5, 8));
  const heroTop = await page.locator("#home-hero").evaluate(element => element.getBoundingClientRect().top);
  for (let row = 0; row < 5; row++) {
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#shell-body .home-tile.focused")).toHaveAttribute("data-row", `row-${row}`);
    await onTheLine(page, `#home-row-${row}-tile-0`);
    expect(await page.locator("#shell-body").evaluate(body => body.scrollTop)).toBe(0);
  }
  // The row above rests on the line again, and the way back to the hero is the feed at its top.
  await page.keyboard.press("ArrowUp");
  await onTheLine(page, "#home-row-3-tile-0");
  for (let row = 3; row > 0; row--) await page.keyboard.press("ArrowUp");
  await expect(page.locator("#home-row-0-tile-0, #shell-body .home-tile.focused[data-row=\"row-0\"]").first()).toHaveClass(/focused/);
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
  await expect.poll(() => page.locator("#home-hero").evaluate(element => element.getBoundingClientRect().top), { timeout: 4000 }).toBeCloseTo(heroTop, 0);
});

test("Tizen the feed moves by a 220 ms transform, never by scrolling, and a key mid-move goes on from where it is (DEB-5487, FR-39)", async ({ page }) => {
  await boot(page, wideFeed(5, 8));
  const feed = page.locator(".home-feed");
  expect(await feed.evaluate(element => getComputedStyle(element).transitionDuration)).toBe("0.22s");
  expect(await feed.evaluate(element => getComputedStyle(element).transitionTimingFunction)).toBe("cubic-bezier(0.22, 0.61, 0.36, 1)");
  expect(await page.locator("#shell-body").evaluate(body => getComputedStyle(body).overflowY)).toBe("hidden");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-row-3-tile-0")).toHaveClass(/focused/);
  await onTheLine(page, "#home-row-3-tile-0");
  expect(await page.locator("#shell-body").evaluate(body => body.scrollTop)).toBe(0);
});

test("Tizen the focused tile grows to 1.10 and the tile it left goes back (DEB-5487, FR-41)", async ({ page }) => {
  await boot(page, wideFeed(2, 8));
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-row-0-tile-0")).toHaveCSS("transform", "matrix(1.1, 0, 0, 1.1, 0, 0)");
  await expect(page.locator("#home-row-0-tile-1")).toHaveCSS("transform", "none");
  await page.keyboard.press("ArrowRight");
  await expect(page.locator("#home-row-0-tile-1")).toHaveCSS("transform", "matrix(1.1, 0, 0, 1.1, 0, 0)");
  await expect(page.locator("#home-row-0-tile-0")).toHaveCSS("transform", "none");
  expect(await page.locator("#home-row-0-tile-1").evaluate(element => getComputedStyle(element).transitionDuration)).toBe("0.15s");   // DEB-11331 (FR-11): 150 ms
});

// DEB-9862 amended the end: the tile rests with the row's 96 px gutter on its right, as at the start, never against the screen's edge.
test("Tizen a rail moves only when the new tile would rest in a gutter or past it, and keeps the 96 px gutter beside it at both ends (DEB-5487, FR-41; DEB-9862)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });   // DEB-5852: the page the widget draws, where five tiles show
  await boot(page, wideFeed(2, 20));
  await page.keyboard.press("ArrowDown");
  const width = page.viewportSize()!.width;
  // Tiles that rest between the gutters do not move the rail.
  for (let i = 1; i <= 4; i++) {
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(`#home-row-0-tile-${i}`)).toHaveClass(/focused/);
    await page.waitForTimeout(300);
    expect(await trackShift(page, 0)).toBe(0);
  }
  // Right until a tile would rest past the end gutter: the rail moves, and the tile rests with the gutter on its right.
  let tile = 4;
  while (await trackShift(page, 0) === 0 && tile < 19) {
    tile++;
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(`#home-row-0-tile-${tile}`)).toHaveClass(/focused/);
    await page.waitForTimeout(350);
  }
  expect(await trackShift(page, 0)).toBeLessThan(0);
  const box = await page.locator(`#home-row-0-tile-${tile}`).evaluate(element => {
    const rect = element.getBoundingClientRect();
    return { left: rect.left, right: rect.right };
  });
  expect(await layoutRight(page, `#home-row-0-tile-${tile}`)).toBeCloseTo(width - 96, 0);   // the rail moved to the gutter and no further
  expect(box.right).toBeLessThan(width - 64);             // DEB-5852 FR-3: the ring is drawn inside the tile, and the grown tile stays inside the gutter
  // Left onto a tile that rests between the gutters: the rail stays where it is.
  const shifted = await trackShift(page, 0);
  tile--;
  await page.keyboard.press("ArrowLeft");
  await expect(page.locator(`#home-row-0-tile-${tile}`)).toHaveClass(/focused/);
  await page.waitForTimeout(350);
  expect(await trackShift(page, 0)).toBe(shifted);
  // Left until a tile is cut at the start: the rail moves and that tile comes to the 96 px gutter.
  let moved = false;
  for (let i = 0; i < 19 && !moved; i++) {
    tile--;
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator(`#home-row-0-tile-${tile}`)).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    moved = await trackShift(page, 0) !== shifted;
  }
  expect(moved).toBe(true);
  expect(await layoutLeft(page, `#home-row-0-tile-${tile}`)).toBeCloseTo(96, 0);
});

// DEB-9862 (FR-41 amended) — QA's walk on the lab emulator: the tile at the end of a row was drawn against the right edge of the screen.
test("Tizen the last tile of a row rests with the row's 96 px gutter on its right, as its first tile does on its left (DEB-9862, FR-41)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await boot(page, wideFeed(2, 20));
  await page.keyboard.press("ArrowDown");
  expect(await layoutLeft(page, "#home-row-0-tile-0")).toBeCloseTo(96, 0);
  for (let tile = 1; tile <= 19; tile++) {
    await page.keyboard.press("ArrowRight");
    await expect(page.locator(`#home-row-0-tile-${tile}`)).toHaveClass(/focused/);
  }
  await expect.poll(() => layoutRight(page, "#home-row-0-tile-19"), { timeout: 4000 }).toBeCloseTo(1920 - 96, 0);
  // The grown tile is drawn inside the gutter, clear of the edge a set's overscan cuts.
  await expect(page.locator("#home-row-0-tile-19")).toHaveCSS("transform", "matrix(1.1, 0, 0, 1.1, 0, 0)");
  expect(await page.locator("#home-row-0-tile-19").evaluate(element => element.getBoundingClientRect().right)).toBeLessThan(1920 - 64);
  // The row under it did not move: each rail rests by its own focus.
  expect(await trackShift(page, 1)).toBe(0);
});

// DEB-5852 (FR-1) — every shell length is Android TV's dp at 2 px per dp, on the 1920 x 1080 page.
test.describe("Tizen Home draws Android TV's sizes at 2 px per dp (DEB-5852, FR-1)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const box = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
    const style = getComputedStyle(element);
    return { width: (element as HTMLElement).offsetWidth, height: (element as HTMLElement).offsetHeight, radius: style.borderTopLeftRadius, font: style.fontSize };
  });

  test("a poster tile is 310 x 464 with 24 px corners, and five show across", async ({ page }) => {
    await boot(page, wideFeed(2, 12));
    const art = await box(page, "#home-row-0-tile-0 .tile-art");
    expect(art).toMatchObject({ width: 310, height: 464, radius: "24px" });
    const across = await page.locator("#home-row-0-tile-0").evaluate(first => {
      const tiles = Array.from(first.parentElement!.children) as HTMLElement[];
      return tiles.filter(tile => tile.getBoundingClientRect().right <= window.innerWidth).length;
    });
    expect(across).toBeGreaterThanOrEqual(5);
    expect(across).toBeLessThanOrEqual(6);
  });

  test("the hero's type is HeroCarousel's at 2 px per dp: title 68 / 80, synopsis 28 / 40, kicker 22", async ({ page }) => {
    await boot(page, wideFeed(1, 3));
    const hero = page.locator("#home-hero .hero-slide.on");
    await expect(hero.locator(".hero-title")).toHaveCSS("font-size", "68px");
    await expect(hero.locator(".hero-title")).toHaveCSS("line-height", "80px");
    await expect(hero.locator(".hero-synopsis")).toHaveCSS("font-size", "28px");
    await expect(hero.locator(".hero-synopsis")).toHaveCSS("line-height", "40px");
    await expect(hero.locator(".hero-kicker")).toHaveCSS("font-size", "22px");
  });

  // DEB-6627 — .home-hero img { object-fit: cover } (0,1,1) beat .hero-logo { contain } (0,1,0), so a 670 x 300 logo was drawn in 600 x 160 with its top cut off.
  test("the hero logo is drawn whole: object-fit contain, inside 600 x 160 (DEB-6627)", async ({ page }) => {
    await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
    const hero = { ...homeFeed.heroes[0], logo_url: "/api/tv/image/hero-a-logo" };
    await boot(page, { ...wideFeed(1, 3), heroes: [hero] });
    const logo = page.locator("#home-hero .hero-slide.on .hero-logo");
    await expect(logo).toHaveCount(1);
    await expect(logo).toHaveCSS("object-fit", "contain");
    const size = await logo.evaluate(element => ({ width: (element as HTMLElement).offsetWidth, height: (element as HTMLElement).offsetHeight }));
    expect(size.width).toBeLessThanOrEqual(600);
    expect(size.height).toBeLessThanOrEqual(160);
    await expect(page.locator("#home-hero .hero-slide.on .hero-art img")).toHaveCSS("object-fit", "cover");
  });

  test("a landscape tile is 512 x 288, a square tile 360 x 360", async ({ page }) => {
    await boot(page, wideFeed(1, 4, "LANDSCAPE"));
    expect(await box(page, "#home-row-0-tile-0 .tile-art")).toMatchObject({ width: 512, height: 288, radius: "24px" });
  });

  test("a square tile is 360 x 360", async ({ page }) => {
    await boot(page, wideFeed(1, 4, "SQUARE"));
    expect(await box(page, "#home-row-0-tile-0 .tile-art")).toMatchObject({ width: 360, height: 360 });
  });

  test("a tile title is 36 px, a row heading 32 px, the rail gap 32 px, the gutter 96 px", async ({ page }) => {
    await boot(page, wideFeed(2, 8));
    expect((await box(page, "#home-row-0-tile-0 .tile-title")).font).toBe("36px");
    expect((await box(page, ".home-heading >> nth=0")).font).toBe("32px");
    const [first, second] = await page.locator("#home-row-0-tile-0, #home-row-0-tile-1").evaluateAll(
      tiles => tiles.map(tile => (tile as HTMLElement).offsetLeft));
    expect(second - first).toBe(310 + 32);
    expect(await layoutLeft(page, "#home-row-0-tile-0")).toBeCloseTo(96, 0);
  });

  // The hero's backdrop is asked for too; only the row's tiles (r0-t*) say what a tile asks for.
  const tileImages = async (page: Page, shape: string) => {
    const asked: string[] = [];
    await page.route(/\/api\/tv\/image\//, route => { asked.push(route.request().url()); return route.abort(); });
    await boot(page, wideFeed(1, 3, shape));
    await expect.poll(() => asked.filter(url => url.includes("r0-t")).length).toBeGreaterThan(0);
    return asked.filter(url => url.includes("r0-t"));
  };

  test("a landscape tile asks the proxy for w=640 (R96, Android TV's own width)", async ({ page }) => {
    const asked = await tileImages(page, "LANDSCAPE");
    expect(asked.every(url => /-backdrop\?w=640$/.test(url))).toBe(true);
  });

  test("a poster tile asks for the poster as it is, no width", async ({ page }) => {
    const asked = await tileImages(page, "POSTER");
    expect(asked.every(url => /-poster$/.test(url))).toBe(true);
  });
});

// DEB-5852 (FR-3) — the focus ring is Android TV's: 6 px inside the edge, a glow, one ::after layer that only fades.
test.describe("Tizen the focus ring is Android TV's and moves by opacity only (DEB-5852, FR-3)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const ring = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
    const style = getComputedStyle(element, "::after");
    return { opacity: style.opacity, shadow: style.boxShadow, radius: style.borderTopLeftRadius, property: style.transitionProperty,
      duration: style.transitionDuration, timing: style.transitionTimingFunction, content: style.content };
  });
  const INSIDE_6 = /inset/;

  test("a focused tile shows a 6 px inside ring and no glow; the layer is the same when it is not, only opacity differs", async ({ page }) => {
    await boot(page, wideFeed(2, 8));
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    const focused = await ring(page, "#home-row-0-tile-0 .tile-frame");
    const resting = await ring(page, "#home-row-0-tile-1 .tile-frame");
    expect(focused.opacity).toBe("1");
    expect(resting.opacity).toBe("0");
    expect(focused.shadow).toBe(resting.shadow);                      // drawn once: no shadow is animated
    expect(focused.shadow).toMatch(INSIDE_6);
    expect(focused.shadow).toContain("rgb(142, 130, 255) 0px 0px 0px 6px inset");
    expect(focused.shadow).toBe("rgb(142, 130, 255) 0px 0px 0px 6px inset");        // DEB-11331 (DEB-11324 FR-7, FR-11): the one line, and the 48 px glow is gone
    expect(focused.shadow).not.toContain("48px");
    expect(focused.radius).toBe("24px");
    // Only opacity fades on the ring, only transform moves on the tile, each over 150 ms on EASE.
    expect([focused.property, focused.duration, focused.timing]).toEqual(["opacity", "0.15s", "cubic-bezier(0.22, 0.61, 0.36, 1)"]);
    const tile = await page.locator("#home-row-0-tile-0").evaluate(e => ({ property: getComputedStyle(e).transitionProperty, duration: getComputedStyle(e).transitionDuration }));
    expect(tile).toEqual({ property: "transform", duration: "0.15s" });
    // The old outside box-shadow ring is gone from the art itself.
    expect(await page.locator("#home-row-0-tile-0 .tile-art").evaluate(e => getComputedStyle(e).boxShadow)).toBe("none");
  });

  test("focus moves: the ring leaves one tile and arrives on the next, with only opacity changing", async ({ page }) => {
    await boot(page, wideFeed(2, 8));
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-tile-1")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    expect((await ring(page, "#home-row-0-tile-1 .tile-frame")).opacity).toBe("1");
    expect((await ring(page, "#home-row-0-tile-0 .tile-frame")).opacity).toBe("0");
  });

  test("a focused channel card keeps its colours and takes the picture line, grown 1.10 (DEB-11936, DEB-11932 FR-14)", async ({ page }) => {
    await boot(page, homeFeed);
    const channel = page.locator("#home-channel-0");
    const look = () => channel.evaluate(e => { const s = getComputedStyle(e), a = getComputedStyle(e, "::after"), img = e.querySelector("img");
      return { background: s.backgroundColor + " " + s.backgroundImage, color: s.color, transform: s.transform, origin: s.transformOrigin,
        imgFilter: img ? getComputedStyle(img).filter : "none", opacity: a.opacity, shadow: a.boxShadow, radius: a.borderTopLeftRadius, content: a.content }; });
    const rest = await look();
    expect(rest.opacity).toBe("0");
    for (let i = 0; i < 5 && !(await channel.getAttribute("class"))!.includes("focused"); i++) await page.keyboard.press("ArrowDown");
    await expect(channel).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    const focused = await look();
    expect(focused.background).toBe(rest.background);                 // the brand fill is not replaced by a face
    expect(focused.color).toBe(rest.color);                           // the name is not re-inked
    expect(focused.imgFilter).toBe("none");                           // the logo is not tinted
    expect(focused).toMatchObject({ opacity: "1", transform: "matrix(1.1, 0, 0, 1.1, 0, 0)", radius: "26px" });
    expect(focused.shadow).toMatch(/rgb\(142, 130, 255\).*inset|inset.*rgb\(142, 130, 255\)/);
    expect(focused.shadow).toContain("6px");
    expect(focused.origin.startsWith("0px")).toBe(true);              // the first card grows away from the gutter
  });

  test("a channel card keeps its inline brand fill in focus, and the line is the deep shade only on a light fill (DEB-11936, DEB-11932 FR-14)", async ({ page }) => {
    const gradient = "linear-gradient(135deg, #c2185b, #4a148c)";
    await boot(page, { ...homeFeed, channels: [
      { id: "forest", name: "Forest Stories", logo_url: "/api/tv/image/forest-logo", style: "TEXT", brand_color: gradient },
      { id: "meadow", name: "Meadow", logo_url: null, style: "TEXT", brand_color: "#123456" },
      { id: "snow", name: "Snow", logo_url: null, style: "TEXT", brand_color: "#f0f0f0" },
      { id: "plain", name: "Plain", logo_url: null, style: "TEXT", brand_color: null },
    ] });
    const cards = [0, 1, 2, 3].map(i => page.locator(`#home-channel-${i}`));
    for (let i = 0; i < 5 && !(await cards[0].getAttribute("class"))!.includes("focused"); i++) await page.keyboard.press("ArrowDown");
    await expect(cards[0]).toHaveClass(/focused/);
    const paint = (l: typeof cards[0]) => l.evaluate(e => { const s = getComputedStyle(e); return { color: s.backgroundColor, image: s.backgroundImage }; });
    for (let i = 0; i < 3; i++) {
      await page.waitForTimeout(350);
      if (i === 0) expect((await paint(cards[0])).image).toContain("linear-gradient");
      if (i === 1) expect(await paint(cards[1])).toEqual({ color: "rgb(18, 52, 86)", image: "none" });
      if (i === 2) expect(await paint(cards[2])).toEqual({ color: "rgb(240, 240, 240)", image: "none" });
      await page.keyboard.press("ArrowRight");
      await expect(cards[i + 1]).toHaveClass(/focused/);
    }
    await page.waitForTimeout(350);
    await expect(cards[0]).not.toHaveClass(/ring-deep/);              // a dark gradient and a dark solid keep #8e82ff
    await expect(cards[1]).not.toHaveClass(/ring-deep/);
    await expect(cards[2]).toHaveClass(/ring-deep/);                  // a light solid takes #6b5cff
    await expect(cards[3]).not.toHaveClass(/ring-deep/);              // no brand colour: the dark default card
    const line = (l: typeof cards[0]) => l.evaluate(e => getComputedStyle(e, "::after").boxShadow);
    expect(await line(cards[2])).toContain("rgb(107, 92, 255)");
    expect(await line(cards[1])).toContain("rgb(142, 130, 255)");
    // The pixels: 3 px in from the card's left edge is the line, 20 px in is its own fill (the dark card is focused-by-neighbour at rest, so read it by focusing it).
    const at = async (l: typeof cards[0], dx: number) => { const b = (await l.boundingBox())!; return paintedAt(page, b.x + dx, b.y + b.height / 2); };
    expect(near(await at(cards[3], 3), [142, 130, 255]), "the plain card's line").toBe(true);   // focused last: cards[3]
    await page.keyboard.press("ArrowLeft");
    await expect(cards[2]).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    expect(near(await at(cards[2], 3), [107, 92, 255]), "the light card's line is #6b5cff").toBe(true);
    expect(near(await at(cards[2], 22), [240, 240, 240]), "the light card's fill").toBe(true);
    await page.keyboard.press("ArrowLeft");
    await expect(cards[1]).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    expect(near(await at(cards[1], 3), [142, 130, 255]), "the dark card's line is #8e82ff").toBe(true);
    expect(near(await at(cards[1], 22), [18, 52, 86]), "the dark card's fill").toBe(true);
  });
});

// DEB-5852 (FR-4) — Android TV's text inks on the shell.
test("Tizen the shell's text is Android TV's inks: a heading and a focused title #F3F4FB, a caption #AEB4CB", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await boot(page, { ...wideFeed(2, 6), rows: wideFeed(2, 6).rows.map(row => ({ ...row, items: row.items.map(item => ({ ...item, next_up_label: "Up next" })) })) });
  expect(await page.locator(".home-heading").first().evaluate(e => getComputedStyle(e).color)).toBe("rgb(243, 244, 251)");
  expect(await page.locator("#home-row-0-tile-0 .tile-sub").evaluate(e => getComputedStyle(e).color)).toBe("rgb(174, 180, 203)");
});

// DEB-5852 (FR-2) — the shell is set in Sora and Space Grotesk, loaded from the widget's own files; a face that fails leaves the system face.
test.describe("Tizen the shell is set in Android TV's two faces (DEB-5852, FR-2)", () => {
  const families = (page: Page) => page.evaluate(async () => {
    await document.fonts.ready;
    return Array.from(document.fonts).map(face => ({ family: face.family.replace(/["']/g, ""), status: face.status }));
  });

  test("document.fonts loads both from fonts/ on the widget's origin, a tile title is Sora and a row heading Space Grotesk", async ({ page }) => {
    const asked: string[] = [];
    page.on("request", request => { if (/\.woff2?(\?|$)/.test(request.url())) asked.push(request.url()); });
    await boot(page, wideFeed(1, 3));
    await expect.poll(async () => (await families(page)).filter(face => face.status === "loaded").map(face => face.family).sort()).toEqual(["Sora", "Space Grotesk"]);
    expect(asked.sort()).toEqual([`${SCREEN_URL}/fonts/sora.woff2`, `${SCREEN_URL}/fonts/space-grotesk.woff2`]);   // nothing from the network
    expect(await page.locator("#home-row-0-tile-0 .tile-title").evaluate(e => getComputedStyle(e).fontFamily)).toMatch(/^"?Sora"?,/);
    expect(await page.locator(".home-heading").first().evaluate(e => getComputedStyle(e).fontFamily)).toMatch(/^"?Space Grotesk"?,/);
    // Both faces say font-display: fallback, and the system face stays in the stack behind them.
    const rules = await page.evaluate(() => Array.from(document.styleSheets).flatMap(sheet => Array.from(sheet.cssRules))
      .filter(rule => rule instanceof CSSFontFaceRule).map(rule => (rule as CSSFontFaceRule).style.getPropertyValue("font-display")));
    expect(rules).toEqual(["fallback", "fallback"]);
    expect(await page.locator("body").evaluate(e => getComputedStyle(e).fontFamily)).toContain("system-ui");
  });

  test("a face that fails to load leaves the system face, and Home draws anyway", async ({ page }) => {
    await page.route(/\/fonts\//, route => route.abort());
    await boot(page, wideFeed(1, 3));
    await expect(page.locator("#home-row-0-tile-0 .tile-title")).toBeVisible();
    await expect(page.locator("#home-row-0-tile-0 .tile-title")).toHaveText("Story 0-0");
    expect((await families(page)).every(face => face.status === "error")).toBe(true);
    expect(await page.locator("#home-row-0-tile-0 .tile-title").evaluate(e => getComputedStyle(e).fontFamily)).toContain("system-ui");
  });
});

// DEB-5487 FR-38 — the hero is Android TV's carousel. The page runs on Playwright's fake clock, so "2 s" is what the test says.
const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");
const heroFeed = (count: number, autoAdvance: number, rows = 1, extra: object = {}) => ({
  heroes: Array.from({ length: count }, (_, i) => ({
    item: card(`hero-${i}`, `Hero ${i}`), tagline_kicker: "Featured",
    backdrop_url: `/api/tv/image/hero-${i}-backdrop`, logo_url: null, badge: null, synopsis: `Synopsis ${i}`,
  })),
  channels: [],
  rows: Array.from({ length: rows }, (_, row) => ({
    id: `row-${row}`, title: `Shelf ${row}`, kind: "CUSTOM",
    items: Array.from({ length: 8 }, (_, tile) => card(`r${row}-t${tile}`, `Story ${row}-${tile}`)),
  })),
  tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none", auto_advance_seconds: autoAdvance, ...extra,
});
async function bootHero(page: Page, feed: object) {
  await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  await boot(page, feed, true);
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
}
const showing = (page: Page) => page.locator("#home-hero .hero-slide.on .hero-title");

test("Tizen the hero advances every auto_advance_seconds and wraps from the last slide to the first (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 2));
  await expect(showing(page)).toHaveText("Hero 0");
  for (const next of ["Hero 1", "Hero 2", "Hero 0"]) {
    await page.clock.fastForward(2_100);
    await expect(showing(page)).toHaveText(next);
  }
});

test("Tizen Left and Right change the slide, wrap, keep focus on the hero and restart the interval (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 4));
  await page.clock.fastForward(3_000);
  await expect(showing(page)).toHaveText("Hero 0");
  await page.keyboard.press("ArrowRight");
  await expect(showing(page)).toHaveText("Hero 1");
  // Three seconds after the key, where four seconds after boot would already have advanced it.
  await page.clock.fastForward(3_000);
  await expect(showing(page)).toHaveText("Hero 1");
  await page.clock.fastForward(1_100);
  await expect(showing(page)).toHaveText("Hero 2");
  await page.keyboard.press("ArrowRight");
  await expect(showing(page)).toHaveText("Hero 0");
  await page.keyboard.press("ArrowLeft");
  await expect(showing(page)).toHaveText("Hero 2");
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
});

test("Tizen auto_advance_seconds 0 never advances the hero (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 0));
  await page.clock.fastForward(60_000);
  await expect(showing(page)).toHaveText("Hero 0");
  await expect(page.locator(".hero-dot")).toHaveCount(3);
});

test("Tizen the hero does not count while it is out of view, and a full interval starts when it is back (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 2, 4));
  for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowDown");
  await expect(page.locator("#shell-body .home-tile.focused")).toHaveAttribute("data-row", "row-2");
  await expect.poll(() => page.locator("#home-hero").evaluate(hero => hero.getBoundingClientRect().bottom), { timeout: 4000 }).toBeLessThan(92);
  const before = await showing(page).textContent();
  await page.clock.fastForward(10_000);
  await page.clock.fastForward(10_000);
  await expect(showing(page)).toHaveText(before!);
  // No drift while it is off screen.
  expect(await page.locator("#home-hero .hero-slide.on .hero-art").evaluate(art => getComputedStyle(art).transitionDuration)).toBe("0s");

  for (let i = 0; i < 3; i++) await page.keyboard.press("ArrowUp");
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
  await expect.poll(() => page.locator("#home-hero").evaluate(hero => hero.getBoundingClientRect().bottom), { timeout: 4000 }).toBeGreaterThan(300);
  await page.clock.fastForward(1_500);
  await expect(showing(page)).toHaveText(before!);
  await page.clock.fastForward(700);
  await expect(showing(page)).not.toHaveText(before!);
  expect(await page.locator("#home-hero .hero-slide.on .hero-art").evaluate(art => getComputedStyle(art).transitionDuration)).toBe("9s");
});

test("Tizen the hero does not count while the app is hidden (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 2));
  await page.evaluate(() => {
    Object.defineProperty(document, "hidden", { configurable: true, get: () => true });
    document.dispatchEvent(new Event("visibilitychange"));
  });
  await page.clock.fastForward(10_000);
  await expect(showing(page)).toHaveText("Hero 0");
});

test("Tizen Back from a title opened on slide 2 shows slide 2 with a full interval (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 3));
  await page.keyboard.press("ArrowRight");
  await expect(showing(page)).toHaveText("Hero 1");
  await expect(page.locator("#home-hero")).toHaveAttribute("data-media-id", "hero-1");
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell-body .load-failure")).toBeVisible();
  // Nothing counts under the title's page.
  await page.clock.fastForward(10_000);
  await page.keyboard.press("Escape");
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
  await expect(showing(page)).toHaveText("Hero 1");
  await page.clock.fastForward(2_000);
  await expect(showing(page)).toHaveText("Hero 1");
  await page.clock.fastForward(1_200);
  await expect(showing(page)).toHaveText("Hero 2");
});

test("Tizen the hero is one target with stacked slides, no ring, and dots 96 px from the right and 88 px from the bottom (DEB-5487, FR-38)", async ({ page }) => {
  // A long interval, not 0: with none, a focused hero wakes its dots (opacity 1, 1.25x; DEB-10796 FR-73) and these are the resting ones.
  await bootHero(page, heroFeed(3, 600));
  await expect(page.locator(".home-heroes")).toHaveCount(0);
  await expect(page.locator("#shell-body .home-hero")).toHaveCount(1);
  await expect(page.locator("#home-hero .hero-slide")).toHaveCount(3);
  expect(await page.locator("#home-hero").evaluate(hero => getComputedStyle(hero).boxShadow)).toBe("none");

  const dots = await page.locator("#home-hero").evaluate(hero => {
    const box = hero.getBoundingClientRect();
    const list = Array.from(hero.querySelectorAll(".hero-dot")).map(dot => {
      const rect = dot.getBoundingClientRect();
      const style = getComputedStyle(dot);
      return { left: rect.left, right: rect.right, bottom: rect.bottom, width: rect.width, height: rect.height,
        on: dot.classList.contains("on"), opacity: style.opacity, transition: style.transitionProperty };
    });
    return { list, right: box.right, bottom: box.bottom };
  });
  expect(dots.list.map(dot => dot.on)).toEqual([true, false, false]);
  expect(dots.list.map(dot => [dot.width, dot.height])).toEqual([[56, 16], [16, 16], [16, 16]]);
  expect(dots.right - dots.list[2].right).toBeCloseTo(96, 0);
  expect(dots.bottom - dots.list[2].bottom).toBeCloseTo(88, 0);
  expect(dots.list[1].left - dots.list[0].right).toBeCloseTo(16, 0);
  expect(dots.list[2].left - dots.list[1].right).toBeCloseTo(16, 0);
  expect(dots.list[1].opacity).toBe("0.35");
  expect(dots.list.every(dot => dot.transition === "opacity")).toBe(true);
  await page.keyboard.press("ArrowRight");
  await expect(page.locator(".hero-dot").nth(1)).toHaveClass(/on/);
  await expect(page.locator(".hero-dot").nth(0)).not.toHaveClass(/on/);

  // The crossfade is opacity only, 600 ms in and 400 ms out; the drift is a 9 s transform on the slide that shows.
  const fade = await page.locator("#home-hero").evaluate(hero => {
    const on = getComputedStyle(hero.querySelector(".hero-slide.on")!);
    const off = getComputedStyle(hero.querySelector(".hero-slide:not(.on)")!);
    const art = getComputedStyle(hero.querySelector(".hero-slide.on .hero-art")!);
    return [on.transitionProperty, on.transitionDuration, off.transitionProperty, off.transitionDuration, art.transitionProperty, art.transitionDuration];
  });
  expect(fade).toEqual(["opacity", "0.6s", "opacity", "0.4s", "transform", "9s"]);
});

test("Tizen one slide draws no dots (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(1, 2));
  await expect(page.locator(".hero-dot")).toHaveCount(0);
  await page.clock.fastForward(5_000);
  await expect(showing(page)).toHaveText("Hero 0");
  await page.keyboard.press("ArrowRight");
  await expect(showing(page)).toHaveText("Hero 0");
});

test("Tizen the hero loads the slide showing and the next two backdrops, and lets the rest go (DEB-5487, FR-38)", async ({ page }) => {
  await bootHero(page, heroFeed(5, 0));
  const loaded = () => page.locator("#home-hero .hero-art img[src]").evaluateAll(
    images => images.map(image => image.getAttribute("src")!.replace(/^.*hero-(\d)-backdrop$/, "$1")).sort());
  expect(await loaded()).toEqual(["0", "1", "2"]);
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("ArrowRight");
  await expect(showing(page)).toHaveText("Hero 2");
  await page.clock.fastForward(600);
  await expect.poll(loaded).toEqual(["2", "3", "4"]);
});

// DEB-5650 (DEB-5640 FR-52): Home's tiles carry Android TV's badges, and a row heading carries its count.
test.describe("Tizen tile badges and row counts (DEB-5640 FR-52)", () => {
  const series = (id: string, title: string, extra: object = {}) => ({ ...card(id, title), kind: "SERIES", ...extra });
  const feed = {
    heroes: [], channels: [],
    rows: [
      { id: "continue", title: "Keep Watching", kind: "CONTINUE", seedTotalCount: 37, items: [
        series("cw-code", "Blue Orchard", { season_number: 1, episode_number: 5, progress_pct: 0.4, next_up_label: "S01E06 · Next" }),
        series("cw-range", "Red Meadow", { season_number: 1, episode_number: 1, episode_number_end: 3 }),
        series("cw-new", "Dagbók", { season_number: 2026, episode_number: 302, episode_air_date: "2020-10-29" }),
        series("cw-date", "Dagbók Two", { season_number: 2026, episode_number: 302, episode_air_date: "2020-10-29", progress_pct: 0.4 }),
      ] },
      { id: "shelf", title: "Shelf", kind: "CUSTOM", items: [
        series("sh-done", "Paper Moon", { watched: true, quality_badge: "4K", next_up_label: "S02E01 · Up next" }),
        series("sh-soon", "Copper River", { upcoming_episode: "S03E01" }),
        series("sh-soon-watched", "Moss House", { upcoming_episode: "S04E02", watched: true }),
        series("sh-plain", "Plain Title"),
      ] },
      { id: "single", title: "Single", kind: "CUSTOM", items: [card("one", "Only One")] },
    ],
    tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
  };

  test("a Continue Watching tile names its episode on the art and has no second line", async ({ page }) => {
    await boot(page, feed);
    const code = page.locator("#home-row-0-tile-0");
    await expect(code.locator(".badge-episode")).toHaveText("S01E05");
    await expect(code.locator(".badge-start")).toHaveText("S01E05");
    await expect(code.locator(".tile-sub")).toHaveCount(0);
    await expect(page.locator("#home-row-0-tile-1 .badge-episode")).toHaveText("S01E01–E03");
  });

  test("a newest-first card shows its date, New before it is started", async ({ page }) => {
    await boot(page, feed);
    await expect(page.locator("#home-row-0-tile-2 .badge-episode")).toHaveText(/^New · .*29.*2020/);
    await expect(page.locator("#home-row-0-tile-3 .badge-episode")).toHaveText(/^(?!New).*29.*2020/);
  });

  test("a watched card shows ✓ top-right and quality shows bottom-right", async ({ page }) => {
    await boot(page, feed);
    const done = page.locator("#home-row-1-tile-0");
    await expect(done.locator(".badge-end.badge-watched")).toHaveText("✓");
    await expect(done.locator(".badge-quality")).toHaveText("4K");
    const [frame, quality, watched] = await Promise.all(
      [".tile-frame", ".badge-quality", ".badge-watched"].map(s => done.locator(s).evaluate(e => e.getBoundingClientRect().toJSON())));
    expect(quality.right).toBeLessThanOrEqual(frame.right);
    expect(frame.right - quality.right).toBeLessThan(24);   // DEB-5852: Android TV's 8 dp inset at 2 px per dp
    expect(frame.bottom - quality.bottom).toBeLessThan(24);   // DEB-5852: Android TV's 8 dp inset at 2 px per dp
    expect(watched.top - frame.top).toBeLessThan(24);   // DEB-5852: Android TV's 8 dp inset at 2 px per dp
    expect(frame.right - watched.right).toBeLessThan(24);   // DEB-5852: Android TV's 8 dp inset at 2 px per dp
  });

  test("a card outside Continue Watching puts next_up_label under its title", async ({ page }) => {
    await boot(page, feed);
    await expect(page.locator("#home-row-1-tile-0 .tile-title + .tile-sub")).toHaveText("S02E01 · Up next");
    await expect(page.locator("#home-row-1-tile-3 .tile-sub")).toHaveCount(0);
  });

  test("upcoming takes the top-left, and the top-right when a watched ✓ is not there to take it", async ({ page }) => {
    await boot(page, feed);
    await expect(page.locator("#home-row-1-tile-1 .badge-start.badge-upcoming")).toContainText("S03E01");
    await expect(page.locator("#home-row-1-tile-1 .badge-end")).toHaveCount(0);
    await expect(page.locator("#home-row-1-tile-2 .badge-start.badge-upcoming")).toContainText("S04E02");
    await expect(page.locator("#home-row-1-tile-2 .badge-end.badge-watched")).toHaveText("✓");
    await expect(page.locator("#home-row-1-tile-3 .tile-badge")).toHaveCount(0);
  });

  test("a row heading shows the seed's total, and a one-item row shows no count", async ({ page }) => {
    await boot(page, feed);
    const headings = page.locator("#shell-body .home-heading");
    await expect(headings.nth(0)).toContainText("Keep Watching");
    await expect(headings.nth(0).locator(".home-heading-count")).toHaveText("· 37");
    await expect(headings.nth(1).locator(".home-heading-count")).toHaveText("· 4");
    await expect(headings.nth(2)).toHaveText("Single");
    await expect(headings.nth(2).locator(".home-heading-count")).toHaveCount(0);
  });
});

// DEB-5690 (DEB-5685 FR-55) — a row that has more ends in See all, and the grid behind it is the row's whole list. The backend is
// stood in for by page.route, so this proves what the page asks for and what it does with the answer.
test.describe("Tizen a row's See all and its grid (DEB-5685 FR-55)", () => {
  const cards = (prefix: string, count: number) => Array.from({ length: count }, (_, i) => card(`${prefix}${i}`, `${prefix.toUpperCase()} ${i}`));
  const seed = { children: [{ kind: "cond", facet: "genre", values: ["drama"] }] };
  type Seen = { seeded: any[]; urls: string[] };

  /** Home (or the channel `forest`) with [rows]; the three reads a See all can make are answered with [whole]. */
  async function open(page: Page, rows: object[], answers: { seeded?: () => { status: number; body?: object } } = {}, channels = false): Promise<Seen> {
    const seen: Seen = { seeded: [], urls: [] };
    const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    const feed = (list: object[]) => ({ heroes: [], channels: [], rows: list, tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none" });
    await page.route("**/api/tv/browse/seeded", route => {
      seen.seeded.push(JSON.parse(route.request().postData()!));
      const answer = answers.seeded?.() ?? { status: 200, body: { items: cards("w", 12).map(c => ({ card: c })), total: 12 } };
      return json(route, answer.status, answer.body ?? {});
    });
    await page.route("**/api/tv/continue/all**", route => {
      seen.urls.push(route.request().url());
      return json(route, 200, cards("k", 10).map((c, i) => ({ ...c, progress_pct: 0.1 * (i + 1) })));
    });
    await page.route("**/api/tv/recommendations**", route => {
      seen.urls.push(route.request().url());
      return json(route, 200, { items: [card("r2", "Third Pick"), card("r0", "First Pick"), card("r1", "Second Pick")].map(c => ({ card: c })), total: 3 });
    });
    await page.route("**/api/tv/channel/forest", route => json(route, 200, feed(rows)));
    await page.route("**/api/tv/home", route => json(route, 200, { ...feed(rows), channels: channels ? [{ id: "forest", name: "Forest Stories", logo_url: null, style: "TEXT", brand_color: null }] : [] }));
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    return seen;
  }

  const shelf = (id: string, count: number, extra: object = {}) => ({ id, title: `Shelf ${id}`, kind: "CUSTOM", items: cards(id, count), seedQuery: seed, ...extra });
  /** From the first tile of the first row, Right to the row's end. */
  const toEnd = async (page: Page, row: number, items: number) => {
    for (let i = 0; i < row; i++) await page.keyboard.press("ArrowDown");
    await expect(page.locator(`#home-row-${row}-tile-0`)).toHaveClass(/focused/);
    for (let i = 0; i < items; i++) await page.keyboard.press("ArrowRight");
    await expect(page.locator(`#home-row-${row}-see-all`)).toHaveClass(/focused/);
  };

  test("a seeded row of 9 ends in a See all tile of the row's size; one of 8 does not; it takes no image slot", async ({ page }) => {
    await open(page, [shelf("a", 9), shelf("b", 8)]);
    await expect(page.locator("#home-row-0-see-all")).toHaveText("→See all");
    await expect(page.locator("#home-row-0-see-all")).toHaveClass(/home-tile.*tile-poster|tile-poster.*home-tile/);
    await expect(page.locator("#shell-body .home-rail").nth(0).locator(".home-tile").last()).toHaveId("home-row-0-see-all");
    await expect(page.locator("#home-row-1-see-all")).toHaveCount(0);
    await expect(page.locator("#home-row-1-tile-7")).toHaveCount(1);
    await expect(page.locator("#home-row-0-see-all .tile-art")).toHaveCount(0);
    const box = (id: string) => page.locator(id).evaluate(el => ({ w: (el as HTMLElement).offsetWidth, h: (el.querySelector(".tile-art, .tile-see-all") as HTMLElement).offsetHeight }));
    expect(await box("#home-row-0-see-all")).toEqual(await box("#home-row-0-tile-0"));
  });

  test("it is a tile for focus: Right reaches it, it grows, and Left returns to the tile before it", async ({ page }) => {
    await open(page, [shelf("a", 9)]);
    await toEnd(page, 0, 9);
    await expect(page.locator("#shell-body .shell-target.focused")).toHaveCount(1);
    await expect.poll(() => page.locator("#home-row-0-see-all").evaluate(el => getComputedStyle(el).transform)).toMatch(/matrix\(1\.1/);
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#home-row-0-tile-8")).toHaveClass(/focused/);
  });

  // DEB-9862 (FR-41 amended) — the report's tile: See all came to rest with its right edge at 1920 of 1920 px.
  test("See all rests with the row's 96 px gutter on its right, never against the screen's edge (DEB-9862, FR-41)", async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    await open(page, [shelf("a", 9)]);
    await toEnd(page, 0, 9);
    const right = () => page.locator("#home-row-0-see-all").evaluate(el => {
      const rect = el.getBoundingClientRect();
      return { drawn: rect.right, layout: rect.right - (rect.width - (el as HTMLElement).offsetWidth) / 2 };
    });
    await expect.poll(async () => (await right()).layout, { timeout: 4000 }).toBeCloseTo(1920 - 96, 0);
    await expect.poll(() => page.locator("#home-row-0-see-all").evaluate(el => getComputedStyle(el).transform)).toBe("matrix(1.1, 0, 0, 1.1, 0, 0)");
    expect((await right()).drawn).toBeLessThan(1920 - 64);
  });

  test("OK posts the seeded browse with the row's seed and draws the row's title, the count and the whole list; Back lands on the tile", async ({ page }) => {
    const seen = await open(page, [shelf("a", 9)]);
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-heading")).toHaveText("Shelf a");
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    await expect(page.locator(".browse-crumb")).toHaveCount(0);
    await expect(page.locator(".browse-grid .home-tile")).toHaveCount(12);
    await expect(page.locator(".browse-grid .tile-title").first()).toHaveText("W 0");          // no sort_by: the served order
    expect(seen.seeded).toHaveLength(1);
    expect(seen.seeded[0].query.children[0]).toMatchObject({ facet: "genre", values: ["drama"] });
    expect(seen.seeded[0].media_kind ?? null).toBeNull();
    await expect(page.locator("#browse-tile-0")).toHaveClass(/focused/);
    await expect(page.locator("#nav-home")).toHaveClass(/cur/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-row-0-see-all")).toHaveClass(/focused/);
    await expect(page.locator("#shell-body .shell-target.focused")).toHaveCount(1);
  });

  // DEB-9858 (FR-66) — the report's second walk: Up in a See all grid is the poster above, and only the first row reaches the Home tab.
  test("Up inside a See all grid is the poster above; the first row's Up is the Home tab (DEB-9858, FR-66)", async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    await open(page, [shelf("a", 9)], { seeded: () => ({ status: 200, body: { items: cards("w", 24).map(c => ({ card: c })), total: 24 } }) });
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator("#browse-tile-0")).toHaveClass(/focused/);
    for (const [key, lands] of [["ArrowDown", "browse-tile-6"], ["ArrowDown", "browse-tile-12"], ["ArrowUp", "browse-tile-6"],
      ["ArrowUp", "browse-tile-0"], ["ArrowUp", "nav-home"]]) {
      await page.keyboard.press(key);
      await expect(page.locator(".shell-target.focused")).toHaveId(lands);
    }
  });

  test("the row's media kind is sent with its seed", async ({ page }) => {
    const seen = await open(page, [shelf("a", 9, { seedMediaKind: "SERIES" })]);
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    expect(seen.seeded[0].media_kind).toBe("SERIES");
  });

  test("a row with sort_by title opens A–Z", async ({ page }) => {
    const unsorted = { items: ["Charlie", "alpha", "Bravo"].map((t, i) => ({ card: card(`s${i}`, t) })), total: 3 };
    await open(page, [shelf("a", 9, { sort_by: "title", sort_descending: false })], { seeded: () => ({ status: 200, body: unsorted }) });
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-grid .tile-title")).toHaveText(["alpha", "Bravo", "Charlie"]);
    await expect(page.locator(".browse-count")).toHaveText("3 titles");
  });

  test("a Continue Watching row's tile reads /api/tv/continue/all, and its tiles draw FR-5's progress bar", async ({ page }) => {
    const seen = await open(page, [{ id: "continue", title: "Keep Watching", kind: "CONTINUE", items: cards("c", 9).map(c => ({ ...c, progress_pct: 0.3 })) }]);
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-heading")).toHaveText("Keep Watching");
    await expect(page.locator(".browse-count")).toHaveText("10 titles");
    await expect(page.locator(".browse-grid .tile-progress")).toHaveCount(10);
    expect(seen.seeded).toHaveLength(0);
    expect(seen.urls).toHaveLength(1);
    expect(new URL(seen.urls[0]).pathname).toBe("/api/tv/continue/all");
    expect(new URL(seen.urls[0]).search).toBe("");
  });

  test("a recommendations row reads /api/tv/recommendations and keeps the server's order", async ({ page }) => {
    const seen = await open(page, [{ id: "rec", title: "Recommended", kind: "CUSTOM", recommendations: true, seedTotalCount: 20, items: cards("r", 5) }]);
    await toEnd(page, 0, 5);
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-grid .tile-title")).toHaveText(["Third Pick", "First Pick", "Second Pick"]);
    await expect(page.locator(".browse-count")).toHaveText("3 titles");
    expect(seen.seeded).toHaveLength(0);
    expect(new URL(seen.urls[0]).pathname).toBe("/api/tv/recommendations");
    expect(new URL(seen.urls[0]).search).toBe("");
  });

  test("a recommendations row that already shows its whole list has no See all", async ({ page }) => {
    await open(page, [{ id: "rec", title: "Recommended", kind: "CUSTOM", recommendations: true, seedTotalCount: 5, items: cards("r", 5) }]);
    await expect(page.locator("#home-row-0-see-all")).toHaveCount(0);
  });

  test("on a channel page the Continue read carries the channel, and Back returns to the channel's row", async ({ page }) => {
    const seen = await open(page, [{ id: "continue", title: "Keep Watching", kind: "CONTINUE", items: cards("c", 9) }], {}, true);
    await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#shell-body .home-heading")).toContainText(["Keep Watching"]);
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-count")).toHaveText("10 titles");
    expect(new URL(seen.urls[0]).search).toBe("?channel=forest");
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-row-0-see-all")).toHaveClass(/focused/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#home-channel-0")).toHaveClass(/focused/);
  });

  test("an empty answer says so; a failed read shows the failure and Retry asks again", async ({ page }) => {
    let reads = 0;
    const seen = await open(page, [shelf("a", 9)], { seeded: () => ++reads === 1 ? { status: 500 } : { status: 200, body: { items: [], total: 0 } } });
    await toEnd(page, 0, 9);
    await page.keyboard.press("Enter");
    await expect(page.locator(".load-failure")).toBeVisible();
    await expect(page.locator(".browse-heading")).toHaveText("Shelf a");
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-count")).toHaveText("0 titles");
    await expect(page.locator(".browse-empty")).toHaveText("No titles match these filters.");
    expect(seen.seeded).toHaveLength(2);
  });
});

// DEB-5695 (DEB-5685, FR-59) — Home stays current. The real bundle on Playwright's fake clock, the backend and its events socket stood in for
// by page.route and page.routeWebSocket: this proves what the app asks for and what it draws, not what the server pushes.
test.describe("Home stays current (DEB-5685 FR-59)", () => {
  const API = "http://app:9505";
  const feedOf = (...ids: string[]) => ({
    heroes: [], channels: [], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
    rows: [{ id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: ids.map((id) => card(id, `Title ${id}`)) }],
  });
  type Live = {
    home: object; homeStatuses: number[]; homeReads: number; configReads: number; starts: number; stops: number; opens: number[];
    push: (message: object) => void;
  };

  async function live(page: Page, opts: { closeSockets?: boolean } = {}): Promise<Live> {
    const sockets: any[] = [];
    const seen: Live = {
      home: feedOf("a", "b", "c"), homeStatuses: [], homeReads: 0, configReads: 0, starts: 0, stops: 0, opens: [],
      push: (message) => sockets.forEach((ws) => ws.send(JSON.stringify(message))),
    };
    await page.addInitScript(fakeAvPlayInitScript);
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    // When each events socket was opened, on the page's own (fake) clock.
    await page.routeWebSocket(/\/api\/tv\/events/, async (ws) => {
      sockets.push(ws);
      seen.opens.push(await page.evaluate(() => Date.now()));
      if (opts.closeSockets) setTimeout(() => ws.close(), 100);                                // opened, then cut
    });
    const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    await page.route(`${API}/**`, async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") {
        seen.homeReads++;
        const status = seen.homeStatuses.shift() ?? 200;
        return status === 200 ? json(route, 200, seen.home) : json(route, status);
      }
      if (path === "/api/tv/config") { seen.configReads++; return json(route, 200, {}); }
      if (path === "/api/tv/config/rev") return json(route, 200, { rev: 1 });
      if (path === "/api/tv/playstate") return json(route, 200, {});
      if (path.startsWith("/api/tv/movie/")) {
        const id = path.split("/").pop()!;
        return json(route, 200, { card: card(id, `Title ${id}`), synopsis: "x", runtime: 90, cast: [], related: [] });
      }
      if (path === "/api/tv/playback/start") {
        seen.starts++;
        const id = JSON.parse(req.postData()!).item_id;
        return json(route, 200, { jellyfin_base_url: API, access_token: "", item_id: id, container: "ts", direct_play: false,
          hls_url: `${API}/hls/${id}/master.m3u8`, start_position_ms: 0, expires_at: 9_999_999_999 });
      }
      if (path === "/api/tv/playback/stop") { seen.stops++; return route.fulfill({ status: 204 }); }
      if (path.startsWith("/api/tv/")) return route.fulfill({ status: 204 });
      return json(route, 404);
    });
    await page.clock.install();
    await page.goto(SCREEN_URL);
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    return seen;
  }

  const titles = (page: Page) => page.locator("#shell-body .home-tile .tile-title");
  /** Counts what is added to the page from here on: a silent redraw draws its tiles, but never a skeleton and never the 220 ms fade. */
  const watchLoads = (page: Page) => page.evaluate(() => {
    (window as any).__loads = 0;
    new MutationObserver((records) => records.forEach((r) => r.addedNodes.forEach((n) => {
      if (n instanceof HTMLElement && (n.matches(".skeleton, .arrive, .load-failure") || n.querySelector(".skeleton, .arrive, .load-failure"))) (window as any).__loads++;
    }))).observe(document.getElementById("shell-body")!, { childList: true, subtree: true });
  });
  const loads = (page: Page) => page.evaluate(() => (window as any).__loads as number);

  test("a home_changed push reads Home again and draws the new tile with focus on the same media id", async ({ page }) => {
    const seen = await live(page);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-tile-1")).toHaveClass(/focused/);          // "b"
    await watchLoads(page);
    seen.home = feedOf("x", "a", "b", "c");
    seen.push({ type: "home_changed", rev: 1 });
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(2);
    await expect(titles(page)).toHaveText(["Title x", "Title a", "Title b", "Title c"]);
    await expect(page.locator("#shell-body .focused")).toHaveAttribute("data-media-id", "b");
    await expect(page.locator("#shell-body .focused")).toHaveId("home-row-0-tile-2");
    expect(await loads(page), "a redraw, not a load: no skeleton, no fade").toBe(0);
  });

  test("the focused tile goes: its index in the row; the row goes: the first tile of the row now there", async ({ page }) => {
    const seen = await live(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-tile-2")).toHaveClass(/focused/);          // "c"
    seen.home = feedOf("a", "b");                                                      // c is gone
    seen.push({ type: "home_changed", rev: 1 });
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(2);
    await expect(titles(page)).toHaveText(["Title a", "Title b"]);
    await expect(page.locator("#shell-body .focused")).toHaveId("home-row-0-tile-1");  // index 2 -> the row's last
    seen.home = { ...feedOf("p"), rows: [{ id: "other", title: "Other", kind: "CUSTOM", items: [card("q", "Title q"), card("r", "Title r")] }] };
    seen.push({ type: "playstate_changed", patch: {} });
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(3);
    await expect(titles(page)).toHaveText(["Title q", "Title r"]);
    await expect(page.locator("#shell-body .focused")).toHaveId("home-row-0-tile-0");  // row "new" went: the first tile of the row now there
  });

  test("the rail's scroll, the row's focus memory and the hero slide stay where they were", async ({ page }) => {
    const hero = (id: string) => ({ item: card(id, `Hero ${id}`), tagline_kicker: null, backdrop_url: `/api/tv/image/${id}-backdrop`, logo_url: null, badge: null, synopsis: "s" });
    const ids = Array.from({ length: 14 }, (_, i) => `t${i}`);
    const seen = await live(page);
    seen.home = { ...feedOf(...ids), heroes: [hero("h1"), hero("h2")] };
    // FR-61 — a reload draws the saved feed first; this case starts from a Home with nothing saved, as a first start does.
    await page.evaluate(() => Object.keys(localStorage).filter((k) => k.startsWith("ravilo.screen.homeSnapshot.")).forEach((k) => localStorage.removeItem(k)));
    await page.reload();
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await expect(page.locator("#home-hero")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowRight");                                           // the hero's second slide
    await expect(page.locator("#shell-body .hero-slide").nth(1)).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowDown");                                            // into the row
    for (let i = 0; i < 9; i++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-tile-9")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");                                              // away and back: the row remembers its tile
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#home-row-0-tile-9")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowUp");                                              // focus rests on the hero; the row's memory is tile 9
    const track = page.locator("#shell-body .rail-track").last();
    const tx = await track.getAttribute("data-tx");
    expect(Number(tx), "the rail has slid").toBeLessThan(0);
    await watchLoads(page);
    seen.home = { ...feedOf(...ids.map((id) => id === "t13" ? "t13b" : id)), heroes: [hero("h1"), hero("h2")] };   // the last tile changed
    const reads = seen.homeReads;
    seen.push({ type: "home_changed", rev: 1 });
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(reads + 1);
    await expect(page.locator("#home-row-0-tile-13 .tile-title")).toHaveText("Title t13b");
    await expect(page.locator("#shell-body .hero-slide").nth(1)).toHaveClass(/\bon\b/);   // the slide stayed
    expect(await page.locator("#shell-body .rail-track").last().getAttribute("data-tx")).toBe(tx);
    await expect(page.locator("#home-hero")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#home-row-0-tile-9")).toHaveClass(/focused/);          // the row's memory survived
    expect(await loads(page)).toBe(0);
  });

  test("several triggers inside one second make one read; an answer equal to what is drawn draws nothing", async ({ page }) => {
    const seen = await live(page);
    await watchLoads(page);
    await page.evaluate(() => {
      (window as any).__draws = 0;
      new MutationObserver((records) => records.forEach((r) => { (window as any).__draws += r.addedNodes.length; }))
        .observe(document.getElementById("shell-body")!, { childList: true, subtree: true });
    });
    seen.push({ type: "home_changed", rev: 1 });
    seen.push({ type: "playstate_changed", patch: {} });
    seen.push({ type: "home_changed", rev: 2 });
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(2);
    await page.clock.runFor(3_000);
    expect(seen.homeReads).toBe(2);
    expect(await page.evaluate(() => (window as any).__draws as number), "the same feed is not drawn again").toBe(0);
  });

  test("a re-read that fails leaves Home as it is and shows nothing", async ({ page }) => {
    const seen = await live(page);
    await watchLoads(page);
    seen.homeStatuses = [500];
    seen.push({ type: "home_changed", rev: 1 });
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(2);
    await page.clock.runFor(6_000);                                                    // no quiet retry either: Home is drawn
    expect(seen.homeReads).toBe(2);
    await expect(titles(page)).toHaveText(["Title a", "Title b", "Title c"]);
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    expect(await loads(page)).toBe(0);
  });

  test("Back from the player onto Home reads it again", async ({ page }) => {
    const seen = await live(page);
    seen.push({ type: "play_item", jellyfin_id: "a", kind: "movie", title: "Title a" });
    await expect.poll(() => seen.starts).toBe(1);
    await expect(page.locator("#shell")).not.toHaveClass(/\bon\b/);                    // the player covers Home
    const before = seen.homeReads;
    seen.home = feedOf("b", "a", "c");                                                 // Continue Watching moved
    await page.keyboard.press("Escape");
    await expect.poll(() => seen.stops).toBe(1);
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(before + 1);
    await expect(titles(page)).toHaveText(["Title b", "Title a", "Title c"]);
  });

  test("a Home under a title's page is not read until it shows", async ({ page }) => {
    const seen = await live(page);
    await page.keyboard.press("Enter");                                                // "a"'s page
    await expect(page.locator("#shell-body .detail")).toBeVisible();
    const before = seen.homeReads;
    seen.home = feedOf("n", "a", "b", "c");
    seen.push({ type: "home_changed", rev: 1 });
    await page.clock.runFor(2_100);
    expect(seen.homeReads, "covered: not read").toBe(before);
    await page.keyboard.press("Escape");
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await page.clock.runFor(1_100);
    await expect.poll(() => seen.homeReads).toBe(before + 1);
    await expect(titles(page)).toHaveText(["Title n", "Title a", "Title b", "Title c"]);
  });

  test("a Home that failed is asked again every 5 s and draws with no key pressed, focus on its first target", async ({ page }) => {
    const seen = { home: feedOf("a", "b"), statuses: [500] };
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    let reads = 0;
    await page.routeWebSocket(/\/api\/tv\/events/, () => {});
    await page.route(`${API}/**`, async (route) => {
      const path = new URL(route.request().url()).pathname;
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") {
        reads++;
        const status = seen.statuses.shift() ?? 200;
        return route.fulfill({ status, contentType: "application/json", body: status === 200 ? JSON.stringify(seen.home) : "{}" });
      }
      return route.fulfill({ status: 204 });
    });
    await page.clock.install();
    await page.goto(SCREEN_URL);
    await expect(page.locator("#shell-body .load-failure")).toBeVisible();
    expect(reads).toBe(1);
    await page.clock.runFor(4_000);
    expect(reads, "not before 5 s").toBe(1);
    await page.clock.runFor(1_200);
    await expect.poll(() => reads).toBe(2);
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await expect(page.locator("#shell-body .load-failure")).toHaveCount(0);
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  // DEB-5696: the QA lab's cold start — the server was still down at the first quiet ask, and the page was never asked a third time.
  async function failingHome(page: Page, statuses: number[]) {
    const seen = { reads: 0 };
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    await page.routeWebSocket(/\/api\/tv\/events/, () => {});
    await page.route(`${API}/**`, async (route) => {
      const path = new URL(route.request().url()).pathname;
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") {
        seen.reads++;
        const status = statuses.shift() ?? 200;
        return route.fulfill({ status, contentType: "application/json", body: status === 200 ? JSON.stringify(feedOf("a", "b")) : "{}" });
      }
      return route.fulfill({ status: 204 });
    });
    await page.clock.install();
    await page.goto(SCREEN_URL);
    await expect(page.locator("#shell-body .load-failure")).toBeVisible();
    return seen;
  }

  test("a Home still failing at the first quiet ask is asked again 5 s later, and again, and draws when the server is back", async ({ page }) => {
    const seen = await failingHome(page, [500, 500, 500]);
    await page.clock.runFor(5_200);
    await expect.poll(() => seen.reads).toBe(2);
    await expect(page.locator("#shell-body .load-failure")).toBeVisible();
    await page.clock.runFor(5_200);
    await expect.poll(() => seen.reads).toBe(3);
    await expect(page.locator("#shell-body .load-failure")).toBeVisible();
    await page.clock.runFor(5_200);
    await expect.poll(() => seen.reads).toBe(4);
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  });

  test("a quiet ask answered 401 shows the reauth lines and Sign in, and is not asked again (FR-60)", async ({ page }) => {
    const seen = await failingHome(page, [500, 401]);
    await expect(page.locator("#shell-body .load-failure-title")).toHaveText("Couldn't reach the server");
    await page.clock.runFor(5_200);
    await expect.poll(() => seen.reads).toBe(2);
    await expect(page.locator("#shell-body .load-failure-title")).toHaveText("Sign in again");
    await expect(page.locator("#shell-page-target")).toHaveText("Sign in");
    await page.clock.runFor(16_000);
    expect(seen.reads).toBe(2);
  });

  test("a socket closed right after each open reconnects at growing delays, not every 2 s", async ({ page }) => {
    const seen = await live(page, { closeSockets: true });
    for (let i = 0; i < 160; i++) { await page.clock.runFor(250); await page.waitForTimeout(25); }   // 40 s of the page's time
    const opens = seen.opens;
    const gaps = opens.slice(1).map((t, i) => t - opens[i]);
    expect(gaps.length).toBeGreaterThanOrEqual(4);
    // R293: 1 s, 2 s, 4 s, 8 s, each ± 20 %, read off a loop that steps the page's clock 250 ms at a time.
    expect(gaps[0], `gaps ${gaps}`).toBeLessThan(2_500);
    expect(gaps[2], `gaps ${gaps}`).toBeGreaterThan(gaps[0]);
    expect(gaps[3], `gaps ${gaps}`).toBeGreaterThan(gaps[1]);
    expect(gaps[3], `gaps ${gaps}`).toBeGreaterThan(5_500);                            // never the old flat 2 s
  });

  test("a config_changed push reads the config again", async ({ page }) => {
    const seen = await live(page);
    await expect.poll(() => seen.configReads).toBeGreaterThanOrEqual(1);              // the start-up pull
    const before = seen.configReads;
    seen.push({ type: "config_changed", rev: 2 });
    await expect.poll(() => seen.configReads).toBe(before + 1);
  });
});

// DEB-5693 (DEB-5685 FR-62): a watched tile is dimmed at rest and at full opacity while it holds focus, as Android TV's is.
test("Tizen a watched tile is dimmed at rest and at full opacity when focused (DEB-5685, FR-62)", async ({ page }) => {
  await boot(page, { heroes: [], channels: [], rows: [
    { id: "shelf", title: "Shelf", kind: "CUSTOM", items: [
      card("a", "Plain Title"), { ...card("b", "Seen Title"), watched: true }, { ...card("c", "Seen Again"), watched: true }] },
  ], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none" });
  const opacity = (selector: string) => page.locator(selector).evaluate(e => Number(getComputedStyle(e).opacity));
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
  await expect.poll(() => opacity("#home-row-0-tile-1 .tile-art")).toBeLessThan(0.7);
  expect(await opacity("#home-row-0-tile-0 .tile-art")).toBe(1);
  await page.keyboard.press("ArrowRight");
  await expect(page.locator("#home-row-0-tile-1")).toHaveClass(/focused/);
  await expect.poll(() => opacity("#home-row-0-tile-1 .tile-art")).toBe(1);
  await expect.poll(() => opacity("#home-row-0-tile-2 .tile-art")).toBeLessThan(0.7);
});

// DEB-5696 (DEB-5685 FR-60): a failure says its cause and offers what fixes it, as Android TV's LoadError does.
test.describe("a failure says its cause and offers what fixes it (DEB-5685, FR-60)", () => {
  const API = "http://app:9505";
  const two = [{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }, { userId: "other", displayName: "Other Viewer", token: "other-token" }];

  async function bootAnswering(page: Page, status: number) {
    const seen = { homeReads: 0, unpaired: [] as string[] };
    await page.addInitScript((profiles) => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify(profiles));
    }, two);
    await page.routeWebSocket(/\/api\/tv\/events/, () => {});
    await page.route(`${API}/**`, async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") { seen.homeReads++; return route.fulfill({ status, contentType: "application/json", body: "{}" }); }
      if (path === "/api/tv/pair/unpair") { seen.unpaired.push(req.headers()["authorization"] ?? ""); return route.fulfill({ status: 204 }); }
      return route.fulfill({ status: 204 });
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Enter");                                                  // Test Viewer
    await expect(page.locator("#shell-body .load-failure")).toBeVisible();
    return seen;
  }

  test("401: the reauth lines and Sign in, no Retry; OK removes this profile, unpairs it and opens sign-in with the other kept", async ({ page }) => {
    const seen = await bootAnswering(page, 401);
    await expect(page.locator("#shell-body .load-failure-title")).toHaveText("Sign in again");
    await expect(page.locator("#shell-body .load-failure-body")).toHaveText("This device's session has ended. Sign in again to carry on.");
    await expect(page.locator("#shell-page-target")).toHaveText("Sign in");
    await expect(page.locator("#shell-page-target")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#signin")).toHaveClass(/\bon\b/);
    await expect(page.locator("#shell")).not.toHaveClass(/\bon\b/);
    const kept = await page.evaluate(() => JSON.parse(localStorage.getItem("ravilo.screen.profiles")!));
    expect(kept.map((p: any) => p.userId)).toEqual(["other"]);
    await expect.poll(() => seen.unpaired).toEqual(["Bearer test-token"]);
  });

  test("401 is not asked again by itself", async ({ page }) => {
    await page.clock.install();
    const seen = await bootAnswering(page, 401);
    await page.clock.runFor(16_000);
    expect(seen.homeReads).toBe(1);
  });

  test("409 is a sign-in that is gone too", async ({ page }) => {
    await bootAnswering(page, 409);
    await expect(page.locator("#shell-page-target")).toHaveText("Sign in");
  });

  test("403: the forbidden lines and Back, no Retry", async ({ page }) => {
    await bootAnswering(page, 403);
    await expect(page.locator("#shell-body .load-failure-title")).toHaveText("Not available on this profile");
    await expect(page.locator("#shell-body .load-failure-body")).toHaveText("This profile can't see this.");
    await expect(page.locator("#shell-page-target")).toHaveText("Back");
    await expect(page.locator("#shell-page-target")).toHaveClass(/focused/);
  });

  test("500: the unreachable lines and Retry, which asks again", async ({ page }) => {
    const seen = await bootAnswering(page, 500);
    await expect(page.locator("#shell-body .load-failure-title")).toHaveText("Couldn't reach the server");
    await expect(page.locator("#shell-page-target")).toHaveText("Retry");
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.homeReads).toBeGreaterThanOrEqual(2);
  });
});

// DEB-10796 (DEB-4654 FR-71..74, DEB-10684) — what a focused hero shows besides its slide: no ring, outline or glow, and nothing when focus is elsewhere.
const heroBar = (page: Page) => page.locator("#home-hero .hero-dot.on .hero-dot-bar");
/** The bar's fill, from its transform (`matrix(a, 0, 0, 1, 0, 0)`), and its computed width. */
const barFill = (page: Page) => heroBar(page).evaluate(bar => {
  const style = getComputedStyle(bar);
  const m = /matrix\(([^,]+),/.exec(style.transform);
  return { fill: m ? parseFloat(m[1]) : 1, width: style.width, display: style.display };
});
async function bootPaused(page: Page, feed: object) {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await bootHero(page, feed);
  // The clock stops here, so the seconds the test fast-forwards are the only ones the interval has counted.
  await page.clock.pauseAt(await page.evaluate(() => Date.now()) + 50);
  await page.clock.runFor(100);
}

test("Tizen a focused hero's current pill counts down: a 56 px bar scaled from the left, the real fraction, gone after Down, empty after Right (DEB-10796, FR-72)", async ({ page }) => {
  await bootPaused(page, heroFeed(2, 7));
  const start = await barFill(page);
  expect(start.display).toBe("block");
  expect(start.width).toBe("56px");
  expect(start.fill).toBeLessThan(0.2);   // the real seconds the boot took, a fraction of the interval, never a full bar
  await page.clock.runFor(3_500);
  const half = await barFill(page);
  expect(half.fill - start.fill).toBeCloseTo(0.5, 1);
  expect(half.width).toBe("56px");   // grown by scale, never by width (Chromium 63)
  const pill = await page.locator("#home-hero .hero-dot.on").evaluate(dot => {
    const style = getComputedStyle(dot);
    return { background: style.backgroundColor, width: dot.getBoundingClientRect().width, height: dot.getBoundingClientRect().height };
  });
  expect(pill).toEqual({ background: "rgba(255, 255, 255, 0.45)", width: 56, height: 16 });
  expect(await page.locator("#home-hero").evaluate(hero => getComputedStyle(hero).boxShadow)).toBe("none");

  // The count goes on while the remote is elsewhere, and the pill is today's solid one.
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-hero")).not.toHaveClass(/focused/);
  expect((await barFill(page)).display).toBe("none");
  expect(await page.locator("#home-hero .hero-dot.on").evaluate(dot => getComputedStyle(dot).backgroundColor)).toBe("rgb(123, 110, 240)");
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
  await page.clock.runFor(100);
  const back = await barFill(page);   // Up again resumes counting, whichever count that is (FR-38's off-screen rule decides)
  expect(back.display).toBe("block");
  await page.clock.runFor(1_000);
  expect((await barFill(page)).fill - back.fill).toBeCloseTo(1 / 7, 1);

  await page.keyboard.press("ArrowRight");
  await expect(page.locator(".hero-dot").nth(1)).toHaveClass(/on/);
  await page.clock.runFor(100);
  expect((await barFill(page)).fill).toBeLessThan(0.05);
  await page.clock.runFor(3_500);
  expect((await barFill(page)).fill).toBeCloseTo(0.51, 1);   // 3.6 s of 7
});

test("Tizen with auto_advance_seconds 0 a focused hero wakes its dots: opacity 1, 1.25x from the right, and none of it after Down (DEB-10796, FR-73)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 0));
  await expect(page.locator("#home-hero")).toHaveClass(/awake/);
  await expect(page.locator("#home-hero .hero-dots")).toHaveCSS("transform", "matrix(1.25, 0, 0, 1.25, 0, 0)");
  await expect(page.locator("#home-hero .hero-dots")).toHaveCSS("transform-origin", /^(?!0px)\d+(\.\d+)?px /);   // the right edge, not the left
  await expect(page.locator(".hero-dot").nth(1)).toHaveCSS("opacity", "1");
  expect((await barFill(page)).display).toBe("none");
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#home-hero .hero-dots")).toHaveCSS("transform", "none");
  await expect(page.locator(".hero-dot").nth(1)).toHaveCSS("opacity", "0.35");
});

test("Tizen a focused one-slide hero shows the OK hint 96 px from the right and 76 px from the bottom, aria-hidden, and Down takes it away (DEB-10796, FR-74)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await bootHero(page, heroFeed(1, 7));
  await expect(page.locator("#home-hero .hero-dot")).toHaveCount(0);
  const hint = page.locator("#home-hero .hero-hint");
  await expect(hint).toHaveAttribute("aria-hidden", "true");
  await expect(hint).toHaveCSS("opacity", "1");
  await expect(hint.locator(".hero-key")).toHaveText("OK");
  await expect(hint.locator(".hero-hint-label")).toHaveText(/more info/i);
  await expect(hint.locator(".hero-key")).toHaveCSS("font-size", "20px");
  await expect(hint.locator(".hero-hint-label")).toHaveCSS("font-size", "26px");
  const place = await page.locator("#home-hero").evaluate(hero => {
    const box = hero.getBoundingClientRect();
    const at = hero.querySelector(".hero-hint")!.getBoundingClientRect();
    return { right: box.right - at.right, bottom: box.bottom - at.bottom };
  });
  expect(place.right).toBeCloseTo(96, 0);
  expect(place.bottom).toBeCloseTo(76, 0);
  await page.keyboard.press("ArrowDown");
  await expect(hint).toHaveCSS("opacity", "0");
});

test("Tizen every slide holds Android TV's floor under its copy (DEB-10796, FR-71)", async ({ page }) => {
  await bootHero(page, heroFeed(3, 0));
  const slides = await page.locator("#home-hero .hero-slide").evaluateAll(list => list.map(slide => {
    const kids = Array.from(slide.children).map(kid => kid.className);
    const floor = slide.querySelector(":scope > .hero-floor");
    return { kids, image: floor ? getComputedStyle(floor).backgroundImage : "" };
  }));
  expect(slides).toHaveLength(3);
  for (const slide of slides) {
    expect(slide.kids.indexOf("hero-floor")).toBeGreaterThan(slide.kids.indexOf("hero-art"));
    expect(slide.kids.indexOf("hero-floor")).toBeLessThan(slide.kids.indexOf("hero-copy"));
    expect(slide.image).toContain("linear-gradient(0deg, rgb(10, 12, 19) 0%, rgba(10, 12, 19, 0.6) 45%, rgba(10, 12, 19, 0) 100%)");
  }
});

// DEB-11707 (DEB-11324, FR-7, Samsung bullet) — on light artwork a tile's focus line takes aurora's ringDeep, #6b5cff, by one class; a picture whose canvas read is
// refused (the server sends no CORS headers on the image) keeps the shipped #8e82ff and raises no error. The pictures come from another origin than the app here, as on a TV.
test.describe("Tizen a light poster's focus line is the deeper shade, a dark one's and a refused read's are not (DEB-11707, FR-7)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });

  // A solid-colour PNG, built here so the fixtures need no files: signature, IHDR, one zlib'd scanline per row, IEND.
  const crcTable = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
  const crc32 = (bytes: Buffer) => { let c = 0xffffffff; for (const b of bytes) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
  const chunk = (type: string, data: Buffer) => {
    const body = Buffer.concat([Buffer.from(type, "ascii"), data]);
    const out = Buffer.alloc(body.length + 8);
    out.writeUInt32BE(data.length, 0); body.copy(out, 4); out.writeUInt32BE(crc32(body), body.length + 4);
    return out;
  };
  const solidPng = (r: number, g: number, b: number, side = 32) => {
    const header = Buffer.alloc(13); header.writeUInt32BE(side, 0); header.writeUInt32BE(side, 4); header[8] = 8; header[9] = 2;
    const row = Buffer.concat([Buffer.from([0]), Buffer.from(Array.from({ length: side }, () => [r, g, b]).flat())]);
    const raw = Buffer.concat(Array.from({ length: side }, () => row));
    return Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), chunk("IHDR", header), chunk("IDAT", deflateSync(raw)), chunk("IEND", Buffer.alloc(0))]);
  };

  const SHIPPED = "rgb(142, 130, 255) 0px 0px 0px 6px inset";
  const DEEP = "rgb(107, 92, 255) 0px 0px 0px 6px inset";
  const shadowOf = (page: Page, id: string) => page.locator(`#${id} .tile-frame`).evaluate(e => getComputedStyle(e, "::after").boxShadow);

  const feed = (ids: string[]) => ({
    heroes: homeFeed.heroes, channels: [],
    rows: [{ id: "row-0", title: "Shelf 0", kind: "CUSTOM", items: ids.map(id => card(id, `Story ${id}`)) }],
    tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
  });

  const pictures = async (page: Page) => {
    const errors: string[] = [];
    page.on("pageerror", error => errors.push(error.message));
    const colours: Record<string, Buffer> = { light: solidPng(0xeb, 0xe7, 0xdd), dark: solidPng(0x10, 0x10, 0x14), refused: solidPng(0xeb, 0xe7, 0xdd) };
    await page.route("**/api/tv/image/**", route => {
      const name = /image\/(light|dark|refused)-/.exec(route.request().url())?.[1] ?? "dark";
      // `refused` is the light picture the server admits another origin to: the tile still shows it (an <img> needs no CORS), the anonymous read the probe asks for is
      // blocked by the browser. (route.fulfill adds a permissive header itself to a request that carries an Origin, unless it is given one.)
      const headers = { "access-control-allow-origin": name === "refused" ? "http://elsewhere.invalid" : "*" };
      return route.fulfill({ status: 200, contentType: "image/png", headers, body: colours[name] });
    });
    return errors;
  };

  test("a near-white poster gets the deep line, a near-black one and a refused read keep the ring, and nothing throws", async ({ page }) => {
    const errors = await pictures(page);
    await boot(page, feed(["light", "dark", "refused"]));
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/ring-deep/);   // the read lands after the picture loads, before any key
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    expect(await shadowOf(page, "home-row-0-tile-0")).toBe(DEEP);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-tile-1")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    await expect(page.locator("#home-row-0-tile-1")).not.toHaveClass(/ring-deep/);
    expect(await shadowOf(page, "home-row-0-tile-1")).toBe(SHIPPED);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-tile-2")).toHaveClass(/focused/);
    await page.waitForTimeout(350);
    await expect(page.locator("#home-row-0-tile-2 img")).toHaveJSProperty("complete", true);   // the refused one still shows its picture
    await expect(page.locator("#home-row-0-tile-2")).not.toHaveClass(/ring-deep/);
    expect(await shadowOf(page, "home-row-0-tile-2")).toBe(SHIPPED);
    expect(errors).toEqual([]);
  });

  test("the shipped ring is the whole look when no read is allowed: every picture refused, every tile on #8e82ff", async ({ page }) => {
    const errors = await pictures(page);
    await boot(page, feed(["refused", "refused-b"]));
    await expect(page.locator("#home-row-0-tile-1 img")).toHaveJSProperty("complete", true);
    await page.keyboard.press("ArrowDown");
    await page.waitForTimeout(350);
    await expect(page.locator("#shell-body .ring-deep")).toHaveCount(0);
    expect(await shadowOf(page, "home-row-0-tile-0")).toBe(SHIPPED);
    expect(errors).toEqual([]);
  });
});
