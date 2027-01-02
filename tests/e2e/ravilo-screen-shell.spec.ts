import { test, expect } from "@playwright/test";
import { noKeyNamesInitScript } from "./helpers/screen-cast";

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";

// DEB-5852 (FR-5) — Android TV's top bar at 2 px per dp: 120 px, solid in the background colour, no gradient.
test("Tizen the top bar is 120 px, solid #0A0C13, with the 52 px mark, 44 px wordmark and 30 px tabs (DEB-5852, FR-5)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.route("**/api/tv/home", route => route.fulfill({ status: 200, contentType: "application/json",
    body: JSON.stringify({ heroes: [], channels: [], rows: [], tile_shape: "POSTER", hero_height_pct: 48 }) }));
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
  });
  await page.goto(SCREEN_URL);
  await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
  const bar = page.locator(".shell-bar");
  await expect(bar).toHaveCSS("height", "120px");
  await expect(bar).toHaveCSS("background-color", "rgb(10, 12, 19)");
  await expect(bar).toHaveCSS("background-image", "none");
  expect(await page.locator(".shell-brand .brand-mark").evaluate(e => (e as HTMLElement).offsetWidth)).toBe(52);
  await expect(page.locator(".shell-brand")).toHaveCSS("font-size", "44px");
  await expect(page.locator("#nav-movies")).toHaveCSS("font-size", "30px");
  expect(await page.locator("#nav-profile").evaluate(e => (e as HTMLElement).offsetWidth)).toBe(80);
  expect(await page.locator("#shell-body").evaluate(e => (e as HTMLElement).getBoundingClientRect().top)).toBe(120);
});

// DEB-6685 (DEB-6630, DEB-5852 FR-1, FR-4) — a load failure is centred in the page body under the kept bar, as Android TV's LoadError is,
// and its button is the primary one: a solid surface at rest, the accent fill when focused.
for (const [name, path, url] of [["Home", "**/api/tv/home", ""], ["a browse page", "**/api/tv/browse?**", "movies"]] as const) {
  test(`Tizen ${name}'s load failure is centred in the page body and its Retry is primary (DEB-6685)`, async ({ page }) => {
    await page.setViewportSize({ width: 1920, height: 1080 });
    await page.route(path, route => route.fulfill({ status: 503, contentType: "application/json", body: "{}" }));
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    if (url) {
      await page.keyboard.press("ArrowUp");
      for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowLeft");
      await page.keyboard.press("ArrowRight");
      await page.keyboard.press("Enter");
      await expect(page.locator("#shell-body .browse-heading")).toHaveText("Movies");
    }
    const failure = page.locator("#shell-body .load-failure");
    await expect(failure).toHaveCount(1);
    const retry = page.locator("#shell-body .load-failure-retry");
    await expect(retry).toHaveClass(/\bprimary\b/);
    const middle = (r: { top: number; bottom: number }) => (r.top + r.bottom) / 2;
    const parts = await page.evaluate(() => {
      const rect = (e: Element) => e.getBoundingClientRect();
      const title = rect(document.querySelector(".load-failure-title")!);
      const button = rect(document.querySelector(".load-failure-retry")!);
      return { block: { top: title.top, bottom: button.bottom }, body: rect(document.querySelector("#shell-body")!) };
    });
    expect(Math.abs(middle(parts.block) - middle(parts.body))).toBeLessThanOrEqual(2);   // the block's own middle is the body's
    expect(parts.block.top).toBeGreaterThan(parts.body.top + 200);   // not directly under the heading
    await expect(retry).toHaveClass(/\bfocused\b/);
    await expect.poll(() => retry.evaluate(e => { const s = getComputedStyle(e, "::before"); return `${s.backgroundColor} ${s.opacity}`; })).toBe("rgb(255, 255, 255) 1");   // DEB-11505 (DEB-11467 FR-13): the face, not the dim accent; DEB-12068 (DEB-12066 FR-15): white again
  });
}

// The shell's entry point precedes the sign-in piece. A remembered receiver token is enough to
// exercise its router without deriving or faking a server feed; piece 2 replaces this boot bridge.
test("Tizen shell moves spatially across the bar and Back restores each page's focus (DEB-4656 FR-4)", async ({ page }) => {
  const errors: string[] = [];
  page.on("pageerror", error => errors.push(error.message));
  await page.route("**/api/tv/browse?**", route => route.fulfill({ status: 200, contentType: "application/json",
    body: JSON.stringify({ query: "", items: [{ id: "sample", kind: "MOVIE", title: "Paper Lantern",
      year: 2024, genre: null, rating: null, poster_url: null, backdrop_url: null }], total: 1 }) }));
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    (window as any).__exitCalls = 0;
    window.close = () => { (window as any).__exitCalls++; };
  });
  await page.goto(SCREEN_URL);
  await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
  const focused = page.locator("#shell .shell-target.focused");
  await expect(focused).toHaveCount(1);
  await expect(focused).toHaveAttribute("id", "shell-page-target");

  await page.keyboard.press("ArrowUp");
  await expect(focused).toHaveAttribute("data-row", "bar");   // Up from the full-width hero block lands on the bar item nearest its centre
  for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowLeft");
  await expect(focused).toHaveAttribute("id", "nav-home");
  await page.keyboard.press("ArrowRight");
  await expect(focused).toHaveAttribute("id", "nav-movies");
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell-body .browse-heading")).toHaveText("Movies");
  await expect(focused).toHaveAttribute("id", "browse-tile-0");
  await page.keyboard.press("ArrowUp");
  await expect(focused).toHaveAttribute("id", "nav-movies");
  await page.keyboard.press("ArrowRight");
  await expect(focused).toHaveAttribute("id", "nav-series");
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell-body .browse-heading")).toHaveText("Series");
  await page.keyboard.press("Escape");
  // DEB-9988 (seven-small-tv-papercuts FR-14) — a bar press on a tab sets the stack to Home plus that tab, so Back from Series is Home, not Movies.
  await expect(page.locator("#shell-body > .skeleton-home, #shell-body > .load-failure")).toHaveCount(1);   // Home: its feed is not mocked (FR-20)
  await expect(focused).toHaveAttribute("id", "nav-movies");
  await page.keyboard.press("Escape");
  expect(await page.evaluate(() => (window as any).__exitCalls)).toBe(1);
  await expect(focused).toHaveCount(1);
  expect(errors).toEqual([]);
});

test("Back on Home moves to the bar before exiting; all five bar targets are reachable", async ({ page }) => {
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    (window as any).__exitCalls = 0;
    window.close = () => { (window as any).__exitCalls++; };
  });
  await page.goto(SCREEN_URL);
  const focused = page.locator("#shell .shell-target.focused");
  await expect(focused).toHaveAttribute("id", "shell-page-target");
  await page.evaluate(() => window.dispatchEvent(new KeyboardEvent("keydown", { key: "XF86Back" })));
  await expect(focused).toHaveAttribute("id", "nav-home");
  for (const id of ["nav-movies", "nav-series", "nav-search", "nav-profile"]) {
    await page.keyboard.press("ArrowRight");
    await expect(focused).toHaveAttribute("id", id);
  }
  await page.evaluate(() => window.dispatchEvent(new KeyboardEvent("keydown", { key: "XF86Back" })));
  expect(await page.evaluate(() => (window as any).__exitCalls)).toBe(1);
});

// DEB-9856 (restores DEB-4654 FR-4 at FR-13's floor) — a 2017 set (Tizen 3.0, Chromium 47) sends a key code and no `key`. The bundle
// names the key itself there, so the arrows, OK and Back answer on Home as they do on a newer set.
test("Tizen Home answers the arrows, OK and Back on an engine with no KeyboardEvent.key (DEB-9856)", async ({ page }) => {
  const errors: string[] = [];
  page.on("pageerror", error => errors.push(error.message));
  await page.route("**/api/tv/browse?**", route => route.fulfill({ status: 200, contentType: "application/json",
    body: JSON.stringify({ query: "", items: [], total: 0 }) }));
  await page.addInitScript(noKeyNamesInitScript);
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
  });
  await page.goto(SCREEN_URL);
  await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
  const focused = page.locator("#shell .shell-target.focused");
  await expect(focused).toHaveAttribute("id", "shell-page-target");
  // A remote's key as that engine delivers it: the code alone (Back is 10009).
  const remoteKey = (keyCode: number) => page.evaluate(code => {
    window.dispatchEvent(new KeyboardEvent("keydown", { keyCode: code, bubbles: true } as KeyboardEventInit));
  }, keyCode);

  await page.keyboard.press("ArrowUp");
  await expect(focused).toHaveAttribute("data-row", "bar");
  for (let i = 0; i < 6; i++) await page.keyboard.press("ArrowLeft");
  await expect(focused).toHaveAttribute("id", "nav-home");
  await page.keyboard.press("ArrowRight");
  await expect(focused).toHaveAttribute("id", "nav-movies");
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell-body .browse-heading")).toHaveText("Movies");
  await remoteKey(10009);
  await expect(page.locator("#shell-body .browse-heading")).toHaveCount(0);   // Back left the browse page for Home
  await expect(focused).toHaveAttribute("id", "nav-movies");

  // The name each handler asks for, from the code alone; a code no handler names is the standard's `Unidentified`, never undefined.
  const names = await page.evaluate(codes => codes.map(code => {
    let seen: unknown = "no keydown";
    const read = (e: Event) => { seen = (e as KeyboardEvent).key; };
    document.addEventListener("keydown", read, true);
    document.body.dispatchEvent(new KeyboardEvent("keydown", { keyCode: code, bubbles: true } as KeyboardEventInit));
    document.removeEventListener("keydown", read, true);
    return seen;
  }), [8, 13, 27, 37, 38, 39, 40, 48, 57, 19, 412, 413, 415, 417, 10009, 10252, 65]);
  expect(names).toEqual(["Backspace", "Enter", "Escape", "ArrowLeft", "ArrowUp", "ArrowRight", "ArrowDown", "0", "9", "MediaPause",
    "MediaRewind", "MediaStop", "MediaPlay", "MediaFastForward", "XF86Back", "MediaPlayPause", "Unidentified"]);
  expect(errors).toEqual([]);
});

test("a row re-enters at its last tile and scrolls it into view", async ({ page }) => {
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
  });
  await page.goto(SCREEN_URL);
  const focused = page.locator("#shell .shell-target.focused");
  await expect(focused).toHaveAttribute("id", "shell-page-target");
  await page.keyboard.press("ArrowUp");
  await page.evaluate(() => {
    const body = document.getElementById("shell-body")!;
    body.innerHTML = '<div id="test-row" style="display:flex;width:140px;overflow-x:auto"><div id="tile-a" class="shell-target" data-row="tiles" tabindex="-1" style="width:110px;height:90px;flex:none">A</div><div id="tile-b" class="shell-target" data-row="tiles" tabindex="-1" style="width:110px;height:90px;flex:none">B</div><div id="tile-c" class="shell-target" data-row="tiles" tabindex="-1" style="width:110px;height:90px;flex:none">C</div></div>';
  });
  await page.keyboard.press("ArrowDown");
  await expect(focused).toHaveAttribute("data-row", "tiles");
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("ArrowRight");
  await expect(focused).toHaveAttribute("id", "tile-c");
  await expect.poll(() => page.locator("#test-row").evaluate(row => row.scrollLeft)).toBeGreaterThan(0);
  await page.keyboard.press("ArrowUp");
  await expect(focused).toHaveAttribute("data-row", "bar");
  await page.keyboard.press("ArrowDown");
  await expect(focused).toHaveAttribute("id", "tile-c");
  await expect(focused).toHaveCount(1);
});

// DEB-6629 (DEB-2596 FR-1; DEB-5852) — the bar's last target and the picker's tiles are the viewer's own face: initials from the display
// name on the gradient ProfileFace picks by a hash of the user id (ids hash to ramp 4 and ramp 0), round, never the word "Profile".
test("Tizen the app bar and the profile picker draw each viewer's initials on their own gradient (DEB-6629, DEB-2596 FR-1)", async ({ page }) => {
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.route("**/api/tv/home", route => route.fulfill({ status: 200, contentType: "application/json",
    body: JSON.stringify({ heroes: [], channels: [], rows: [], tile_shape: "POSTER", hero_height_pct: 48 }) }));
  await page.addInitScript(() => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([
      { userId: "viewer", displayName: "Test Viewer", token: "t1" },
      { userId: "other", displayName: "qa-lab", token: "t2" },
    ]));
  });
  await page.goto(SCREEN_URL);
  // Two profiles and none active: the picker opens, a round face per viewer, the name under it.
  await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
  const faces = page.locator("#profile-picker-body .profile-face:not(.profile-plus)");
  await expect(faces).toHaveCount(2);
  await expect(faces.nth(0)).toHaveAttribute("data-initial", "TV");
  await expect(faces.nth(1)).toHaveAttribute("data-initial", "Q");
  await expect(faces.nth(0)).toHaveCSS("background-image", "linear-gradient(145deg, rgb(224, 99, 154), rgb(177, 92, 208))");
  await expect(faces.nth(1)).toHaveCSS("background-image", "linear-gradient(145deg, rgb(123, 110, 240), rgb(63, 182, 245))");
  await expect(faces.nth(0)).toHaveCSS("border-radius", "50%");
  expect(await faces.nth(0).evaluate(e => [(e as HTMLElement).offsetWidth, (e as HTMLElement).offsetHeight])).toEqual([192, 192]);   // layout size: the focused tile grows 1.10 by transform (DEB-11331, FR-7)
  expect(await faces.nth(0).evaluate(e => getComputedStyle(e, "::before").content)).toBe('"TV"');
  await expect(page.locator("#profile-picker-body .profile-name")).toHaveText(["Test Viewer", "qa-lab", "Add user"]);

  // Picking the first viewer: the bar's circle carries their initials and their gradient, and keeps "Profile" as its accessible name.
  await page.keyboard.press("Enter");
  await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
  const avatar = page.locator("#nav-profile");
  await expect(avatar).toHaveAttribute("data-initial", "TV");
  await expect(avatar).toHaveAttribute("aria-label", "Profile");
  await expect(avatar).toHaveCSS("background-image", "linear-gradient(145deg, rgb(224, 99, 154), rgb(177, 92, 208))");
  expect(await avatar.evaluate(e => (e as HTMLElement).textContent)).toBe("");
  expect(await avatar.evaluate(e => getComputedStyle(e, "::before").content)).toBe('"TV"');
  await expect(avatar).toHaveCSS("font-size", "32px");
});

// DEB-9861 (FR-67) — Back on the picker *Switch profile* opened returns to the page under it, as the viewer who left it. Before this the
// press was nobody's: the only way off *Who's watching?* was to pick a profile, which opens a fresh Home.
test.describe("Tizen Back on Who's watching? (DEB-9861, FR-67)", () => {
  const SERVER = "http://app:9505";
  const viewer = { userId: "viewer", displayName: "Test Viewer", token: "test-token" };
  const other = { userId: "other", displayName: "Other Viewer", token: "other-token" };

  async function boot(page: import("@playwright/test").Page, profiles: object[]) {
    const seen = { sockets: 0, browse: [] as string[] };
    await page.addInitScript((list) => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify(list));
    }, profiles);
    await page.routeWebSocket(/\/api\/tv\/events/, () => { seen.sockets++; });
    await page.route(`${SERVER}/**`, async (route) => {
      const req = route.request();
      const url = new URL(req.url());
      const json = (status: number, body: object) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (url.pathname === "/api/tv/home") return json(200, { heroes: [], channels: [], rows: [], tile_shape: "POSTER", hero_height_pct: 48 });
      if (url.pathname === "/api/tv/browse") {
        seen.browse.push(`${url.searchParams.get("kind")} ${req.headers()["authorization"]}`);
        return json(200, { query: "", items: [], total: 0 });
      }
      if (url.pathname === "/api/tv/signin/code") return json(200, { available: true, code: "ABCDEF", secret: "test-secret", expiresAt: Date.now() + 600_000 });
      if (url.pathname === "/api/tv/signin/poll") return json(202, { state: "waiting" });
      return route.fulfill({ status: 204 });
    });
    await page.goto(SCREEN_URL);
    return seen;
  }

  /** Home → Movies → the profile's face → the menu → *Switch profile* (focused first). */
  async function switchFromMovies(page: import("@playwright/test").Page) {
    await expect(page.locator("#nav-home.focused")).toBeVisible();
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");
    await expect(page.locator("#shell-body .browse-heading")).toHaveText("Movies");
    await expect(page.locator(".browse-count")).toHaveText("0 titles");
    await page.keyboard.press("ArrowUp");
    for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");   // the face is the bar's last target, wherever the bar was entered
    await expect(page.locator("#nav-profile")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#profile-menu")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await expect(page.locator("#shell")).not.toHaveClass(/\bon\b/);
  }

  test("Sign out is red at rest and #ff6b6b with a dark label in focus, never the theme colour (DEB-11505, DEB-11467 FR-13)", async ({ page }) => {
    await boot(page, [viewer]);
    await expect(page.locator("#nav-home.focused")).toBeVisible();
    for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");   // the face is the bar's last target
    await expect(page.locator("#nav-profile")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#profile-menu")).toHaveClass(/\bon\b/);
    const signOut = page.locator("#profile-menu .profile-choice.danger");
    await expect(signOut).toHaveCount(1);
    const paint = () => signOut.evaluate(e => { const s = getComputedStyle(e); return { background: s.backgroundColor, color: s.color }; });
    await page.waitForTimeout(350);
    expect(await paint()).toEqual({ background: "rgba(224, 57, 58, 0.24)", color: "rgb(255, 162, 156)" });
    for (let i = 0; i < 2; i++) await page.keyboard.press("ArrowDown");   // the menu opens on Switch profile (My List above it); Settings, then Sign out
    await expect(signOut).toHaveClass(/\bfocused\b/);
    await page.waitForTimeout(350);
    expect(await paint()).toEqual({ background: "rgb(255, 107, 107)", color: "rgb(10, 12, 19)" });
  });

  async function backOnMovies(page: import("@playwright/test").Page) {
    await expect(page.locator("#profile-picker")).not.toHaveClass(/\bon\b/);
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await expect(page.locator("#shell-body .browse-heading")).toHaveText("Movies");
    await expect(page.locator("#nav-movies")).toHaveClass(/\bcur\b/);
    await expect(page.locator("#nav-profile")).toHaveClass(/focused/);
    await expect(page.locator("#nav-profile")).toHaveAttribute("data-initial", "TV");
  }

  test("Back returns to the page, as the same viewer, with its Back stack", async ({ page }) => {
    const seen = await boot(page, [viewer]);
    await expect.poll(() => seen.sockets).toBe(1);
    await switchFromMovies(page);
    await page.keyboard.press("Escape");
    await backOnMovies(page);
    await expect.poll(() => seen.sockets).toBe(2);                                 // the socket the picker closed is open again
    // The next read is this viewer's: Series, one tab to the left of the face's two.
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#nav-series")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#shell-body .browse-heading")).toHaveText("Series");
    expect(seen.browse.filter(b => b.startsWith("series"))).toEqual(["series Bearer test-token"]);
    // The stack under the picker was kept, and the Series press replaced Movies above Home (DEB-9988, FR-14): Series, Home.
    await page.keyboard.press("Escape");
    await expect(page.locator("#nav-home")).toHaveClass(/\bcur\b/);
    expect(await page.evaluate(() => localStorage.getItem("ravilo.screen.profiles"))).toContain("test-token");
  });

  test("the TV remote's Back (10009, no key name) does the same", async ({ page }) => {
    await boot(page, [viewer]);
    await switchFromMovies(page);
    await page.evaluate(() => {
      const event = new KeyboardEvent("keydown", { bubbles: true });
      Object.defineProperty(event, "keyCode", { get: () => 10009 });
      window.dispatchEvent(event);
    });
    await backOnMovies(page);
  });

  test("through Add user: Back is the picker, and Back again the page", async ({ page }) => {
    const seen = await boot(page, [viewer]);
    await switchFromMovies(page);
    await page.keyboard.press("ArrowRight");                                       // Add user
    await page.keyboard.press("Enter");
    await expect(page.locator("#signin")).toHaveClass(/\bon\b/);
    await expect(page.locator("#signin-code")).toHaveText("ABC DEF");
    await page.keyboard.press("Escape");
    await expect(page.locator("#signin")).not.toHaveClass(/\bon\b/);
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Escape");
    await backOnMovies(page);
    await expect.poll(() => seen.sockets).toBe(2);
  });

  test("picking a profile is still a fresh Home, and a later picker returns to that viewer", async ({ page }) => {
    await boot(page, [viewer, other]);
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Enter");                                            // Test Viewer
    await switchFromMovies(page);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("Enter");                                            // Other Viewer
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await expect(page.locator("#nav-home")).toHaveClass(/\bcur\b/);
    await expect(page.locator("#nav-profile")).toHaveAttribute("data-initial", "OV");
    await switchFromMovies(page);
    await page.keyboard.press("Escape");
    await expect(page.locator("#shell")).toHaveClass(/\bon\b/);
    await expect(page.locator("#shell-body .browse-heading")).toHaveText("Movies");
    await expect(page.locator("#nav-profile")).toHaveAttribute("data-initial", "OV");
  });

  test("a picker with nobody to return to keeps its Back", async ({ page }) => {
    await boot(page, [viewer, other]);
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#profile-picker")).toHaveClass(/\bon\b/);
    await expect(page.locator("#shell")).not.toHaveClass(/\bon\b/);
    await expect(page.locator("#profile-picker-body .profile-choice").first()).toHaveClass(/focused/);
  });
});
