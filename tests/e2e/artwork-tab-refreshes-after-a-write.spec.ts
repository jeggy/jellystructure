import { test, expect, Page } from "@playwright/test";

/**
 * DEB-11151 (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-14.2, FR-14.3) — after a write the Artwork tab shows the new picture without a
 * reload. `/api/tv/image/{id}/poster` is cached for a day, so the tab's own thumbnail changes its `b=` after every write, and *Edit* and *Previous (n)*
 * are asked of the server again after a tab Upload (an upload has no recipe).
 *
 * Real server and admin page; the home video is a stand-in served by `page.route`, and so are the artwork routes. Nothing is written. The studio's own
 * Save runs the same `onSaved` as the tab's redraw; drawing in the studio and the picture itself are on the QA task.
 */
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const ID = "11151f00000000000000000000000001";
const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAHnOcQAAAAABJRU5ErkJggg==", "base64");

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

test("the Artwork tab shows the new picture, Edit and Previous after an upload and a restore, with no reload", async ({ page }) => {
  let recipes = ["poster"];
  let history = [{ id: "h1", at: 1_700_000_000_000, ext: "jpg", size: 10, manual: false, hasRecipe: true }];
  const media = JSON.stringify({
    id: ID, title: "A Home Video", year: 2020, kind: "HOME_VIDEO", path: "/fixture/video", jellyfinId: ID, tmdbId: null, originalLanguage: null, posterPath: null, overview: null,
    tracks: [], episodes: [], issueCount: 0, scannedAt: 0,
  });
  const json = (body: unknown) => (r: any) => r.fulfill({ contentType: "application/json", body: typeof body === "function" ? JSON.stringify(body()) : JSON.stringify(body) });
  await login(page);
  await page.route(`**/api/media/${ID}`, (r) => r.fulfill({ contentType: "application/json", body: media }));
  await page.route(`**/api/media/${ID}/drift`, json({ state: "converged", fields: [] }));
  await page.route(`**/api/media/${ID}/nfo/writable`, json({ writable: true }));
  await page.route(`**/api/media/${ID}/artwork`, json({ posterExists: true, fanartExists: false, logoExists: false }));
  await page.route(`**/api/media/${ID}/artwork/candidates*`, json({ candidates: [] }));
  await page.route(`**/api/media/${ID}/artwork/recipes`, json(() => recipes));
  await page.route(`**/api/media/${ID}/artwork/history`, json(() => ({ poster: history })));
  await page.route(`**/api/media/${ID}/artwork/history/poster/*`, (r) => r.fulfill({ contentType: "image/png", body: PNG }));
  await page.route(`**/api/media/${ID}/artwork/history/poster/h1/restore`, (r) => {
    history = [{ id: "h2", at: 1_700_000_100_000, ext: "jpg", size: 10, manual: false, hasRecipe: false }];
    return r.fulfill({ status: 200, contentType: "application/json", body: "{}" });
  });
  let uploads = 0;
  await page.route(`**/api/media/${ID}/artwork/upload`, (r) => {
    uploads++;
    recipes = [];
    history = [...history, { id: "h3", at: 1_700_000_200_000, ext: "jpg", size: 10, manual: false, hasRecipe: false }];
    return r.fulfill({ status: 200, contentType: "application/json", body: "{}" });
  });
  await page.route(`**/api/tv/image/${ID}/poster*`, (r) => r.fulfill({ contentType: "image/png", headers: { "cache-control": "max-age=86400, public" }, body: PNG }));

  await page.goto(`/#/media/${ID}`);
  await page.reload();
  await page.locator('#detail-tabs span[data-tab="artwork"]').click();
  const thumb = page.locator('#art-gallery img[alt="current poster"]');
  await expect(thumb).toHaveAttribute("src", /[?&]b=0$/, { timeout: 15_000 });
  await expect(page.locator("#art-edit-btn")).toBeVisible();
  await expect(page.locator(".art-prev-h")).toHaveText("Previous (1)");

  // The tab's own Upload: a new picture, so the stored recipe is gone and the Previous list has grown.
  await page.locator("#art-upload-file").setInputFiles({ name: "p.png", mimeType: "image/png", buffer: PNG });
  await expect(thumb).toHaveAttribute("src", /[?&]b=1$/, { timeout: 15_000 });
  await expect(page.locator("#art-edit-btn")).toHaveCount(0);
  await expect(page.locator(".art-prev-h")).toHaveText("Previous (2)");

  // Restore: the restored file is the current picture, and it is asked for again.
  await page.locator('#art-gallery [data-restore="h1"]').click();
  await expect(thumb).toHaveAttribute("src", /[?&]b=2$/, { timeout: 15_000 });
  await expect(page.locator(".art-prev-h")).toHaveText("Previous (1)");

  // DEB-11389 (FR-14.3): the tab has been redrawn twice now, and one pick is still one send. The file input survives a redraw, so a listener added per redraw
  // sent the file once for each.
  uploads = 0;
  await page.locator("#art-upload-file").setInputFiles({ name: "p.png", mimeType: "image/png", buffer: PNG });
  await expect(thumb).toHaveAttribute("src", /[?&]b=3$/, { timeout: 15_000 });
  expect(uploads).toBe(1);
});
