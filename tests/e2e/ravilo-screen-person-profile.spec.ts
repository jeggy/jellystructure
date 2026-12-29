import { test, expect, type Page } from "@playwright/test";
import { fakeAvPlayInitScript } from "./helpers/screen-cast";

// DEB-8825 (DEB-8652 FR-5's TV amendment, FR-1, FR-2, FR-4, FR-6, FR-7) — the person page's profile on the Tizen full app: C · Header photo, at the round's
// canvas px, with a flat scrim and no blur. Driven with keyboard events through the REAL ravilo-screen.js bundle; the backend is stood in for by page.route,
// so this proves what the page draws and where it puts focus with the answers it gets, not what the server says. Lab Tizen QA is the separate row.

test.use({ viewport: { width: 1920, height: 1080 } });

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";
const API = "http://app:9505";
const TMDB = "https://img.test";
const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");

const card = (id: string, title: string) => ({ id, kind: "MOVIE", title, year: 2024, genre: null, rating: null, poster_url: `/api/tv/image/${id}`, backdrop_url: null });
const movie = { card: card("m1", "Paper Moon"), synopsis: "A con artist.", runtime: 90, related: [], logo_url: null,
  cast: [{ id: "101", name: "Ada Quill", role: "Lead", image_url: `${TMDB}/ada-w185.jpg` }, { id: "102", name: "Bo Marsh", role: null, image_url: null }] };
const grid = { items: Array.from({ length: 12 }, (_, i) => ({ card: card(`g${i}`, `Story ${i}`) })), total: 12 };
const profile = {
  id: 101, name: "Ada Quill", image_url: `${TMDB}/ada-h632.jpg`, birthday: "1950-03-14", deathday: "2019-01-11", place_of_birth: "Springfield",
  biography: "First paragraph of the life.\n\nSecond paragraph of the life.", biography_language: "en",
};

type Opts = {
  profile?: object | null | "hang"; lang?: string; delay?: Promise<void>;
  /** DEB-9863 — the profile by the language the read says the app is drawn in, and the `X-Ravilo-Language` of each profile read. */
  profileIn?: Record<string, object>; asked?: string[];
  /** DEB-11618 — the Danish read is asked for but not answered until this resolves. */
  holdDanish?: Promise<void>;
};

async function boot(page: Page, opts: Opts = {}) {
  await page.addInitScript(fakeAvPlayInitScript);
  await page.addInitScript(([lang]) => {
    localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
    localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    if (lang) localStorage.setItem("ravilo.screen.language", lang);
  }, [opts.lang ?? ""] as const);
  await page.routeWebSocket(/\/api\/tv\/events/, () => {});
  const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
  await page.route(`${TMDB}/ada-w185.jpg`, route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  await page.route(`${TMDB}/ada-h632.jpg`, route => route.fulfill({ status: 200, contentType: "image/png", body: PNG }));
  await page.route(`${API}/**`, async route => {
    const path = new URL(route.request().url()).pathname;
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204 });
    if (path === "/api/tv/home") return json(route, 200, { heroes: [], channels: [], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none",
      rows: [{ id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [movie.card] }] });
    if (path === "/api/tv/movie/m1") return json(route, 200, movie);
    if (path === "/api/tv/playstate") return json(route, 200, {});
    if (path === "/api/tv/browse/seeded") return json(route, 200, grid);
    if (path === "/api/tv/browse/person/101/profile") {
      if (opts.delay) await opts.delay;
      if (opts.profile === "hang") return new Promise(() => {});
      const language = route.request().headers()["x-ravilo-language"] ?? "";
      opts.asked?.push(language);
      if (language === "da" && opts.holdDanish) await opts.holdDanish;
      if (opts.profileIn?.[language]) return json(route, 200, opts.profileIn[language]);
      return opts.profile === null ? json(route, 404) : json(route, 200, opts.profile ?? profile);
    }
    if (path.startsWith("/api/tv/image/")) return route.fulfill({ status: 200, contentType: "image/png", body: PNG });
    return json(route, 404);
  });
  await page.goto(SCREEN_URL);
  await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
}

/** Home → the film's page → Down to its Cast & Crew tab and the cast → OK on the first face: the person page, focus on its grid. */
async function openPerson(page: Page) {
  await page.keyboard.press("Enter");
  await expect(page.locator("#detail-play")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowDown");                                         // DEB-9839 FR-6: the open tab ...
  while (!(await page.locator("#detail-tab-cast.focused").count())) await page.keyboard.press("ArrowRight");   // ... Cast & Crew, which opens as it takes focus
  await page.keyboard.press("ArrowDown");
  await expect(page.locator(".detail-face.focused")).toHaveCount(1);
  while (!(await page.locator("#detail-cast-0.focused").count())) await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("Enter");
  await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
}

const box = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
  const r = element.getBoundingClientRect();
  return { x: Math.round(r.left), y: Math.round(r.top), w: Math.round(r.width), h: Math.round(r.height) };
});
/** Where an element sits in the layout, which a focus scale in flight does not change. */
const laid = (page: Page, selector: string) => page.locator(selector).evaluate(element => {
  const e = element as HTMLElement;
  return { x: e.offsetLeft, y: e.offsetTop, w: e.offsetWidth, h: e.offsetHeight };
});
const css = (page: Page, selector: string, property: string) => page.locator(selector).evaluate((element, p) => getComputedStyle(element).getPropertyValue(p), property);

test("a cast face opens the page with the portrait and More on the one line, 136 px tall, and focus on the grid (DEB-8652 FR-5)", async ({ page }) => {
  await boot(page);
  await openPerson(page);
  await expect(page.locator("#person-more")).toHaveText("More");
  const photo = await box(page, ".browse-head .person-photo");
  expect(photo).toMatchObject({ w: 70, h: 104 });
  expect(await css(page, ".person-photo", "border-top-left-radius")).toBe("8px");
  expect(await css(page, ".person-photo", "border-top-width")).toBe("1px");
  expect(await css(page, ".person-photo", "border-top-color")).toBe("rgba(255, 255, 255, 0.14)");
  expect(await css(page, ".person-photo", "box-shadow")).toBe("none");
  const head = await box(page, ".browse-head");
  expect(head.h).toBe(136);
  const name = await box(page, ".browse-heading");
  const more = await box(page, "#person-more");
  expect(name.x - (photo.x + photo.w)).toBe(22);              // 22 px between the photo and the name
  expect(more.x - (name.x + name.w)).toBe(22);                // and between the name and More
  expect(more.h).toBe(44);
  expect(more.x).toBeGreaterThan(name.x);
  // The line draws the carried photo and never needs the larger one (FR-5); the panel's box loads it over the carried one.
  await expect(page.locator(".person-photo img")).toHaveCount(1);
  await expect(page.locator(".person-photo img")).toHaveAttribute("src", `${TMDB}/ada-w185.jpg`);
  await expect(page.locator(".person-photo img.loaded")).toHaveCount(1);
  await expect(page.locator(".browse-cluster")).toContainText("Paper Moon");
  await expect(page.locator("#browse-tile-0")).toHaveClass(/focused/);   // arrival stays on the grid
});

test("More opens the panel with Close focused: 1560 wide, a 220 x 330 portrait, a flat scrim, no blur and no shadow (FR-5, FR-2)", async ({ page }) => {
  await boot(page);
  await openPerson(page);
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#person-more")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  await expect(page.locator("#person-close")).toHaveClass(/focused/);
  expect(await box(page, ".person-panel")).toMatchObject({ w: 1560 });
  expect((await box(page, ".person-panel")).h).toBeLessThanOrEqual(920);
  expect(await box(page, ".person-panel-photo")).toMatchObject({ w: 220, h: 330 });
  expect(await css(page, ".person-panel-name", "font-size")).toBe("42px");
  expect(await css(page, ".person-panel-facts", "font-size")).toBe("21px");
  expect(await css(page, ".person-panel-bio", "font-size")).toBe("21px");
  expect((await box(page, "#person-close")).h).toBe(52);
  expect(await css(page, ".person-scrim", "background-color")).toBe("rgb(5, 6, 10)");
  expect(await css(page, ".person-scrim", "backdrop-filter")).toMatch(/^(none|)$/);
  expect(await css(page, ".person-scrim", "filter")).toBe("none");
  expect(await css(page, ".person-panel", "box-shadow")).toBe("none");
  expect(await css(page, ".person-panel-photo", "box-shadow")).toBe("none");
  // FR-2: the born line with the place, the died line with the age; the biography whole, in its paragraphs.
  await expect(page.locator(".person-panel-fact")).toHaveText(["Born 14 March 1950 · Springfield", "Died 11 January 2019 (aged 68)"]);
  await expect(page.locator(".person-panel-para")).toHaveText(["First paragraph of the life.", "Second paragraph of the life."]);
  await expect(page.locator(".person-panel-name")).toHaveText("Ada Quill");
  await expect(page.locator(".person-panel-photo img")).toHaveCount(2);
  await expect(page.locator(".person-panel-photo img").nth(1)).toHaveAttribute("src", `${TMDB}/ada-h632.jpg`);
});

test("Back and Close shut the panel and return focus to More; nothing under the scrim moves while it is open (FR-5)", async ({ page }) => {
  await boot(page);
  await openPerson(page);
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  await expect(page.locator("#person-panel")).toBeVisible();
  for (const key of ["ArrowDown", "ArrowLeft", "ArrowRight", "ArrowUp"]) await page.keyboard.press(key);
  await expect(page.locator("#person-close")).toHaveClass(/focused/);
  await page.keyboard.press("Escape");
  await expect(page.locator("#person-panel")).toHaveCount(0);
  await expect(page.locator("#person-more")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  await expect(page.locator("#person-close")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  await expect(page.locator("#person-panel")).toHaveCount(0);
  await expect(page.locator("#person-more")).toHaveClass(/focused/);
  // More is the one stop: sideways stays, Down is the grid, Up is the bar.
  await page.keyboard.press("ArrowRight");
  await expect(page.locator("#person-more")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowDown");
  await expect(page.locator("#browse-tile-0")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#nav-home")).toHaveClass(/focused/);
});

// DEB-9858 (FR-66) — More is the first row's Up; a row further down goes to the poster above it.
test("Up from a person's second row is the first row, and only then More (DEB-9858, FR-66)", async ({ page }) => {
  await boot(page);
  await openPerson(page);
  await expect(page.locator("#person-more")).toHaveCount(1);
  for (const [key, lands] of [["ArrowDown", "browse-tile-6"], ["ArrowRight", "browse-tile-7"], ["ArrowUp", "browse-tile-1"],
    ["ArrowUp", "person-more"], ["ArrowUp", "nav-home"]]) {
    await page.keyboard.press(key);
    await expect(page.locator(".shell-target.focused")).toHaveId(lands);
  }
});

test("a long biography scrolls with Down and Up inside the panel, and Close keeps the panel's foot (FR-5)", async ({ page }) => {
  const long = Array.from({ length: 14 }, (_, i) => `Paragraph ${i + 1}. ` + "A sentence of the life that runs on. ".repeat(12)).join("\n\n");
  await boot(page, { profile: { ...profile, biography: long } });
  await openPerson(page);
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  expect((await box(page, ".person-panel")).h).toBeLessThanOrEqual(920);
  const closeBefore = await box(page, "#person-close");
  expect(await page.locator(".person-panel-bio").evaluate(e => e.scrollTop)).toBe(0);
  await page.keyboard.press("ArrowDown");
  expect(await page.locator(".person-panel-bio").evaluate(e => e.scrollTop)).toBeGreaterThan(0);
  await page.keyboard.press("ArrowUp");
  expect(await page.locator(".person-panel-bio").evaluate(e => e.scrollTop)).toBe(0);
  expect(await box(page, "#person-close")).toEqual(closeBefore);
  expect(closeBefore.y + closeBefore.h).toBeLessThanOrEqual(1080);
});

test("the biography shows whole lines only: the text area is a whole number of 33.6 px lines, and so is every scroll stop (FR-5, DEB-8967)", async ({ page }) => {
  const LINE = 33.6;
  const whole = (px: number) => { const lines = px / LINE; return Math.abs(lines - Math.round(lines)); };
  // The stand-in's four paragraphs, long enough to scroll.
  const four = Array.from({ length: 4 }, (_, i) => `Paragraph ${i + 1}. ` + "A sentence of the life that runs on. ".repeat(30)).join("\n\n");
  await boot(page, { profile: { ...profile, biography: four } });
  await openPerson(page);
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  const bio = page.locator(".person-panel-bio");
  const metrics = () => bio.evaluate(e => ({ h: e.getBoundingClientRect().height, scrollTop: e.scrollTop, max: e.scrollHeight - e.clientHeight }));
  const open = await metrics();
  expect(open.max).toBeGreaterThan(0);                       // it does scroll
  expect(open.h).toBeGreaterThan(5 * LINE);
  expect(whole(open.h)).toBeLessThan(0.02);                  // at rest the visible text ends on a line boundary
  expect(open.scrollTop).toBe(0);
  // Down to the end and back: every stop is a whole number of lines (scrollTop is whole px on Tizen's engine, so half a px is its tolerance).
  const stops: number[] = [];
  for (let i = 0; i < 12; i++) {
    await page.keyboard.press("ArrowDown");
    const m = await metrics();
    stops.push(m.scrollTop);
    expect(whole(m.scrollTop) * LINE).toBeLessThan(0.6);
  }
  expect(stops[0]).toBeGreaterThan(0);
  expect(stops[stops.length - 1]).toBe((await metrics()).max);   // the last stop is the end of the text, which is a whole number of lines too
  for (let i = 0; i < 12; i++) await page.keyboard.press("ArrowUp");
  expect((await metrics()).scrollTop).toBe(0);
  expect((await box(page, "#person-close")).y + 52).toBeLessThanOrEqual(1080);
});

test("a short biography is shown whole: the text area is as tall as its lines, none hidden (FR-5, DEB-9009)", async ({ page }) => {
  // Two lines or so: Tizen 5.0 draws 33 px lines, so a 2-line text is 66 px and must not count as one 33.6 px line.
  const short = "A short life, told in a sentence or two. ".repeat(5).trim();
  await boot(page, { profile: { ...profile, biography: short } });
  await openPerson(page);
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  const m = await page.locator(".person-panel-bio").evaluate(e => ({ h: e.getBoundingClientRect().height, scrollHeight: e.scrollHeight, line: parseFloat(getComputedStyle(e).lineHeight) }));
  expect(m.scrollHeight).toBeLessThanOrEqual(m.h + 0.5);     // nothing is scrolled out of view
  expect(m.h).toBeGreaterThanOrEqual(2 * m.line - 0.5);      // and it is more than one line
});

test("the line is as tall loading, answered and answered 404, and the grid does not move (FR-4, FR-6)", async ({ page }) => {
  let release!: () => void;
  const gate = new Promise<void>(resolve => { release = resolve; });
  await boot(page, { delay: gate });
  await openPerson(page);
  await expect(page.locator("#person-more")).toHaveCount(0);   // nothing to open until the answer lands
  const loading = { head: await box(page, ".browse-head"), grid: await laid(page, "#browse-tile-0"), photo: await box(page, ".person-photo") };
  expect(loading.photo).toMatchObject({ w: 70, h: 104 });
  await expect(page.locator(".person-photo img")).toHaveCount(1);   // the carried photo alone
  release();
  await expect(page.locator("#person-more")).toBeVisible();
  expect(await box(page, ".browse-head")).toEqual(loading.head);
  expect(await laid(page, "#browse-tile-0")).toEqual(loading.grid);
  await expect(page.locator("#browse-tile-0")).toHaveClass(/focused/);
});

test("a 404 leaves the carried photo, name, role and count, and no More; a person with no photo draws their initial (FR-6, FR-1)", async ({ page }) => {
  await boot(page, { profile: null });
  await openPerson(page);
  await expect(page.locator(".person-photo img.loaded")).toHaveCount(1);
  await expect(page.locator("#person-more")).toHaveCount(0);
  expect((await box(page, ".browse-head")).h).toBe(136);
  await expect(page.locator(".browse-heading")).toHaveText("Ada Quill");
  await expect(page.locator(".browse-count")).toHaveText("12 titles");
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#nav-home")).toHaveClass(/focused/);   // no More: Up from the grid is the bar, as before
  // Bo Marsh has no photo: the initial on the plate, no <img>.
  await page.keyboard.press("Escape");   // Back to the film's page, on the face it was opened from
  await expect(page.locator("#detail-cast-0")).toBeVisible();
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator("#browse-tile-0.focused")).toBeVisible();
  await expect(page.locator(".person-photo img")).toHaveCount(0);
  await expect(page.locator(".person-photo .person-initial")).toHaveText("B");
});

test("a person with neither a biography nor a date has no More (FR-5)", async ({ page }) => {
  await boot(page, { profile: { id: 101, name: "Ada Quill", image_url: null } });
  await openPerson(page);
  await expect(page.locator(".person-photo img.loaded")).toHaveCount(1);   // the carried photo, which is all the line draws
  await expect(page.locator("#person-more")).toHaveCount(0);
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#nav-home")).toHaveClass(/focused/);
});

test("Danish: the born and died lines read as FR-2 gives them (FR-7)", async ({ page }) => {
  await boot(page, { lang: "da" });
  await openPerson(page);
  await page.keyboard.press("ArrowUp");
  await page.keyboard.press("Enter");
  await expect(page.locator(".person-panel-fact")).toHaveText(["Født 14. marts 1950 · Springfield", "Død 11. januar 2019 (68 år)"]);
});

/** From the person page with focus on the grid: Up to More, Up to the bar, along it to the face, the profile menu's Settings row, Dansk. Leaves Settings open. */
async function pickDanishInSettings(page: Page, asked: string[]) {
  await page.keyboard.press("ArrowUp");
  await expect(page.locator("#person-more")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowUp");
  for (let i = 0; i < 4 && !(await page.locator("#nav-profile.focused").count()); i++) await page.keyboard.press("ArrowRight");
  await expect(page.locator("#nav-profile")).toHaveClass(/focused/);
  await page.keyboard.press("Enter");
  await expect(page.locator("#profile-menu")).toHaveClass(/\bon\b/);
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await expect(page.locator("#set-lang-tv")).toHaveClass(/focused/);
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await expect(page.locator("#set-title")).toHaveText("Indstillinger");
  expect(asked).toEqual(["en"]);
}

test("Dansk picked in Settings over a person's page: Back reads the profile again in Danish, and More and the biography follow (DEB-9863, FR-3 amended)", async ({ page }) => {
  const asked: string[] = [];
  const danish = { ...profile, biography: "Første afsnit af livet.", biography_language: "da" };
  await boot(page, { asked, profileIn: { en: profile, da: danish } });
  await openPerson(page);
  await expect(page.locator("#person-more")).toHaveText("More");
  expect(asked).toEqual(["en"]);
  await pickDanishInSettings(page, asked);
  await page.keyboard.press("Escape");
  await expect.poll(() => asked).toEqual(["en", "da"]);
  await expect(page.locator("#person-more")).toHaveText("Mere");
  while (!(await page.locator("#person-more.focused").count())) await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await expect(page.locator(".person-panel-bio")).toHaveText("Første afsnit af livet.");
  await expect(page.locator(".person-panel-fact").first()).toHaveText("Født 14. marts 1950 · Springfield");
});

test("More opened before the Danish answer lands: the open panel draws the Danish biography and facts when it does (DEB-11618, DEB-9863 FR-68)", async ({ page }) => {
  const asked: string[] = [];
  let release!: () => void;
  const holdDanish = new Promise<void>(resolve => { release = resolve; });
  const danish = { ...profile, biography: "Første afsnit af livet.", biography_language: "da" };
  await boot(page, { asked, profileIn: { en: profile, da: danish }, holdDanish });
  await openPerson(page);
  await expect(page.locator("#person-more")).toHaveText("More");
  await pickDanishInSettings(page, asked);
  await page.keyboard.press("Escape");
  await expect.poll(() => asked).toEqual(["en", "da"]);
  await expect(page.locator("#person-more")).toHaveText("Mere");
  while (!(await page.locator("#person-more.focused").count())) await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  // The Danish answer is still held: the panel opens on what the page holds.
  await expect(page.locator(".person-panel-bio")).toHaveText("First paragraph of the life.Second paragraph of the life.");
  await expect(page.locator("#person-close")).toHaveClass(/focused/);
  release();
  await expect(page.locator(".person-panel-bio")).toHaveText("Første afsnit af livet.");
  await expect(page.locator(".person-panel-fact").first()).toHaveText("Født 14. marts 1950 · Springfield");
  await expect(page.locator("#person-close")).toHaveClass(/focused/);
});
