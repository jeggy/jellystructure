import { test, expect, Page } from "@playwright/test";

/**
 * DEB-8601 (restores processing-runs-as-nine-features FR-11, "never live but useless") — a disabled `.btn` no longer paints as live.
 * A title with no TMDB match renders Save & sync to Jellyfin disabled; it used to keep its full gradient and purple glow. In both themes
 * its computed opacity is below 1, the cursor says not-allowed, and hovering it adds no glow, lift or brightness.
 *
 * Real server and admin page; the title is a stand-in served by `page.route`. Nothing is written.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const ID = "8601f000000000000000000000000001";
const NOW = Math.floor(Date.now() / 1000);

async function login(page: Page) {
  await page.goto("/");
  const pw = page.locator('input[type="password"]');
  if (await pw.waitFor({ state: "visible", timeout: 5_000 }).then(() => true).catch(() => false)) {
    await page.fill('input[type="text"]', JF_USER);
    await pw.fill(JF_PASS);
    await page.click('button[type="submit"], button:has-text("Sign in"), button:has-text("Login")');
  }
  await expect(page.locator("#page-content, .statgrid").first()).toBeVisible({ timeout: 15_000 });
}

const BODY = JSON.stringify({
  id: ID, title: "An Example Film", year: 2001, kind: "MOVIE", path: "/fixture/film", jellyfinId: ID,
  tmdbId: null, imdbId: null, originalLanguage: "en", posterPath: null, backdropPath: null, overview: "An example overview.",
  tracks: [], episodes: [], issueCount: 0, scannedAt: NOW - 3 * 86400,
});

const setTheme = (page: Page, t: "light" | "dark") => page.evaluate((v) => document.documentElement.setAttribute("data-theme", v), t);

test("a disabled primary .btn is dimmed and inert-looking in both themes", async ({ page }: { page: Page }) => {
  await login(page);
  await page.route(`**/api/media/${ID}`, (r) => r.fulfill({ contentType: "application/json", body: BODY }));
  await page.route(`**/api/media/${ID}/drift`, (r) => r.fulfill({ contentType: "application/json", body: JSON.stringify({ state: "in_sync", fields: [] }) }));
  await page.route("**/image.tmdb.org/**", (r) => r.abort());
  await page.goto("/#/media/" + ID);
  await page.reload();

  const save = page.locator("#write-nfo-refresh-btn");
  await expect(save).toBeVisible({ timeout: 20_000 });
  await expect(save).toBeDisabled();
  await expect(save).toHaveClass(/\bprimary\b/);

  for (const theme of ["dark", "light"] as const) {
    await setTheme(page, theme);
    const look = () => save.evaluate((e) => { const s = getComputedStyle(e); return { opacity: parseFloat(s.opacity), cursor: s.cursor, shadow: s.boxShadow, filter: s.filter }; });
    const rest = await look();
    expect(rest.opacity, `${theme}: opacity`).toBeLessThan(1);
    expect(rest.cursor, `${theme}: cursor`).toBe("not-allowed");
    expect(rest.shadow, `${theme}: no glow at rest`).toBe("none");
    // Hovering a disabled button adds nothing: no brightness filter, no glow.
    await save.hover({ force: true });
    const hovered = await look();
    expect(hovered.shadow, `${theme}: no glow on hover`).toBe("none");
    expect(hovered.filter, `${theme}: no brightness on hover`).toBe("none");
  }
});

test("an enabled .btn.primary keeps its look", async ({ page }: { page: Page }) => {
  await login(page);
  await page.goto("/#/settings");
  const probe = await page.evaluate(() => {
    const b = document.createElement("button"); b.className = "btn primary"; document.body.appendChild(b);
    const s = getComputedStyle(b); const r = { opacity: s.opacity, cursor: s.cursor, shadow: s.boxShadow }; b.remove(); return r;
  });
  expect(probe.opacity).toBe("1");
  expect(probe.cursor).toBe("pointer");
  expect(probe.shadow).not.toBe("none");
});
