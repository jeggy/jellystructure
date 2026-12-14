import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-2198 (DEB-1664, FR-10) — a title's Refresh ▾ and its Checks card, against the real server.
 *
 * What is proved here: the menu the server answers (the features that apply, in order, every sentence the server's, and a feature that cannot run for the title
 * a 409 with its reason); that the page's Refresh ▾ lists them and a disabled item says why; that the Checks card is one row per feature with File health's three
 * parts as sub-rows; that a ↻ runs its feature through the route and the card is asked for again; and that 412 px holds — the menu inside the viewport, no
 * horizontal overflow. What the step functions write (`item_step_run`, no Jellyfin refresh from Save → disk) is proved by `AdminSaveRefreshTest` (linuxX64Test);
 * the likeness to `title-film`, `title-series-menu` and `title-phone` in both themes, and a run on a real film and series, are on the QA task.
 *
 * Runs after scan-fixture.spec.ts (workers: 1, filename order), whose scan puts the fixture titles in the library; it takes the first film the server lists
 * and skips when there is none. Nothing here presses a ↻ whose work would leave the server busy for the specs after it: Find new & changed on one title only.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

const FEATURES = ["find", "metadata", "segments", "health", "subtitles", "direct_play"];

test.describe.serial("a title's Refresh and Checks (DEB-1664, FR-10)", () => {
  let page: Page;
  let browserRef: Browser;
  let id: string | null = null;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    browserRef = browser;
    page = await browser.newPage();
    await login(page);
    const list = await (await page.request.get("/api/media?kind=MOVIE&pageSize=5")).json();
    id = list.items?.[0]?.id ?? null;
  });

  test.afterAll(async () => {
    await page.close();
  });

  test("the server answers the menu, and a feature that cannot run for the title is a 409 with its reason", async () => {
    test.skip(!id, "no film in the library yet");
    const res = await page.request.get(`/api/media/${id}/refresh`);
    expect(res.status()).toBe(200);
    const menu = await res.json();
    // A film is offered these, in this order; Recommendations, Music and Audiobooks are not here at all.
    expect(menu.items.map((i: any) => i.feature)).toEqual(FEATURES);
    expect(menu.items.find((i: any) => i.feature === "find").live).toBe(true);
    expect(menu.note).toContain("Recommendations are built for the whole library");
    expect(menu.seasons ?? []).toEqual([]);   // the server leaves out a field that holds its default
    // A disabled item carries the server's sentence; a live one carries none.
    for (const item of menu.items) expect(item.live ? item.reason ?? null : typeof item.reason).toBe(item.live ? null : "string");
    const music = await page.request.post(`/api/media/${id}/refresh/music`);
    expect(music.status()).toBe(409);
    expect((await music.json()).error).toBeTruthy();
    expect((await page.request.post(`/api/media/no-such-title/refresh/find`)).status()).toBe(404);
  });

  test("the Checks card is one row per feature, with File health's three parts under it", async () => {
    test.skip(!id, "no film in the library yet");
    const checks = await (await page.request.get(`/api/media/${id}/checks`)).json();
    const features = checks.steps.filter((s: any) => !s.parent).map((s: any) => s.feature);
    expect(features.slice(0, 4)).toEqual(["find", "metadata", "segments", "health"]);
    expect(checks.steps.filter((s: any) => s.parent === "health").map((s: any) => s.step)).toEqual(["verify_files", "check_track_lengths", "check_av_sync"]);
    await page.goto(`/#/media/${id}`);
    await page.reload();
    const card = page.locator("#checks-card.pfx");
    await expect(card.locator(".chk-row").first()).toBeVisible({ timeout: 20_000 });
    await expect(card.locator(".chk > .chk-row .n").first()).toContainText("Find new & changed");
    await expect(card.locator(".chk-sub .chk-row")).toHaveCount(3);
  });

  test("a row says next due once: the server's value is the date alone, under the page's own label (DEB-6347, FR-10.4)", async () => {
    test.skip(!id, "no film in the library yet");
    const checks = await (await page.request.get(`/api/media/${id}/checks`)).json();
    for (const s of checks.steps) {
      expect(typeof s.next_due_value).toBe("string");
      expect(s.next_due_value).not.toContain("next due");
      expect(s.next_due_value).not.toMatch(/^next /);   // the phone line is *next <value>*
      if (s.next_due.startsWith("next due ")) expect(s.next_due).toBe(`next due ${s.next_due_value}`);   // the phrase stays for a page that still reads it
    }
    await page.goto(`/#/media/${id}`);
    await page.reload();
    const card = page.locator("#checks-card.pfx");
    await expect(card.locator(".chk-row").first()).toBeVisible({ timeout: 20_000 });
    // The phone line reads *next <date>*, the desktop cell holds the date alone: neither repeats the label.
    for (const t of await card.locator(".when-ph").allTextContents()) expect(t).not.toMatch(/next next|next due/i);
    for (const t of await card.locator(".when", { has: page.locator("b", { hasText: "Next due" }) }).allTextContents()) expect(t.replace(/^Next due/i, "")).not.toMatch(/next due/i);
  });

  test("Refresh lists the features, a disabled one says why, and a ↻ runs its feature and asks the card again", async () => {
    test.skip(!id, "no film in the library yet");
    await page.goto(`/#/media/${id}`);
    await page.reload();
    // DEB-8583 (FR-4) — Refresh is a section of the ⋯ menu at every width; the header has no Refresh ▾ of its own.
    await expect(page.locator("#refresh-menu-btn")).toHaveCount(0);
    await page.locator(".pb-acts > .pb-more .menu-btn").click();
    const menu = page.locator("#refresh-menu-body");
    await expect(menu.locator(".menu-item[data-feature]")).toHaveCount(FEATURES.length, { timeout: 15_000 });
    await expect(menu.locator(".menu-item[data-feature='find']")).toContainText("Find new & changed");
    await expect(menu.locator(".mfoot")).toContainText("Recommendations are built for the whole library");
    const off = menu.locator(".menu-item.dis").first();
    if (await off.count()) await expect(off.locator(".mi-sub")).not.toBeEmpty();
    await page.keyboard.press("Escape");

    // Find new & changed ↻ on the card: the route runs it and the card is read again.
    const requests: string[] = [];
    page.on("request", (r) => requests.push(`${r.method()} ${new URL(r.url()).pathname}`));
    await page.locator("#checks-card .chk-act[data-action='find']").click();
    await expect.poll(() => requests.some((r) => r === `POST /api/media/${id}/refresh/find`), { timeout: 30_000 }).toBeTruthy();
    await expect.poll(() => requests.filter((r) => r === `GET /api/media/${id}/checks`).length, { timeout: 30_000 }).toBeGreaterThan(0);
  });

  test("at 412 px the menu stays inside the screen and the page does not scroll sideways", async () => {
    test.skip(!id, "no film in the library yet");
    const phone = await browserRef.newPage({ viewport: { width: 412, height: 900 } });
    try {
      await login(phone);
      await phone.goto(`/#/media/${id}`);
      await phone.reload();
      // DEB-8242 (FR-5), DEB-8583 (FR-4) — Refresh is one section of the ⋯ menu, which at ≤ 640 px is pinned to the viewport.
      await expect(phone.locator("#refresh-menu-btn")).toHaveCount(0);
      await phone.locator(".pb-acts > .pb-more .menu-btn").click();
      const menu = phone.locator(".pb-acts > .pb-more .menu");
      await expect(menu.locator(".refresh-body .menu-item[data-feature]").first()).toBeVisible({ timeout: 15_000 });
      const box = await menu.boundingBox();
      expect(box!.x).toBeGreaterThanOrEqual(0);
      expect(box!.x + box!.width).toBeLessThanOrEqual(412);
      const overflow = await phone.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
      expect(overflow).toBeLessThanOrEqual(1);
    } finally {
      await phone.close();
    }
  });
});
