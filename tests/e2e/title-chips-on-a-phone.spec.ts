import { test, expect, Browser, BrowserContext, Page } from "@playwright/test";
import { ensureScannedLibrary } from "./helpers/library";

/**
 * DEB-9366 (specs/requirements/the-admin-is-sized-for-a-thumb-on-a-touch-screen.md, DEB-8244 FR-4, amendment 2026-12-19) — on a phone the ✕ inside a
 * `.chip` is the tap target, not the chip's own 44 px overlay (`.chip::after`).
 *
 * The title page is the real one, served by the real backend over the fixture film. Its detail is rewritten in the browser (`page.route`) to carry four
 * tags and three genres, and to be a film or a home video, so no stored title is edited; the PATCH the chip sends is answered in the browser too and its
 * body is what is asserted. The broad check walks every chip that holds a control on the pages this suite can open and asks the browser what a tap at
 * the control's centre lands on — the class of defect DEB-8784 (`.cw-chip .x`) and this row are two instances of.
 *
 * Runs after scan-fixture.spec.ts (workers: 1, filename order), whose scan puts the fixture films in the library; it takes the first film the server lists
 * and skips when there is none.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const TAGS = ["alpha", "bravo", "charlie", "delta"];
const GENRES = ["Drama", "Comedy", "Thriller"];
const PHONE = { width: 412, height: 915 };
const DESKTOP = { width: 1280, height: 900 };

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('[id="username"], input[name="username"], input[type="text"]', JF_USER);
  await page.fill('[id="password"], input[name="password"], input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

type Patch = { tags?: string[]; genres?: string[] };

/** Serves the title's detail with the stand-in tags and genres and the given kind; answers its metadata PATCH from the body it was sent. */
async function standIn(page: Page, id: string, kind: "MOVIE" | "HOME_VIDEO"): Promise<Patch[]> {
  const patches: Patch[] = [];
  let current: any = null;
  await page.route(new RegExp(`/api/media/${id}$`), async (route) => {
    const res = await route.fetch();
    const item = await res.json();
    current = { ...item, kind, tags: TAGS, genres: GENRES, tmdbGenres: [] };
    await route.fulfill({ response: res, json: current });
  });
  await page.route(new RegExp(`/api/media/${id}/metadata$`), async (route) => {
    if (route.request().method() !== "PATCH") return route.continue();
    const body = JSON.parse(route.request().postData() ?? "{}");
    patches.push(body);
    current = { ...current, tags: body.tags ?? current.tags, genres: body.genres ?? current.genres };
    await route.fulfill({ json: current });
  });
  return patches;
}

/** The control at the centre of `selector` is what a tap there lands on: the hit-test is the control itself, or something inside it. */
async function hitsOwnCentre(page: Page, selector: string): Promise<boolean[]> {
  return page.evaluate((sel) => {
    return Array.from(document.querySelectorAll(sel)).map((el) => {
      (el as HTMLElement).scrollIntoView({ block: "center" });
      const r = el.getBoundingClientRect();
      const hit = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2);
      return hit === el || el.contains(hit);
    });
  }, selector);
}

test.describe.serial("a chip's control on a phone (DEB-9366)", () => {
  let storage: Awaited<ReturnType<BrowserContext["storageState"]>>;
  let filmId: string | null = null;
  let seriesId: string | null = null;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    const ctx = await browser.newContext();
    const page = await ctx.newPage();
    await login(page);
    await ensureScannedLibrary(page.request);   // DEB-11604 — scan-fixture.spec.ts is not always in this shard
    filmId = (await (await page.request.get("/api/media?kind=MOVIE&pageSize=5")).json()).items?.[0]?.id ?? null;
    seriesId = (await (await page.request.get("/api/media?kind=TV_SHOW&pageSize=5")).json()).items?.[0]?.id ?? null;
    storage = await ctx.storageState();
    await ctx.close();
  });

  const phone = (browser: Browser) => browser.newContext({ storageState: storage, viewport: PHONE, hasTouch: true, isMobile: true });
  const desktop = (browser: Browser) => browser.newContext({ storageState: storage, viewport: DESKTOP });

  for (const kind of ["MOVIE", "HOME_VIDEO"] as const) {
    test(`phone, ${kind}: every tag ✕ and genre ✕ is the tap target, and a tap on each removes its chip with one PATCH`, async ({ browser }) => {
      const ctx = await phone(browser);
      const page = await ctx.newPage();
      const patches = await standIn(page, filmId!, kind);
      await page.goto(`/#/media/${filmId}`);
      await expect(page.locator("#tags-chips .tag-rm")).toHaveCount(TAGS.length, { timeout: 15_000 });
      await expect(page.locator("#genres-chips .genre-rm")).toHaveCount(GENRES.length);
      expect(await page.evaluate(() => matchMedia("(pointer: coarse)").matches)).toBe(true);

      expect(await hitsOwnCentre(page, "#tags-chips .tag-rm")).toEqual(TAGS.map(() => true));
      expect(await hitsOwnCentre(page, "#genres-chips .genre-rm")).toEqual(GENRES.map(() => true));

      await page.locator('#tags-chips .tag-rm[data-tag="bravo"]').tap();
      await expect(page.locator("#tags-chips .tag-rm")).toHaveCount(TAGS.length - 1);
      await expect.poll(() => patches.length).toBe(1);
      expect(patches[0].tags).toEqual(["alpha", "charlie", "delta"]);

      await page.locator('#genres-chips .genre-rm[data-genre="Comedy"]').tap();
      await expect(page.locator("#genres-chips .genre-rm")).toHaveCount(GENRES.length - 1);
      await expect.poll(() => patches.length).toBe(2);
      expect(patches[1].genres).toEqual(["Drama", "Thriller"]);
      await ctx.close();
    });
  }

  test("desktop, a mouse at 1280 px: the same ✕ are the target and a click removes the chip with one PATCH", async ({ browser }) => {
    const ctx = await desktop(browser);
    const page = await ctx.newPage();
    const patches = await standIn(page, filmId!, "MOVIE");
    await page.goto(`/#/media/${filmId}`);
    await expect(page.locator("#tags-chips .tag-rm")).toHaveCount(TAGS.length, { timeout: 15_000 });
    expect(await page.evaluate(() => matchMedia("(pointer: coarse)").matches)).toBe(false);
    expect(await hitsOwnCentre(page, "#tags-chips .tag-rm")).toEqual(TAGS.map(() => true));
    expect(await hitsOwnCentre(page, "#genres-chips .genre-rm")).toEqual(GENRES.map(() => true));

    await page.locator('#tags-chips .tag-rm[data-tag="delta"]').click();
    await expect(page.locator("#tags-chips .tag-rm")).toHaveCount(TAGS.length - 1);
    await expect.poll(() => patches.length).toBe(1);
    expect(patches[0].tags).toEqual(["alpha", "bravo", "charlie"]);
    await page.locator('#genres-chips .genre-rm[data-genre="Drama"]').click();
    await expect.poll(() => patches.length).toBe(2);
    expect(patches[1].genres).toEqual(["Comedy", "Thriller"]);
    await ctx.close();
  });

  test("phone: every control inside a .chip, on every page this suite opens, is what a tap at its centre lands on", async ({ browser }) => {
    const ctx = await phone(browser);
    const page = await ctx.newPage();
    await standIn(page, filmId!, "MOVIE");
    const routes = ["/", "/library", "/metadata", "/jellyfin-collections", "/subtitles", "/settings", `/media/${filmId}`];
    if (seriesId) routes.push(`/media/${seriesId}`);

    let seen = 0;
    const missed: string[] = [];
    for (const route of routes) {
      await page.goto(`/#${route}`);
      await page.reload();
      await page.locator("main, .app-main, #app").first().waitFor({ timeout: 15_000 });
      if (route === `/media/${filmId}`) await expect(page.locator("#tags-chips .tag-rm")).toHaveCount(TAGS.length, { timeout: 15_000 });
      else await page.waitForTimeout(1_500);
      const out = await page.evaluate(() => {
        const found: { n: number; missed: string[] } = { n: 0, missed: [] };
        // a ✕ (`.rm`, `*-rm`, `.x`) or a link / button drawn inside a chip: the chip's own `.chip::after` must not be above it
        for (const chip of Array.from(document.querySelectorAll(".chip"))) {
          for (const el of Array.from(chip.querySelectorAll('.rm, [class*="-rm"], .x, button, a'))) {
            const cs = getComputedStyle(el);
            if (cs.display === "none" || cs.visibility === "hidden" || cs.pointerEvents === "none") continue;
            (el as HTMLElement).scrollIntoView({ block: "center" });
            const r = el.getBoundingClientRect();
            if (r.width === 0 || r.height === 0) continue;
            found.n++;
            const hit = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2);
            if (hit !== el && !el.contains(hit)) {
              found.missed.push(`${el.tagName.toLowerCase()}.${(el as HTMLElement).className} in ${chip.className} → hit ${hit?.tagName.toLowerCase()}.${(hit as HTMLElement | null)?.className}`);
            }
          }
        }
        return found;
      });
      seen += out.n;
      missed.push(...out.missed.map((m) => `${route}: ${m}`));
    }
    // the film page alone holds four tag ✕ and three genre ✕, so a walk that finds none is not looking
    expect(seen).toBeGreaterThanOrEqual(TAGS.length + GENRES.length);
    expect(missed).toEqual([]);
    await ctx.close();
  });
});
