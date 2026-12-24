import { test, expect, Browser, Page } from "@playwright/test";

/**
 * DEB-10483 (specs/requirements/the-admin-is-sized-for-a-thumb-on-a-touch-screen.md, DEB-8244, FR-2) — under a coarse pointer every
 * admin checkbox is 22 x 22 (a long label cannot squeeze it: flex: none) and the file-fix rename tick's wrapper is a 44 x 44
 * target; with a mouse nothing changes (FR-9).
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const PAGES = ["/#/ravilo?tab=layout", "/#/settings?tab=connections", "/#/settings?tab=processing"];

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('[id="username"], input[name="username"], input[type="text"]', JF_USER);
  await page.fill('[id="password"], input[name="password"], input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function boxes(page: Page, url: string) {
  await page.goto(url);
  await page.reload();
  await page.waitForTimeout(1500);
  return page.evaluate(() =>
    Array.from(document.querySelectorAll<HTMLInputElement>('input[type="checkbox"]'))
      .map((e) => ({ r: e.getBoundingClientRect(), tick: e.classList.contains("ff-tick"), hit: e.closest(".tick-hit")?.getBoundingClientRect() ?? null }))
      .filter((b) => b.r.width > 0)
      .map((b) => ({ w: b.r.width, h: b.r.height, tick: b.tick, hitW: b.hit?.width ?? 0, hitH: b.hit?.height ?? 0 })));
}

async function open(browser: Browser, touch: boolean) {
  const ctx = await browser.newContext(touch
    ? { viewport: { width: 412, height: 915 }, hasTouch: true, isMobile: true }
    : { viewport: { width: 1280, height: 800 } });
  const page = await ctx.newPage();
  await login(page);
  return { ctx, page };
}

test("412 px touch — every checkbox is 22 x 22 and a file-fix tick sits in a 44 x 44 label (FR-2)", async ({ browser }) => {
  const { ctx, page } = await open(browser, true);
  for (const url of PAGES) {
    for (const b of await boxes(page, url)) {
      expect(b.w, `${url} checkbox width`).toBeCloseTo(22, 0);
      expect(b.h, `${url} checkbox height`).toBeCloseTo(22, 0);
      if (b.tick) { expect(b.hitW).toBeGreaterThanOrEqual(44); expect(b.hitH).toBeGreaterThanOrEqual(44); }
    }
  }
  await ctx.close();
});

test("1280 px mouse — no checkbox is the touch size and no tick wrapper is 44 px (FR-9)", async ({ browser }) => {
  const { ctx, page } = await open(browser, false);
  for (const url of PAGES) {
    for (const b of await boxes(page, url)) {
      expect(b.w, `${url} checkbox width`).toBeLessThan(20);
      if (b.tick) expect(b.hitH).toBeLessThan(30);
    }
  }
  await ctx.close();
});
