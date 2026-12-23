import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-10360 (DEB-9684, FR-13) — the hero carousel's *Rotating picks* box shows what will be saved: typing 6 leaves 5
 * in the box (0–5), so the box, the unsaved layout and the stored `hero_daily` agree.
 *
 * Real server and admin page; the global layout is put back afterwards.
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

test.describe.serial("The Rotating picks box stops at 5 (FR-13)", () => {
  let page: Page;
  let saved: any;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
    saved = (await (await page.request.get("/api/tv/admin/config?scope=global")).json()).config;
    // The Ravilo editor refuses to open without a Jellyfin user list, and the Jellyfin mock has no /Users.
    await page.route("**/api/jellyfin/users", (route) =>
      route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
  });

  test.afterAll(async () => {
    await page.request.put("/api/tv/admin/config?scope=global", { data: saved });
    await page.close();
  });

  test("typing 6 reads 5 in the box and saves 5", async () => {
    await page.goto("/#/ravilo?tab=layout");
    await page.click("#rav-scope-global");
    const box = page.locator("#hero-daily");
    await expect(box).toBeVisible({ timeout: 15_000 });
    await box.fill("6");
    await expect(box).toHaveValue("5");
    await page.click("#rav-save");
    await expect.poll(async () =>
      (await (await page.request.get("/api/tv/admin/config?scope=global")).json()).config.hero_daily).toBe(5);
    await expect(box).toHaveValue("5");
  });
});
