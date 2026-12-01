import { test, expect } from "@playwright/test";

// DEB-6700 (DEB-5835 FR-1) — a Ravilo Web whose device token the server no longer knows must be TOLD so. AuthPlugin answers that
// 401 before routing, where the route-scoped CORS plugins never saw it, so the browser got a response with no
// Access-Control-Allow-Origin and failed the fetch as `net::ERR_FAILED`. Ravilo Web reads a failed fetch as UNREACHABLE: Home drew
// "Couldn't reach the server" and Retry, and Sign in again never appeared (only the live socket event could sign a viewer out).
//
// The Compose canvas has no DOM to read (see ravilo-web.spec.ts), so this is the browser-level half of the proof: a real Chromium
// page on Ravilo Web's own origin (see the probe page below), calling the backend's address from its runtime-config.js the way the app does. A 401 the page
// can READ is what the app's REAUTH branch is fed by; a TypeError is what UNREACHABLE is fed by.

const WEB = process.env.RAVILO_WEB_URL ?? "http://localhost:8082";

// Chromium (149) refuses a fetch from a page that is not a secure context to a private or loopback address before CORS is asked — and the
// test stack is plain http between two private container addresses (ravilo-web -> app), where production is https between two public
// names. That block ends in the same `Failed to fetch` a missing Access-Control-Allow-Origin does, so it is switched off for this spec only;
// CORS itself is left on. Measured locally with the flag off and on against a server that sends the header and one that does not: the
// first still reads the 401, the second still fails with "No 'Access-Control-Allow-Origin' header".
test.use({ launchOptions: { args: ["--disable-features=LocalNetworkAccessChecks"] } });

test("a revoked device token is a 401 the Ravilo Web page can read, not a failed fetch", async ({ page, request }) => {
  test.setTimeout(30_000);

  const js = await (await request.get(`${WEB}/runtime-config.js`)).text();
  const server = js.match(/window\.__RAVILO_DEFAULT_SERVER__\s*=\s*"([^"]+)"/)?.[1];
  expect(server, "ravilo-web's runtime-config.js served no default server").toBeTruthy();

  // A page on Ravilo Web's origin that carries none of its CSP: the test stack's ravilo-web sets no CSP_ALLOW_HTTP_CONNECT, so its own
  // pages cannot connect to the backend's plain-http address at all (a CSP block fails a fetch the same way a missing CORS header does).
  // Served from the intercepted URL, the page has Ravilo Web's origin — the one the backend's CORS_ALLOWED_ORIGINS lists — and nothing else.
  const failures: string[] = [];
  page.on("requestfailed", (req) => failures.push(`${req.method()} ${req.url()} ${req.failure()?.errorText}`));
  page.on("console", (msg) => { if (msg.type() === "error") failures.push(msg.text()); });
  await page.route(`${WEB}/__cors-probe`, (route) => route.fulfill({ contentType: "text/html", body: "<!doctype html><title>probe</title>" }));
  await page.goto(`${WEB}/__cors-probe`, { waitUntil: "domcontentloaded", timeout: 10_000 });
  const outcome = await page.evaluate(async (base) => {
    try {
      const res = await fetch(`${base}/api/tv/home`, {
        headers: { Authorization: "Bearer revoked-device-token", "X-Ravilo-Platform": "web", "X-Ravilo-Version": "9.99" },
      });
      return { status: res.status, error: (await res.json()).error as string };
    } catch (e) {
      return { failed: String(e) };
    }
  }, server!);

  expect(outcome, failures.join("\n")).toEqual({ status: 401, error: "Invalid or missing device token" });
});
