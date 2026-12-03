import { test, expect, Page, Browser } from "@playwright/test";

/**
 * DEB-7215 (DEB-7144 FR-6, DEB-6223 FR-4) — a new row's default title is the filter value's display name, never its id.
 * Add row with «Jellyfin collection is any of A» pre-fills the Row title with A's name; Franchise and Cast or crew give the
 * name their checklists show; Studio, whose value is its own text,
 * keeps giving it.
 *
 * Real server and admin page; the Jellyfin collections and the meta-facets are stubbed (the Jellyfin mock holds neither),
 * and no row is saved — the title is read off the editor after the workbench's Add row.
 * Serial + one shared login: the login rate limiter (5 attempts/60s) is shared across the whole Playwright run.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const COLLECTION_ID = "c011ec710000000000000000000a0001";
const COLLECTION_NAME = "Fixture Collection A";
const FRANCHISE_ID = "fr-424242";
const FRANCHISE_NAME = "Fixture Franchise";
const PERSON_ID = "9900123";
const PERSON_NAME = "Fixture Person";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function stubs(page: Page) {
  // The Ravilo editor refuses to open without a Jellyfin user list, and the Jellyfin mock has no /Users.
  await page.route("**/api/jellyfin/users", (route) =>
    route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
  await page.route("**/api/jellyfin-collections", (route) =>
    route.fulfill({ json: { configured: true, collections: [{ id: COLLECTION_ID, name: COLLECTION_NAME, members: [], unmapped_count: 0 }] } }));
  await page.route("**/api/media/meta-facets", (route) => route.fulfill({
    json: {
      studios: [{ value: "Studio X", count: 3 }],
      castCrew: [{ value: PERSON_ID, count: 2, label: PERSON_NAME }],
      franchises: [{ value: FRANCHISE_ID, count: 2, label: FRANCHISE_NAME }],
      jellyfinCollections: [{ value: COLLECTION_ID, count: 4, label: COLLECTION_NAME }],
    },
  }));
}

/** Adds one global row filtered by [facet] with [chip] ticked, and answers the new row's title. */
async function addRowTitle(page: Page, facet: string, chip: string): Promise<string> {
  await page.goto("/#/ravilo?tab=layout");
  await page.click("#rav-scope-global");
  const before = await page.locator("input[data-row-title]").count();
  await page.click("#row-add");
  await page.click("#wb-blocks .wb-add-cond");
  await page.locator("#wb-blocks .wb-facet").first().selectOption(facet);
  await page.locator("#wb-blocks .wb-vchip", { hasText: chip }).first().click();
  await page.click("#wb-apply");
  await expect(page.locator("input[data-row-title]")).toHaveCount(before + 1, { timeout: 15_000 });
  return page.locator("input[data-row-title]").last().inputValue();
}

test.describe.serial("A new row's default title is a name, never an id", () => {
  let page: Page;

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    page = await browser.newPage();
    await login(page);
    await stubs(page);
  });

  test.afterAll(async () => { await page.close(); });

  test("Jellyfin collection gives the collection's name", async () => {
    expect(await addRowTitle(page, "jellyfin_collection", COLLECTION_NAME)).toBe(COLLECTION_NAME);
  });

  test("Franchise gives its display name", async () => {
    expect(await addRowTitle(page, "franchise", FRANCHISE_NAME)).toBe(FRANCHISE_NAME);
  });

  test("Cast or crew gives the person's name", async () => {
    expect(await addRowTitle(page, "cast_crew", PERSON_NAME)).toBe(PERSON_NAME);
  });

  test("Studio keeps its own text", async () => {
    expect(await addRowTitle(page, "studio", "Studio X")).toBe("Studio X");
  });
});
