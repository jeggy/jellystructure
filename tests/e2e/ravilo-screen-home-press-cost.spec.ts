import { test, expect, Page } from "@playwright/test";

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";

// DEB-9857 (DEB-4654, FR-69) — a press costs what is near focus, not what the page holds. Home draws every row of its feed, and a
// press used to measure every tile of every row: a layout read (offsetTop, getBoundingClientRect, …) makes the engine check the
// page first, so a long Home answered the remote several times slower than a grid. What is counted here is those reads, from the
// key to a second after it (the move's end runs FR-42's image pass again), and which row's tiles they were made on.
const ROWS = 24;
const PER_ROW = 20;
/** Rows further than this from the focused one hold no tile a press can land on, show or keep an image for at 1920 × 1080. */
const NEAR_ROWS = 5;

const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");

const card = (id: string, title: string) => ({
  id, kind: "MOVIE", title, year: 2024, genre: null, rating: null,
  poster_url: `/api/tv/image/${id}-poster`, backdrop_url: `/api/tv/image/${id}-backdrop`,
});

const feed = {
  heroes: [{ item: card("hero-a", "Harbor Lights"), tagline_kicker: "Featured",
    backdrop_url: "/api/tv/image/hero-a-backdrop", logo_url: null, badge: null, synopsis: "A voyage begins." }],
  channels: [],
  rows: Array.from({ length: ROWS }, (_, row) => ({
    id: `row-${row}`, title: `Shelf ${row}`, kind: "CUSTOM",
    items: Array.from({ length: PER_ROW }, (_, tile) => card(`r${row}-t${tile}`, `Story ${row}-${tile}`)),
  })),
  tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
};

type Reads = { total: number, rows: Record<string, number> };

async function boot(page: Page) {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.route("**/api/tv/image/**", route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  await page.route("**/api/tv/home", route => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(feed) }));
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    const reads = { total: 0, rows: {} as Record<string, number> };
    (window as any).__layoutReads = reads;
    const note = (element: Element) => {
      reads.total++;
      const row = element.closest("#shell-body .home-tile")?.getAttribute("data-row");
      if (row) reads.rows[row] = (reads.rows[row] ?? 0) + 1;
    };
    for (const name of ["offsetLeft", "offsetTop", "offsetParent", "offsetWidth", "offsetHeight"]) {
      const own = Object.getOwnPropertyDescriptor(HTMLElement.prototype, name)!;
      Object.defineProperty(HTMLElement.prototype, name, { configurable: true, get() { note(this); return own.get!.call(this); } });
    }
    const rect = Element.prototype.getBoundingClientRect;
    Element.prototype.getBoundingClientRect = function () { note(this); return rect.call(this); };
  });
  await page.goto(SCREEN_URL);
  await expect(page.locator("#shell-body .home-feed")).toBeVisible();
  await expect(page.locator("#home-hero")).toHaveClass(/focused/);
}

/** Presses [key], waits for [lands] to hold the ring and for the move to end, and gives back the layout reads the press made. */
async function press(page: Page, key: string, lands: string): Promise<Reads> {
  await page.evaluate(() => { const reads = (window as any).__layoutReads; reads.total = 0; reads.rows = {}; });
  await page.keyboard.press(key);
  await page.waitForTimeout(1000);
  // Read before the locator below looks: Playwright measures the element it waits for.
  const reads = await page.evaluate(() => JSON.parse(JSON.stringify((window as any).__layoutReads)) as Reads);
  await expect(page.locator(lands)).toHaveClass(/focused/);
  return reads;
}

/** Down from the hero to the first tile of [row]. */
async function toRow(page: Page, row: number) {
  for (let at = 0; at <= row; at++) {
    await page.keyboard.press("ArrowDown");
    await expect(page.locator(`#home-row-${at}-tile-0`)).toHaveClass(/focused/);
  }
  await page.waitForTimeout(1000);
}

const farRows = (reads: Reads, focused: number) =>
  Object.keys(reads.rows).filter(row => Math.abs(Number(row.replace("row-", "")) - focused) > NEAR_ROWS);

test("Tizen Down and Up on a long Home measure no tile far from focus (DEB-9857, FR-69)", async ({ page }) => {
  await boot(page);
  await toRow(page, 10);
  const down = await press(page, "ArrowDown", "#home-row-11-tile-0");
  expect(down.rows["row-11"]).toBeGreaterThan(0);   // the count works: the row the press lands on is measured
  expect(farRows(down, 11)).toEqual([]);
  expect(down.total).toBeLessThan(6000);
  const up = await press(page, "ArrowUp", "#home-row-10-tile-0");
  expect(up.rows["row-10"]).toBeGreaterThan(0);
  expect(farRows(up, 10)).toEqual([]);
  expect(up.total).toBeLessThan(6000);
});

test("Tizen Right and Left in a Home row measure no tile far from focus (DEB-9857, FR-69)", async ({ page }) => {
  await boot(page);
  await toRow(page, 10);
  const right = await press(page, "ArrowRight", "#home-row-10-tile-1");
  expect(right.rows["row-10"]).toBeGreaterThan(0);
  expect(farRows(right, 10)).toEqual([]);
  expect(right.total).toBeLessThan(4000);
  const left = await press(page, "ArrowLeft", "#home-row-10-tile-0");
  expect(farRows(left, 10)).toEqual([]);
  expect(left.total).toBeLessThan(4000);
});

test("Tizen a press in the bar measures no row of the Home under it beyond the first screen (DEB-9857, FR-69)", async ({ page }) => {
  await boot(page);
  await page.keyboard.press("ArrowUp");
  await expect(page.locator(".shell-target.focused")).toHaveAttribute("data-row", "bar");
  for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowLeft");
  await expect(page.locator("#nav-home")).toHaveClass(/focused/);
  await page.waitForTimeout(1000);
  const right = await press(page, "ArrowRight", "#nav-movies");
  expect(farRows(right, 0)).toEqual([]);
  expect(right.total).toBeLessThan(1500);
  const left = await press(page, "ArrowLeft", "#nav-home");
  expect(farRows(left, 0)).toEqual([]);
  expect(left.total).toBeLessThan(1500);
});
