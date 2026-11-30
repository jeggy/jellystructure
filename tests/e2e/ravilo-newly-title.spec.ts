import { test, expect, Page, Browser, BrowserContext } from "@playwright/test";
import { scannedItemId } from "./helpers/screen-cast";

/**
 * DEB-6513 (FR-1..FR-6) — a Custom collection's Newly Added system row can carry its own name. In the collection editor's
 * Rows list the row's name is an inline input (placeholder "Newly Added"); typing one and saving the collection makes
 * `/api/tv/channel/{id}` send the Newly Added row under that name, and clearing it brings the default back.
 *
 * Real server, real admin page; the collection is put in the global layout through the admin config route, and the feed is
 * read as a phone device signed in with the suite's Jellyfin user. The stand-in name is `Nýtt`. The collection is removed
 * afterwards. Serial + one shared login: the login rate limiter is shared across the whole Playwright run.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const R252 = { "x-ravilo-platform": "phone", "x-ravilo-version": "9.99" };
const CH = "ch-newly-title-fixture";
const NAME = "Nýtt";

async function login(page: Page) {
  await page.goto("/login");
  await page.fill('input[type="text"]', JF_USER);
  await page.fill('input[type="password"]', JF_PASS);
  await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  await expect(page.locator('.statgrid, h1:has-text("Dashboard")').first()).toBeVisible({ timeout: 15_000 });
}

async function stubUsers(page: Page) {
  await page.route("**/api/jellyfin/users", (route) =>
    route.fulfill({ contentType: "application/json", body: JSON.stringify([{ id: "u-fixture", display_name: "Fixture User" }]) }));
}

// Save leaves the collection editor, so a test that edits again opens it afresh (as ravilo-newly-hide-tags.spec.ts does).
async function openEditor(p: Page) {
  await p.goto("/#/ravilo?tab=layout");
  await p.click("#rav-scope-global");
  await p.locator("[data-ch-edit]").last().click();
  await expect(p.locator("#ch-ed-save")).toBeVisible({ timeout: 15_000 });
}

const globalConfig = async (page: Page) => (await (await page.request.get("/api/tv/admin/config?scope=global")).json()).config as { channels?: any[] };
const putGlobal = async (page: Page, cfg: unknown) =>
  expect((await page.request.put("/api/tv/admin/config?scope=global", { data: cfg })).ok()).toBeTruthy();

test.describe.serial("A Custom collection's Newly Added row — its own name", () => {
  let ctx: BrowserContext;
  let page: Page;
  let phoneToken: string;
  const input = () => page.locator("#ch-rows-list [data-sysnewly-title]");
  const storedTitle = async () => ((await globalConfig(page)).channels ?? []).find((c) => c.id === CH)?.rows?.system?.newly?.title ?? null;
  const feedTitles = async () => {
    const res = await page.request.get(`/api/tv/channel/${CH}`, { headers: { authorization: `Bearer ${phoneToken}`, ...R252 } });
    expect(res.status(), await res.text()).toBe(200);
    return ((await res.json()).rows as Array<{ id: string; kind: string; title: string }>).filter((r) => r.kind === "NEWLY_ADDED");
  };

  test.beforeAll(async ({ browser }: { browser: Browser }) => {
    test.setTimeout(180_000);
    // An explicit context: a page from browser.newPage() owns an implicit one, and page.context().newPage() on it throws.
    ctx = await browser.newContext();
    page = await ctx.newPage();
    await login(page);
    const loginRes = await page.request.post("/api/tv/login", {
      data: { username: JF_USER, password: JF_PASS, device_id: "e2e-newly-title-phone", device_name: "E2E Newly Title Phone" }, headers: R252,
    });
    expect(loginRes.status(), await loginRes.text()).toBe(200);
    phoneToken = (await loginRes.json()).device_token as string;
    await scannedItemId(page.request, phoneToken, "Sintel", { username: JF_USER, password: JF_PASS });
    const cfg = await globalConfig(page);
    const channels = [
      ...(cfg.channels ?? []).filter((c) => c.id !== CH),
      { id: CH, name: "Newly Title Fixture", enabled: true, media_kind: "MOVIE", rows: { mode: "custom", items: [], system: { continue: { show: false }, newly: { show: true, merge: true } } } },
    ];
    await putGlobal(page, { ...cfg, channels });
    await stubUsers(page);
    await page.goto("/#/ravilo?tab=layout");
    await page.click("#rav-scope-global");
    await page.locator("[data-ch-edit]").last().click();
    await expect(page.locator("#ch-ed-save")).toBeVisible({ timeout: 15_000 });
  });

  test.afterAll(async () => {
    const cfg = await globalConfig(page);
    await putGlobal(page, { ...cfg, channels: (cfg.channels ?? []).filter((c) => c.id !== CH) });
    await ctx.close();
  });

  // FR-6 — an empty input with the default as its placeholder, and today's title in the feed.
  test("with no name the input is empty and the row keeps its default title", async () => {
    await expect(input()).toHaveValue("");
    await expect(input()).toHaveAttribute("placeholder", "Newly Added");
    await expect(input()).toHaveAttribute("maxlength", "60");
    expect((await feedTitles()).map((r) => r.title)).toEqual(["Newly Added"]);
  });

  // FR-3, FR-4, FR-6 — type, save, reload: the input reads it back and the feed row is titled by it, same id.
  test("a typed name is saved, read back after a reload and sent as the row title", async () => {
    await input().fill(NAME);
    await input().blur();
    await page.click("#ch-ed-save");
    await expect.poll(storedTitle, { timeout: 15_000 }).toBe(NAME);
    expect(await feedTitles()).toEqual([expect.objectContaining({ id: "newly-added", title: NAME })]);
    // A fresh page in the same login is the reload: its editor draws from what the server stored.
    const fresh = await ctx.newPage();
    try {
      await stubUsers(fresh);
      await fresh.goto("/#/ravilo?tab=layout");
      await fresh.click("#rav-scope-global");
      await fresh.locator("[data-ch-edit]").last().click();
      await expect(fresh.locator("#ch-rows-list [data-sysnewly-title]")).toHaveValue(NAME, { timeout: 15_000 });
    } finally {
      await fresh.close();
    }
  });

  // FR-6 — clearing writes null and today's title returns.
  test("clearing the name brings Newly Added back", async () => {
    await openEditor(page);
    await expect(input()).toHaveValue(NAME);
    await input().fill("");
    await input().blur();
    await page.click("#ch-ed-save");
    await expect.poll(storedTitle, { timeout: 15_000 }).toBeNull();
    expect((await feedTitles()).map((r) => r.title)).toEqual(["Newly Added"]);
  });
});
