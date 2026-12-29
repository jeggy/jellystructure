import { test, expect, type Page } from "@playwright/test";

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";
const card = (id: string) => ({ id, kind: "MOVIE", title: `Story ${id}`, year: 2024,
  genre: null, rating: null, poster_url: `/api/tv/image/${id}`, backdrop_url: null });

async function boot(page: Page, homeStatus = 200) {
  await page.route("**/api/tv/home", route => homeStatus === 200
    ? route.fulfill({ status: 200, contentType: "application/json",
      body: JSON.stringify({ heroes: [], channels: [], rows: [], tile_shape: "POSTER", hero_height_pct: 56 }) })
    : route.fulfill({ status: homeStatus, contentType: "application/json", body: "{}" }));
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([
      { userId: "viewer", displayName: "Test Viewer", token: "test-token" },
    ]));
  });
  await page.goto(SCREEN_URL);
  if (homeStatus === 200) await expect(page.locator("#nav-home.focused")).toBeVisible();
  else await expect(page.locator("#shell-body .load-failure")).toBeVisible();
}

// DEB-5693 (DEB-5685 FR-62): every tile shows a picture or its letters, on every page.
test.describe("every tile shows a picture or its letters (DEB-5685 FR-62)", () => {
  const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");
  const browse = (page: Page, items: object[]) => page.route("**/api/tv/browse?**", route => route.fulfill({
    status: 200, contentType: "application/json", body: JSON.stringify({ query: "", items, total: items.length }) }));
  const openMovies = async (page: Page) => {
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator(".browse-grid .home-tile").first()).toBeVisible();
  };

  test("a grid draws its posters when Home answered 500", async ({ page }) => {
    await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
    await browse(page, [card("amber"), card("birch")]);
    await boot(page, 500);
    await page.keyboard.press("ArrowUp");   // off the failure's Retry, onto the nav (the avatar remembered)
    for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#nav-home.focused")).toBeVisible();
    await openMovies(page);
    await expect.poll(() => page.locator(".browse-grid .tile-art img").count()).toBeGreaterThan(0);
  });

  test("a card with no poster_url draws its first two letters", async ({ page }) => {
    await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
    await browse(page, [{ ...card("plain"), title: "Quiet River", poster_url: null }, card("amber")]);
    await boot(page);
    await openMovies(page);
    await expect(page.locator("#browse-tile-0 .tile-art .tile-letters")).toHaveText("QU");
    await expect(page.locator("#browse-tile-0 .tile-art img")).toHaveCount(0);
    await expect(page.locator("#browse-tile-1 .tile-letters")).toHaveCount(0);
  });

  test("an image answered 404 draws the fallback, and is asked for again once its tile comes back", async ({ page }) => {
    const asked: string[] = [];
    await page.route("**/api/tv/image/**", route => {
      const url = route.request().url();
      if (!url.endsWith("/movie-0")) return route.fulfill({ status: 200, contentType: "image/png", body: PNG });
      asked.push(url);
      return route.fulfill({ status: 404, headers: { "cache-control": "no-store" }, body: "" });
    });
    await browse(page, Array.from({ length: 130 }, (_, i) => card(`movie-${i}`)));
    await boot(page);
    await openMovies(page);
    await expect(page.locator("#browse-tile-0 .tile-art .tile-letters")).toHaveText("ST");
    expect(asked.length).toBe(1);
    // Twenty rows down, tile 0 is more than a screen away and gives its slot up.
    for (let i = 0; i < 20; i++) await page.keyboard.press("ArrowDown");
    await expect(page.locator("#browse-tile-120.focused")).toBeVisible();
    await expect(page.locator("#browse-tile-0 .tile-art > *")).toHaveCount(0);
    for (let i = 0; i < 20; i++) await page.keyboard.press("ArrowUp");
    await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
    await expect.poll(() => asked.length).toBe(2);
    await expect(page.locator("#browse-tile-0 .tile-art .tile-letters")).toHaveText("ST");
  });
});

test("Movies and Series use their browse kinds and preserve server order (DEB-4659 FR-6)", async ({ page }) => {
  const calls: string[] = [];
  await page.route("**/api/tv/browse?**", route => {
    const url = new URL(route.request().url());
    calls.push(url.searchParams.get("kind")!);
    return route.fulfill({ status: 200, contentType: "application/json",
      body: JSON.stringify({ query: "", items: [card("amber"), card("birch")], total: 2 }) });
  });
  await boot(page);
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator(".browse-grid .tile-title")).toHaveText(["Story amber", "Story birch"]);
  await expect(page.locator(".browse-count")).toHaveText("2 titles");
  await page.keyboard.press("Escape");
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator(".browse-grid .tile-title")).toHaveText(["Story amber", "Story birch"]);
  expect(calls).toEqual(["movie", "series"]);
  await expect(page.locator(".browse-page [class*=filter], .browse-page [class*=facet]")).toHaveCount(0);
});

test("grid requests the next page near its end and Back restores tile focus (DEB-4659 FR-6)", async ({ page }) => {
  const pages: number[] = [];
  await page.route("**/api/tv/browse?**", route => {
    const url = new URL(route.request().url());
    const pageNumber = Number(url.searchParams.get("page"));
    pages.push(pageNumber);
    return route.fulfill({ status: 200, contentType: "application/json",
      body: JSON.stringify({ query: "", items: pageNumber === 1
        ? Array.from({ length: 60 }, (_, i) => card(`movie-${i}`)) : [card("movie-60")], total: 61 }) });
  });
  await boot(page);
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator(".browse-grid .home-tile")).toHaveCount(60);
  for (let row = 0; row < 8; row++) await page.keyboard.press("ArrowDown");
  await expect(page.locator("#browse-tile-48.focused")).toBeVisible();
  await expect(page.locator(".browse-grid .home-tile")).toHaveCount(61);
  expect(pages).toEqual([1, 2]);
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell-body .load-failure-title")).toBeVisible();   // the page opened; its facts are not mocked, so it ends in a failure block whichever title the backend's answer earns (FR-20: loading is a wordless skeleton; DEB-6700: the unmocked 401 is readable now)
  await page.keyboard.press("Escape");
  await expect(page.locator("#browse-tile-48.focused")).toBeVisible();
});

test("My List opens from the avatar and shows the Android TV empty line (DEB-4659 FR-6)", async ({ page }) => {
  const calls: string[] = [];
  await page.route("**/api/tv/browse?**", route => {
    calls.push(new URL(route.request().url()).searchParams.get("kind")!);
    return route.fulfill({ status: 200, contentType: "application/json",
      body: JSON.stringify({ query: "", items: [], total: 0 }) });
  });
  await boot(page);
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator("#profile-menu.on")).toBeVisible();
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  await expect(page.locator(".browse-empty")).toHaveText("Add a title with ⋯ More › + My List on its page.");
  expect(calls).toEqual(["mylist"]);
  await page.keyboard.press("Escape");
  await expect(page.locator("#nav-profile.focused")).toBeVisible();
});

test("a grid's first row keeps the page at its top and a later row rests 248 px from the top (DEB-5487, FR-39)", async ({ page }) => {
  await page.route("**/api/tv/browse?**", route => route.fulfill({ status: 200, contentType: "application/json",
    body: JSON.stringify({ query: "", items: Array.from({ length: 30 }, (_, i) => card(`movie-${i}`)), total: 30 }) }));
  await boot(page);
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
  const layoutTop = (selector: string) => page.locator(selector).evaluate(element => {
    const rect = element.getBoundingClientRect();
    return rect.top + (rect.height - (element as HTMLElement).offsetHeight) / 2;
  });
  const natural = await layoutTop("#browse-tile-0");
  expect(await page.locator(".browse-page").evaluate(element => new DOMMatrix(getComputedStyle(element).transform).m42)).toBe(0);
  for (const row of [1, 2, 4]) {
    for (let step = 0; step < (row === 4 ? 2 : 1); step++) await page.keyboard.press("ArrowDown");
    await expect(page.locator(`#browse-tile-${row * 6}.focused`)).toBeVisible();
    await expect.poll(async () => Math.abs(await layoutTop(`#browse-tile-${row * 6}`) - 248), { timeout: 4000 }).toBeLessThanOrEqual(2);
    expect(await page.locator("#shell-body").evaluate(body => body.scrollTop)).toBe(0);
  }
  // Back to the first row: the page returns to its top.
  for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowUp");
  await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
  await expect.poll(() => layoutTop("#browse-tile-0"), { timeout: 4000 }).toBeCloseTo(natural, 0);
});

// DEB-9858 (FR-66) — a grid is a lattice: Up is the poster above and only the first row leaves for the tab; Up and Down keep the column.
test.describe("Tizen Up and Down inside a grid stay in the grid (DEB-9858, FR-66)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });

  async function openMovies(page: Page, count: number) {
    await page.route("**/api/tv/browse?**", route => route.fulfill({ status: 200, contentType: "application/json",
      body: JSON.stringify({ query: "", items: Array.from({ length: count }, (_, i) => card(`movie-${i}`)), total: count }) }));
    await boot(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
  }
  /** One press, then the one target that holds the focus. */
  async function press(page: Page, key: string, lands: string) {
    await page.keyboard.press(key);
    await expect(page.locator(".shell-target.focused")).toHaveId(lands);
  }

  test("Up from the third row is the poster above, and only the first row reaches the tab", async ({ page }) => {
    await openMovies(page, 30);
    await press(page, "ArrowDown", "browse-tile-6");
    await press(page, "ArrowDown", "browse-tile-12");
    await press(page, "ArrowRight", "browse-tile-13");
    await press(page, "ArrowUp", "browse-tile-7");                                    // the report: this press landed on #nav-movies
    // FR-39 — the row it came to rests on the line, as it does on the way down.
    await expect.poll(() => page.locator("#browse-tile-7").evaluate(element => {
      const rect = element.getBoundingClientRect();
      return Math.abs(rect.top + (rect.height - (element as HTMLElement).offsetHeight) / 2 - 248);
    }), { timeout: 4000 }).toBeLessThanOrEqual(2);
    await press(page, "ArrowUp", "browse-tile-1");
    await press(page, "ArrowUp", "nav-movies");
    await press(page, "ArrowDown", "browse-tile-1");                                  // back in on the tile it left (FR-4)
  });

  test("Up and Down keep the column over a row's remembered tile", async ({ page }) => {
    await openMovies(page, 30);
    await press(page, "ArrowDown", "browse-tile-6");
    await press(page, "ArrowDown", "browse-tile-12");
    await press(page, "ArrowUp", "browse-tile-6");
    await press(page, "ArrowUp", "browse-tile-0");                                    // rows 1 and 2 now remember their first tile
    for (const tile of [1, 2, 3]) await press(page, "ArrowRight", `browse-tile-${tile}`);
    await press(page, "ArrowDown", "browse-tile-9");
    await press(page, "ArrowDown", "browse-tile-15");
    await press(page, "ArrowLeft", "browse-tile-14");
    await press(page, "ArrowUp", "browse-tile-8");                                    // row 1 remembers tile 9
  });

  test("Down into a short last row takes its last tile, and Up from there the tile above it", async ({ page }) => {
    await openMovies(page, 15);                                                        // rows of 6, 6 and 3
    await press(page, "ArrowDown", "browse-tile-6");
    for (const tile of [7, 8, 9, 10]) await press(page, "ArrowRight", `browse-tile-${tile}`);
    await press(page, "ArrowDown", "browse-tile-14");
    await press(page, "ArrowUp", "browse-tile-8");
    await press(page, "ArrowDown", "browse-tile-14");
    await press(page, "ArrowDown", "browse-tile-14");                                  // the last row: Down stays
  });
});

// DEB-5852 (FR-1) — a grid keeps six columns, so its tiles grow with the 1920 px page and keep the poster's 2:3 shape.
test("Tizen a grid keeps six columns and its posters their 2:3 shape at 1920 x 1080 (DEB-5852, FR-1)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.route("**/api/tv/browse?**", route => route.fulfill({ status: 200, contentType: "application/json",
    body: JSON.stringify({ query: "", items: Array.from({ length: 18 }, (_, i) => card(`movie-${i}`)), total: 18 }) }));
  await boot(page);
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
  const grid = await page.evaluate(() => {
    const tiles = Array.from(document.querySelectorAll<HTMLElement>(".browse-grid .home-tile"));
    const lefts = new Set(tiles.map(tile => tile.offsetLeft));
    const art = tiles[0].querySelector<HTMLElement>(".tile-art")!;
    return { columns: lefts.size, width: art.offsetWidth, height: art.offsetHeight, radius: getComputedStyle(art).borderTopLeftRadius };
  });
  expect(grid.columns).toBe(6);
  expect(grid.width).toBeGreaterThan(240);
  expect(Math.abs(grid.height - grid.width * 1.5)).toBeLessThanOrEqual(1);
  expect(grid.radius).toBe("24px");
});

// DEB-5698 (DEB-5685 FR-64) — a long grid grows by appending and draws only the rows near the focus; boxes of the same height hold the rest.
test.describe("a long grid stays light (DEB-5685 FR-64)", () => {
  const PAGES = 10;
  const ROWS = (PAGES * 60) / 6;
  /** What the grid holds in the DOM, and how tall each part of it is. */
  const measure = (page: Page) => page.evaluate(() => {
    const tiles = Array.from(document.querySelectorAll<HTMLElement>(".browse-grid .home-tile"));
    const grid = document.querySelector<HTMLElement>(".browse-grid")!;
    const gaps = Array.from(document.querySelectorAll<HTMLElement>(".browse-grid .browse-gap"));
    const style = getComputedStyle(tiles[0]);
    const pitch = tiles[0].offsetHeight + parseFloat(style.marginTop) + parseFloat(style.marginBottom);
    const rows = new Set(tiles.map(tile => tile.getAttribute("data-row")));
    return { tiles: tiles.length, gaps: gaps.length, rows: rows.size, pitch, height: grid.offsetHeight, viewport: window.innerHeight,
      firstIndex: Number(tiles[0].id.replace("browse-tile-", "")), lastIndex: Number(tiles[tiles.length - 1].id.replace("browse-tile-", "")) };
  });

  async function openGrid(page: Page) {
    const asked: number[] = [];
    await page.route("**/api/tv/browse?**", route => {
      const n = Number(new URL(route.request().url()).searchParams.get("page"));
      asked.push(n);
      return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ query: "",
        items: Array.from({ length: 60 }, (_, i) => card(`movie-${(n - 1) * 60 + i}`)), total: PAGES * 60 }) });
    });
    await boot(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
    return asked;
  }

  test("10 pages append: a drawn tile stays the same node through each, and the DOM holds the windowed rows only", async ({ page }) => {
    const asked = await openGrid(page);
    const first = await measure(page);
    expect(first.tiles).toBe(60);                                                      // the first page is all within range
    const reach = 3 * Math.ceil(first.viewport / first.pitch);

    const firstTile = await page.locator("#browse-tile-0").elementHandle();
    let appends = 1;
    for (let row = 1; row < ROWS; row++) {
      // The tile in focus before the press: a page appended meanwhile must leave it where it is.
      const held = await page.locator(`#browse-tile-${(row - 1) * 6}`).elementHandle();
      await expect.poll(() => asked.length * 10 > row).toBe(true);                     // the page with the next row has been asked for ...
      await expect(page.locator(`#browse-tile-${row * 6}`)).toHaveCount(1);             // ... and appended
      await page.keyboard.press("ArrowDown");
      await expect(page.locator(`#browse-tile-${row * 6}.focused`)).toBeVisible();
      if (asked.length > appends) {
        appends = asked.length;
        expect(await held!.evaluate(node => node.isConnected), `the tile of row ${row - 1} after page ${asked.length} was appended`).toBe(true);
        if (appends === 2) expect(await firstTile!.evaluate(node => node.isConnected), "the first tile after page 2").toBe(true);
      }
      const now = await measure(page);
      expect(now.rows).toBeLessThanOrEqual(2 * reach + 1);
      expect(now.tiles).toBeLessThanOrEqual(6 * (2 * reach + 1));
      expect(now.firstIndex).toBeGreaterThanOrEqual(Math.max(0, row - reach) * 6);
      await held!.dispose();
    }
    expect(asked).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9, 10]);
    const end = await measure(page);
    expect(end.gaps).toBeGreaterThan(0);
    // The boxes hold the place of every row that is not drawn, so the grid is as tall as 100 rows of tiles: nothing moved.
    expect(Math.abs(end.height - ROWS * end.pitch)).toBeLessThanOrEqual(2);
    // FR-39 — the focused row still rests 248 px from the top.
    await expect.poll(async () => Math.abs(await page.locator("#browse-tile-594").evaluate(element => {
      const rect = element.getBoundingClientRect();
      return rect.top + (rect.height - (element as HTMLElement).offsetHeight) / 2;
    }) - 248), { timeout: 4000 }).toBeLessThanOrEqual(2);
  });

  test("scrolling back up draws the rows again as the focus comes to them", async ({ page }) => {
    const asked = await openGrid(page);
    for (let row = 1; row < ROWS; row++) {
      await expect(page.locator(`#browse-tile-${row * 6}`)).toHaveCount(1);          // a page still loading is waited for
      await page.keyboard.press("ArrowDown");
      await expect(page.locator(`#browse-tile-${row * 6}.focused`)).toBeVisible();
    }
    expect(asked.length).toBe(PAGES);
    await expect(page.locator("#browse-tile-0")).toHaveCount(0);                      // far above: a box holds its place
    const bottom = await measure(page);
    const reach = 3 * Math.ceil(bottom.viewport / bottom.pitch);
    // Up to the top, a row for each press (DEB-9858, FR-66; it passed through the tab before): the drawn rows follow
    // the focus, one target is focused throughout, and the grid is as tall as ever.
    const focusedTile = () => page.evaluate(() => Number(document.querySelector(".browse-grid .focused")?.id.replace("browse-tile-", "") ?? -1));
    let tile = 99 * 6;
    for (let press = 0; press < 400 && tile >= 12; press++) {                         // (never mind which tile each press lands on)
      await page.keyboard.press("ArrowUp");
      const now = await measure(page);
      expect(now.tiles).toBeLessThanOrEqual(6 * (2 * reach + 1));
      expect(await page.locator(".shell-target.focused").count()).toBe(1);
      expect(Math.abs(now.height - ROWS * now.pitch)).toBeLessThanOrEqual(2);
      tile = (await focusedTile()) < 0 ? tile : await focusedTile();
    }
    expect(tile).toBeLessThan(12);                                                    // FR-4 brought it to the top rows
    const top = await measure(page);
    expect(top.firstIndex).toBe(0);
    expect(top.lastIndex).toBeGreaterThanOrEqual(reach * 6);                          // the rows below the focus are drawn again too
    expect(top.tiles).toBeLessThanOrEqual(6 * (reach + 2));                    // rows 0 to the focused row (at most 1) plus the reach below
    await expect(page.locator("#browse-tile-0")).toHaveCount(1);
  });
});

// DEB-7460 (DEB-7398 FR-1, FR-2, FR-4, FR-5, FR-7) — the browse page's header is one line: the title left, `◂ crumb · role · count`
// right-aligned to the page padding. The backend is stood in for by page.route; this proves the geometry the page draws from screen.css.
test.describe("the browse header is one line (DEB-7398 FR-7)", () => {
  test.use({ viewport: { width: 1920, height: 1080 } });
  const API = "http://app:9505";
  const seed = { children: [{ kind: "cond", facet: "genre", values: ["drama"] }] };
  const cards = (n: number) => Array.from({ length: n }, (_, i) => ({ ...card(`w${i}`), title: `W ${i}` }));
  const LONG = "A Remarkably Long Title That Goes On And On Past Any Sensible Width For A Header, And Then Further Still Again";

  type Mock = { title?: string; person?: string; crumb?: string; held?: Promise<void> };
  async function boot(page: Page, { title = "Shelf a", person = "Bo Marsh", crumb = "A Quiet Crumb Title", held }: Mock = {}) {
    await page.routeWebSocket(/\/api\/tv\/events/, () => {});
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    const feed = { heroes: [], channels: [], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
      rows: [{ id: "a", title, kind: "CUSTOM", items: cards(9), seedQuery: seed }] };
    await page.route(`${API}/**`, async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") return json(route, 200, feed);
      if (path === "/api/tv/movie/w0") return json(route, 200, { card: { ...card("w0"), title: crumb }, synopsis: "A story.", runtime: 90, related: [], logo_url: null,
        cast: [{ id: "102", name: person, role: "Director", image_url: null }] });
      if (path === "/api/tv/browse/seeded") {
        if (held) await held;
        return json(route, 200, { items: cards(12).map(c => ({ card: c })), total: 12 });
      }
      if (path === "/api/tv/playstate") return json(route, 200, {});
      if (path.startsWith("/api/tv/image/") || path.startsWith("/api/tv/playback/")) return route.fulfill({ status: 204 });
      return json(route, 404);
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#shell-body .home-feed")).toBeVisible();
  }

  const openRowSeed = async (page: Page) => {
    for (let i = 0; i < 9; i++) await page.keyboard.press("ArrowRight");
    await expect(page.locator("#home-row-0-see-all")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
  };
  const openPerson = async (page: Page) => {
    await page.keyboard.press("Enter");                              // the first tile's title page
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
    await page.keyboard.press("ArrowDown");                          // DEB-9839 FR-6: the open tab (Cast & Crew) ...
    await page.keyboard.press("ArrowDown");                          // ... then its first face
    await expect(page.locator("#detail-cast-0")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
  };
  const rect = (page: Page, selector: string) => page.locator(selector).evaluate(el => { const r = el.getBoundingClientRect(); return { l: r.left, r: r.right, t: r.top, b: r.bottom }; });
  /** The page's right padding edge: where #shell-body's content ends. */
  const pageRight = (page: Page) => page.locator("#shell-body").evaluate(el => el.getBoundingClientRect().right - parseFloat(getComputedStyle(el).paddingRight));
  const near = (a: number, b: number, tolerance = 1) => expect(Math.abs(a - b)).toBeLessThanOrEqual(tolerance);

  test("a row-seed page: the title and the count share one line, the count at the page's right padding, no breadcrumb", async ({ page }) => {
    await boot(page);
    await openRowSeed(page);
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    await expect(page.locator(".browse-crumb, .browse-role, .browse-dot")).toHaveCount(0);   // FR-55: no breadcrumb, so the cluster is the count alone
    const heading = await rect(page, ".browse-heading");
    const count = await rect(page, ".browse-count");
    expect(count.t).toBeLessThan(heading.b);                          // their boxes overlap vertically: one line
    expect(count.b).toBeGreaterThan(heading.t);
    expect(heading.l).toBeLessThan(count.l);
    near(count.r, await pageRight(page));
    expect(await page.locator(".browse-count").evaluate(el => getComputedStyle(el).fontSize)).toBe("26px");
  });

  test("a person page: heading, then ◂ crumb · role · count on the same line, right-aligned, 12 px either side of each middot", async ({ page }) => {
    await boot(page);
    await openPerson(page);
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    await expect(page.locator(".browse-crumb")).toHaveText("A Quiet Crumb Title");
    await expect(page.locator(".browse-role")).toHaveText("Director");
    await expect(page.locator(".browse-dot")).toHaveCount(2);
    const heading = await rect(page, ".browse-heading");
    const count = await rect(page, ".browse-count");
    const crumb = await rect(page, ".browse-crumb");
    expect(count.t).toBeLessThan(heading.b);
    expect(count.b).toBeGreaterThan(heading.t);
    expect(crumb.l).toBeGreaterThan(heading.r);                      // the cluster is to the right of the title
    near(count.r, await pageRight(page));
    const dots = await page.locator(".browse-dot").evaluateAll(els => els.map(el => { const r = el.getBoundingClientRect(); return [el.previousElementSibling!.getBoundingClientRect().right, r.left, r.right, el.nextElementSibling!.getBoundingClientRect().left]; }));
    for (const [before, left, right, after] of dots) { near(left - before, 12); near(after - right, 12); }
  });

  test("a long person name ellipsises with 24 px before the cluster; the breadcrumb stays within 420 px; the count is whole", async ({ page }) => {
    await boot(page, { person: LONG });
    await openPerson(page);
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    const heading = await page.locator(".browse-heading").evaluate(el => ({ over: el.scrollWidth > el.clientWidth, r: el.getBoundingClientRect().right }));
    expect(heading.over).toBe(true);
    const crumb = await rect(page, ".browse-crumb");
    const count = await rect(page, ".browse-count");
    expect(crumb.r - crumb.l).toBeLessThanOrEqual(420);
    expect(crumb.l - heading.r).toBeGreaterThanOrEqual(23);
    near(count.r, await pageRight(page));
    expect(await page.locator(".browse-count").evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
  });

  test("an ellipsised breadcrumb ends at its …, with no gap inside its box, and the ◂ is drawn at the line's size with room after it (DEB-7508)", async ({ page }) => {
    await boot(page, { crumb: "A Quiet Crumb Title That Runs Well Past The Cap Of Four Hundred And Twenty Pixels" });
    await openPerson(page);
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    const crumb = await page.locator(".browse-crumb").evaluate(el => {
      const text = el.lastChild as Text;
      const range = document.createRange();
      range.selectNodeContents(text);
      const box = el.getBoundingClientRect(), t = range.getBoundingClientRect(), back = el.querySelector(".browse-back")!.getBoundingClientRect();
      return { text: text.data, overflow: el.scrollWidth - el.clientWidth, boxRight: box.right, textRight: t.right, textLeft: t.left, backRight: back.right, backWidth: back.width, backHeight: back.height };
    });
    expect(crumb.text.endsWith("\u2026")).toBe(true);
    expect(crumb.text.endsWith(" \u2026")).toBe(false);                // no space before the …
    expect(crumb.overflow).toBeLessThanOrEqual(0);                      // it fits: CSS had nothing left to cut
    near(crumb.boxRight, crumb.textRight);                              // FR-4: the box ends at the …
    expect(crumb.backHeight).toBeGreaterThanOrEqual(14);                // the ◂ reads at the line's size (26 px), not a third of it
    expect(crumb.textLeft - crumb.backRight).toBeGreaterThanOrEqual(7); // and a space after it
    const dots = await page.locator(".browse-dot").evaluateAll(els => els.map(el => { const r = el.getBoundingClientRect(); return [el.previousElementSibling!.getBoundingClientRect().right, r.left, r.right, el.nextElementSibling!.getBoundingClientRect().left]; }));
    for (const [before, left, right, after] of dots) { near(left - before, 12); near(after - right, 12); }
  });

  test("a long row title ellipsises on one line and the count stays whole at the right padding", async ({ page }) => {
    await boot(page, { title: LONG });
    await openRowSeed(page);
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    const heading = await page.locator(".browse-heading").evaluate(el => ({ over: el.scrollWidth > el.clientWidth, r: el.getBoundingClientRect().right, text: getComputedStyle(el).textOverflow }));
    expect(heading.over).toBe(true);                                 // it did not fit, and it ellipsised
    expect(heading.text).toBe("ellipsis");
    const count = await rect(page, ".browse-count");
    expect(count.r - count.l).toBeGreaterThan(100);                  // the count is whole, not squeezed
    near(count.r, await pageRight(page));
    expect(count.l - heading.r).toBeGreaterThanOrEqual(23);          // FR-2: at least 24 px between the title and the cluster
    expect(await page.locator(".browse-count").evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
  });

  test("the header is the same height loading as loaded, and the skeleton sits where the count lands (FR-5)", async ({ page }) => {
    let release!: () => void;
    const held = new Promise<void>(resolve => { release = resolve; });
    await boot(page, { held });
    await openRowSeed(page);
    await expect(page.locator(".browse-head .skel-count")).toBeVisible();
    await page.waitForTimeout(500);                                  // the page's slide-in (.lane-page, 220 ms) has settled
    const loading = await rect(page, ".browse-head");
    const loadingPage = await rect(page, ".browse-page");
    const bar = await rect(page, ".browse-head .skel-count");
    release();
    await expect(page.locator(".browse-count")).toHaveText("12 titles");
    await expect(page.locator(".browse-head .skel-count")).toHaveCount(0);
    const loaded = await rect(page, ".browse-head");
    const loadedPage = await rect(page, ".browse-page");
    const count = await rect(page, ".browse-count");
    near(loaded.b - loaded.t, loading.b - loading.t);
    near(loaded.t - loadedPage.t, loading.t - loadingPage.t);         // measured from the page: the shell's own lane scroll (a skeleton holds the focus) is not the header
    near(count.r, bar.r);                                            // the skeleton's right edge is the count's
  });
});
