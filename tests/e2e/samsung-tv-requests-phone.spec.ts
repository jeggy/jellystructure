import { test, expect, Browser, BrowserContext, Page } from "@playwright/test";

/**
 * DEB-8275 (specs/ravilo/requirements/samsung-tv-install-requests.md, DEB-8243, FR-13..FR-15) — a viewer's block is headed by a
 * name a person can read, a removed viewer by *Removed viewer* over the id, and the page fits a phone.
 *
 * The e2e stack has no Samsung requests, so `/api/samsung-tv/requests` is stubbed with `page.route`: the page renders server-pushed
 * state only, so the stub is the whole server. Stand-in data only: a viewer with a paired device, a viewer named only by Jellyfin
 * and a removed viewer whose id is a long unbroken fallback, plus a viewer whose read failed (id fallback, not removed).
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const NOW = Math.floor(Date.now() / 1000);

const ANNA = "aaaa1111aaaa1111aaaa1111aaaa1111";
const BO = "bbbb2222bbbb2222bbbb2222bbbb2222";
const REMOVED = "cccc3333cccc3333cccc3333cccc3333";
const UNREAD = "dddd4444dddd4444dddd4444dddd4444";

function row(id: number, account: string, name: string, removed: boolean, state = "REQUESTED") {
  return {
    id, duid: `DUID${String(id).padStart(2, "0")}ABCDEFGHIJKLMNOPQRSTUVWXYZ0`.slice(0, 32), model: "UE55AB1234", tizen_version: "6.0", name: "Living room",
    state, created_at: NOW - id * 60, requester_name: name, account_id: account, requester_removed: removed,
  };
}
const LIST = {
  requests: [
    row(1, ANNA, "Anna Device", false),
    row(2, BO, "Bo Jellyfin", false, "APPROVED"),
    row(3, REMOVED, REMOVED, true),
    row(4, UNREAD, UNREAD, false),
  ],
  release: { tag: "v1.70", checked_at: NOW },
  certificates: { author_expires_on: "2027-09-18", author_days_left: 300, distributor_expires_on: "2027-11-29", distributor_days_left: 300 },
  requested: 3,
};

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('[id="username"], input[name="username"], input[type="text"]', JF_USER);
  await page.fill('[id="password"], input[name="password"], input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

const VIEWPORTS = [
  { name: "phone 375px", viewport: { width: 375, height: 667 }, mobile: true },
  { name: "phone 412px", viewport: { width: 412, height: 915 }, mobile: true },
  { name: "desktop 1280px", viewport: { width: 1280, height: 900 }, mobile: false },
];

test.describe.serial("Samsung TV requests — names and a phone (DEB-8275)", () => {
  let storage: Awaited<ReturnType<BrowserContext["storageState"]>>;
  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    const ctx = await browser.newContext();
    await login(await ctx.newPage());
    storage = await ctx.storageState();
    await ctx.close();
  });

  for (const vp of VIEWPORTS) {
    test(`${vp.name} — headings, the removed viewer and the page width (FR-13, FR-14, FR-15)`, async ({ browser }) => {
      const ctx = await browser.newContext({ storageState: storage, viewport: vp.viewport, hasTouch: vp.mobile, isMobile: vp.mobile });
      const page = await ctx.newPage();
      await page.route(/\/api\/samsung-tv\/requests$/, (r) => r.fulfill({ json: LIST }));
      await page.goto("/#/samsung-tv-requests");
      const blocks = page.locator("section.samsung-viewer");
      await expect(blocks).toHaveCount(4);

      const heading = (account: string) => page.locator(`section[data-samsung-viewer="${account}"] h2`);
      await expect(heading(ANNA)).toHaveText("Anna Device");
      await expect(heading(BO)).toHaveText("Bo Jellyfin");
      // A removed viewer is headed by words, the id sits under it, and its card says so too.
      const removed = page.locator(`section[data-samsung-viewer="${REMOVED}"]`);
      await expect(removed.locator("h2")).toHaveText("Removed viewer");
      await expect(removed.locator(".mono.tiny.muted")).toHaveText(REMOVED);
      await expect(removed.locator("[data-samsung-row]")).toContainText("Requester: Removed viewer");
      // A failed read leaves the id as the heading, wrapping, and is not a removed viewer.
      await expect(heading(UNREAD)).toHaveText(UNREAD);
      await expect(page.locator(`section[data-samsung-viewer="${UNREAD}"] .mono`)).toHaveCount(0);
      await expect(page.locator("section.samsung-viewer h2.wrap-any")).toHaveCount(4);
      await expect(page.locator("[data-samsung-row] code.wrap-any")).toHaveCount(4);

      const widths = await page.evaluate(() => ({ scroll: document.documentElement.scrollWidth, viewport: window.innerWidth }));
      expect(widths.scroll).toBe(widths.viewport);
      await ctx.close();
    });
  }
});
