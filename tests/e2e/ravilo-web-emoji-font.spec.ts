import { test, expect } from "@playwright/test";
import { getIdempotent } from "./helpers/idempotent-request";

// DEB-6527 (R315, FR-R315-6/7/8) — Ravilo web draws emoji from a bundled Noto Color Emoji (COLRv1, 5 MB), registered
// as a second fallback font after the first frame. Two things are asserted here, neither of which looks at a pixel
// (ravilo-web.spec.ts's header explains why a canvas assertion is not safe on a CI runner):
//   - both bundled fallback fonts leave the server compressed, and revalidate to a 304 (FR-R315-8) — on both serving
//     paths, the standalone web-static-server and the backend's /tv/**;
//   - the emoji font is requested only after the app's own fonts have been fetched, i.e. after the first screen's
//     text could lay out, and a request that fails changes nothing (FR-R315-7).
// What the font draws is :ravilo-ui's own job and a QA leg (a season named with a flag on the season picker); the
// glyph coverage guard is scripts/check-web-glyphs.sh.

const WEB = process.env.RAVILO_WEB_URL ?? "http://localhost:8082";
const FONTS = "composeResources/jellystructure.ravilo_ui.generated.resources/font";

for (const target of [
  { name: "web-static-server", base: () => WEB },
  { name: "backend /tv/**", base: () => "/tv" },
]) {
  test.describe(`Ravilo web fallback fonts — ${target.name}`, () => {
    for (const font of ["web_fallback.ttf", "noto_color_emoji.ttf"]) {
      test(`${font}: compressed, then revalidated to a 304`, async ({ request }) => {
        const url = `${target.base()}/${FONTS}/${font}`;
        const res = await getIdempotent(request, url, { headers: { "Accept-Encoding": "br, gzip" } });
        expect(res.status()).toBe(200);
        const headers = res.headers();
        expect(["br", "gzip"]).toContain(headers["content-encoding"]);
        expect(headers["vary"]?.toLowerCase()).toContain("accept-encoding");
        // A stable name, so never immutable: a font that changes must reach a browser that already has the old one.
        expect(headers["cache-control"]).toBe("no-cache");
        const etag = headers["etag"];
        expect(etag).toBeTruthy();

        const again = await getIdempotent(request, url, { headers: { "Accept-Encoding": "br, gzip", "If-None-Match": etag } });
        expect(again.status()).toBe(304);
      });
    }

    test("the emoji font is the compressed one — well under its 5 MB", async ({ request }) => {
      const res = await getIdempotent(request, `${target.base()}/${FONTS}/noto_color_emoji.ttf`, {
        headers: { "Accept-Encoding": "br, gzip" },
      });
      // 2.9 MB gzipped, less under brotli. content-length, because the request client decompresses the body.
      expect(Number(res.headers()["content-length"])).toBeLessThan(3.5 * 1024 * 1024);
    });
  });
}

test("the emoji font is requested after the app's own fonts, and without a JS error", async ({ page }) => {
  test.setTimeout(40_000); // hard backstop — never able to hang the job

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));

  const finished: string[] = [];
  page.on("requestfinished", (req) => {
    const m = req.url().match(/\/([a-z_]+\.ttf)(?:\?|$)/);
    if (m) finished.push(m[1]);
  });
  const emojiRequested = page.waitForRequest(/noto_color_emoji\.ttf/, { timeout: 25_000 });

  await page.goto(WEB, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await emojiRequested;

  // FR-R315-7 — the first screen's own fonts are in before the emoji font is asked for. Sora and Space Grotesk are
  // fetched when the first text lays out; the service worker may have served them, which is not a network request
  // this page sees, so assert the order only over the ones that were.
  const emojiAt = finished.indexOf("noto_color_emoji.ttf");
  for (const own of ["web_fallback.ttf", "sora.ttf", "space_grotesk.ttf"]) {
    const at = finished.indexOf(own);
    if (at >= 0 && emojiAt >= 0) expect(at, `${own} finished before the emoji font`).toBeLessThan(emojiAt);
  }
  expect(finished).toContain("web_fallback.ttf");

  await page.waitForTimeout(3_000);
  expect(pageErrors).toEqual([]);
});

test("a failed emoji font changes nothing: the app boots and nothing throws (FR-R315-7)", async ({ page }) => {
  test.setTimeout(40_000);

  const pageErrors: string[] = [];
  page.on("pageerror", (err) => pageErrors.push(err.message));
  await page.route(/noto_color_emoji\.ttf/, (route) => route.abort());
  const emojiRequested = page.waitForRequest(/noto_color_emoji\.ttf/, { timeout: 25_000 });

  await page.goto(WEB, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await emojiRequested;
  await page.waitForTimeout(5_000);

  expect(pageErrors).toEqual([]);
  // Still alive: the page answers script, and the Compose host is still in the document.
  expect(await page.evaluate(() => document.getElementById("ComposeTarget") !== null)).toBe(true);
});
