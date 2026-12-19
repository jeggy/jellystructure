import { test, expect, Page } from "@playwright/test";

/**
 * DEB-9458 (DEB-9433, FR-5) — the library card's "n series here are not indexed" line is on the card of a normal visit to Settings ▸ Libraries,
 * not only after *Fetch libraries*. The saved config is real; the library is made kept-out and the count is a stub over
 * `GET /api/jellyfin/libraries/no-match-series` (the scan that counts is proved by `NoMatchLibraryScanTest`, linuxX64Test).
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

test("the not-indexed series line is on a kept-out library's card without pressing Fetch libraries", async ({ page }: { page: Page }) => {
  await page.route("**/api/config", async (route) => {
    if (route.request().method() !== "GET") return route.continue();
    const real = await route.fetch();
    const body = await real.json();
    body.config.libraries = [
      { jellyfin_id: "lib-kept-out", name: "Home", collection_type: "movies", jellyfin_path: "/data/home", local_path: "/mnt/home", no_match: true, skip: false },
    ];
    await route.fulfill({ response: real, json: body });
  });
  await page.route("**/api/jellyfin/libraries/no-match-series", (route) => route.fulfill({ json: { "lib-kept-out": 1 } }));
  const fetches: string[] = [];
  page.on("request", (r) => { if (r.url().includes("/libraries/reconcile")) fetches.push(r.url()); });

  await login(page);
  await page.goto("/#/settings?tab=libraries");
  await page.reload();

  await expect(page.locator("#lib-nomatch-0")).toBeChecked({ timeout: 15_000 });
  await expect(page.locator("#lib-nomatch-help-0")).toContainText("1 series here are not indexed: a library kept out of matching indexes single videos only.");
  expect(fetches).toEqual([]);
});
