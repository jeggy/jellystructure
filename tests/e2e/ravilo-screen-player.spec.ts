import { test, expect, type APIRequestContext, type Page } from "@playwright/test";
import { paintedRow } from "./helpers/painted-at";
import { fakeAvPlayInitScript, ownSignInBucket, avplayCalls, waitForAvplayCall, scannedItemId, openPickerFromChrome } from "./helpers/screen-cast";

// R264 (FR-R264-3/4) — the receiver-only TV app is a whole player driven by the TV remote, not only by the
// phone: the transport on the remote's own keys, the two-level audio & subtitles picker on the TV, and one
// plain sentence when a title does not start. Driven through the REAL ravilo-screen.js bundle with the
// fake AVPlay phase 248 built (the owner has no Samsung TV; only AVPlay itself is stood in for).
//
// The mock Jellyfin gives Big Buck Bunny two audio tracks (eng default, dan), an English text subtitle and
// a Danish PGS subtitle — see TRACKS_ITEM_* in its server.js and ravilo-screen-tracks.spec.ts.

const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const JF_URL = process.env.JELLYFIN_URL ?? "http://localhost:8096";
const R252 = { "x-ravilo-platform": "phone", "x-ravilo-version": "9.99" };

test.describe("R264 — the TV remote drives the receiver's own player", () => {
  test("transport keys, the picker on the TV, and Back's two steps", async ({ page, request }) => {
    test.setTimeout(150_000);
    await page.addInitScript(fakeAvPlayInitScript);
    const pageErrors: string[] = [];
    page.on("pageerror", (err) => pageErrors.push(err.message));

    const { phoneToken, screenId } = await bootAndSignIn(page, request);
    const auth = { authorization: `Bearer ${phoneToken}` };
    const nowPlaying = async () => (await (await request.get(`/api/remote/devices/${screenId}`, { headers: auth })).json())?.now_playing ?? {};

    const itemId = await scannedItemId(request, phoneToken, "Big Buck Bunny", { username: JF_USER, password: JF_PASS });
    const play = await request.post("/api/remote/play", { headers: auth, data: { device_id: screenId, jellyfin_item_id: itemId, start_position_ms: 0 } });
    expect(play.status(), await play.text()).toBe(202);
    const opened = await waitForAvplayCall(page, "open");
    await waitForAvplayCall(page, "play", opened.index);
    await expect.poll(async () => (await nowPlaying()).loaded, { timeout: 15_000 }).toBe(true);

    // ── DEB-4845: AVPlay's plane is BEHIND the page — an opaque html/body hid it (black picture, sound). ──
    // Chromium cannot show Samsung's plane, so the test asserts the cause: nothing opaque is left over it.
    await expect(page.locator("html")).toHaveClass(/\bavplay-on\b/);
    const bg = await page.evaluate(() => [document.documentElement, document.body].map((e) => getComputedStyle(e).backgroundColor));
    expect(bg, "html and body must be transparent while AVPlay plays").toEqual(["rgba(0, 0, 0, 0)", "rgba(0, 0, 0, 0)"]);
    await expect(page.locator("#video")).toBeHidden();
    const rect = (await avplayCalls(page)).find((c) => c[0] === "setDisplayRect")!;
    expect(rect.slice(1), "the display rect is the page's own viewport").toEqual([0, 0, await page.evaluate(() => window.innerWidth), await page.evaluate(() => window.innerHeight)]);

    // ── Transport: OK pauses and shows the controls on Play (DEB-5025, FR-29); → moves focus, OK acts. ───
    const before = (await avplayCalls(page)).length;
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "pause", before);
    await expect(page.locator("#overlay")).toHaveClass(/\bon\b/);
    await expect(page.locator("#ov-play")).toHaveClass(/\bfoc\b/);
    const seekFrom = (await avplayCalls(page)).length;
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#ov-f30")).toHaveClass(/\bfoc\b/);
    expect((await avplayCalls(page)).slice(seekFrom).some((c) => c[0] === "seekTo"), "→ moves focus; it does not seek").toBe(false);
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "seekTo", seekFrom);

    // ── The picker: Audio & subtitles opens it on Subtitles, with Off, the languages and the size row. ──
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#ov-tracks")).toHaveClass(/\bfoc\b/);
    await page.keyboard.press("Enter");
    const picker = page.locator("#picker");
    await expect(picker).toHaveClass(/\bon\b/);
    await expect(picker, "the picker stays visible over AVPlay (DEB-4845)").toBeVisible();
    await expect(page.locator("html")).toHaveClass(/\bavplay-on\b/);
    const rows = page.locator("#pk-rows .pkr");
    await expect(rows.first()).toContainText(/\S/);
    const subtitleRows = await rows.count();
    expect(subtitleRows, "Off + at least one subtitle language + the size row").toBeGreaterThanOrEqual(3);
    await expect(page.locator("#pk-rows .pkr.pksz, #pk-rows .pkr .pksz")).toHaveCount(1);

    // Pick the first language after Off: a text subtitle is drawn by the receiver (R285) — the phone's
    // status says the same, because the picker and the remote share positions.
    await page.keyboard.press("ArrowDown");
    const focused = page.locator("#pk-rows .pkr.foc");
    await expect(focused).toHaveCount(1);
    await page.keyboard.press("Enter");
    await expect(picker).not.toHaveClass(/\bon\b/);
    await expect.poll(async () => (await nowPlaying()).selected_sub, { timeout: 10_000 }).toBeGreaterThanOrEqual(0);

    // ── Audio from the TV: → switches to the Audio tab, and a pick restreams with that track. ──────
    await openPickerFromChrome(page);
    await expect(picker).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#pk-tabs b.on")).toHaveCount(1);
    const audioRows = await rows.count();
    expect(audioRows).toBeGreaterThanOrEqual(2);
    const restreamFrom = (await avplayCalls(page)).length;
    // Focus the row that is not selected (the second language) and pick it.
    for (let i = 0; i < audioRows; i++) {
      const cls = (await rows.nth(i).getAttribute("class")) ?? "";
      if (!cls.includes("sel")) {
        const at = (await page.locator("#pk-rows .pkr").evaluateAll((els) => els.findIndex((e) => e.classList.contains("foc"))));
        for (let k = at; k < i; k++) await page.keyboard.press("ArrowDown");
        for (let k = at; k > i; k--) await page.keyboard.press("ArrowUp");
        break;
      }
    }
    await page.keyboard.press("Enter");
    const reopened = await waitForAvplayCall(page, "open", restreamFrom, 20_000);
    expect(String(reopened.call[1])).toContain("AudioStreamIndex=2");

    // ── Back: first press closes whatever is up, a press with nothing up stops and goes idle. ──────
    await openPickerFromChrome(page);
    await expect(picker).toHaveClass(/\bon\b/);
    await page.keyboard.press("Escape");
    await expect(picker).not.toHaveClass(/\bon\b/);
    await expect(page.locator("#overlay"), "closing the picker leaves the controls up, on Audio & subtitles").toHaveClass(/\bon\b/);
    await expect(page.locator("#ov-tracks")).toHaveClass(/\bfoc\b/);
    await page.keyboard.press("Escape");               // hides it
    await expect(page.locator("#overlay")).not.toHaveClass(/\bon\b/);
    await page.keyboard.press("Escape");               // stops
    await expect(page.locator("#idle")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await expect(page.locator("html")).not.toHaveClass(/\bavplay-on\b/);   // the page is opaque again off the stream

    expect(pageErrors, pageErrors.join("\n")).toEqual([]);
  });

  test("a title that cannot start says why, in one sentence, and goes back to idle", async ({ page, request }) => {
    test.setTimeout(120_000);
    await page.addInitScript(fakeAvPlayInitScript);
    const { phoneToken, screenId } = await bootAndSignIn(page, request, "e2e-player-phone-r264-b");
    const auth = { authorization: `Bearer ${phoneToken}` };
    // An id this library does not hold: the push goes out, the start is refused.
    const play = await request.post("/api/remote/play", { headers: auth, data: { device_id: screenId, jellyfin_item_id: "00000000000000000000000000000000", start_position_ms: 0 } });
    expect(play.status(), await play.text()).toBe(202);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 20_000 });
    await expect(page.locator("#failed-t")).not.toHaveText("");
    // Never the old catch-all: this server is reachable.
    await expect(page.locator("#noserver")).not.toHaveClass(/\bon\b/);
  });
});

test.describe("DEB-5025 (FR-28–FR-30) — the Samsung player has Android TV's control bar and keys", () => {
  /** Big Buck Bunny playing on a freshly paired fake-AVPlay TV; the fake's stream is 60 s long, so a scrub step is 5 s. */
  async function playing(page: Page, request: APIRequestContext, phoneDevice: string, title = "Big Buck Bunny") {
    await page.addInitScript(fakeAvPlayInitScript);
    const pageErrors: string[] = [];
    page.on("pageerror", (err) => pageErrors.push(err.message));
    const { phoneToken, screenId } = await bootAndSignIn(page, request, phoneDevice);
    const auth = { authorization: `Bearer ${phoneToken}` };
    const itemId = await scannedItemId(request, phoneToken, title, { username: JF_USER, password: JF_PASS });
    const play = await request.post("/api/remote/play", { headers: auth, data: { device_id: screenId, jellyfin_item_id: itemId, start_position_ms: 0 } });
    expect(play.status(), await play.text()).toBe(202);
    const opened = await waitForAvplayCall(page, "open");
    await waitForAvplayCall(page, "play", opened.index);
    await expect.poll(async () => (await (await request.get(`/api/remote/devices/${screenId}`, { headers: auth })).json())?.now_playing?.loaded, { timeout: 15_000 }).toBe(true);
    await expect(page.locator("#overlay"), "a start has the controls hidden").not.toHaveClass(/\bon\b/);
    return { pageErrors };
  }
  const calls = async (page: Page, name: string, from: number) => (await avplayCalls(page)).slice(from).filter((c) => c[0] === name);

  /**
   * DEB-11793 (DEB-11787, FR-3) — the events a Tizen remote raises, played in the page's own clock so a hold and a 0.8 s landing are timed
   * by the page and not by Playwright's round trips. A `read` snapshots the scrub's time text, whether the bar is scrubbing, the ms since
   * the script began, and every `seekTo` the fake AVPlay has been asked for since [from].
   */
  type Step = ["down" | "up" | "repeat", string, number] | ["wait", number] | ["read"];
  type Seen = { t: number; scrub: string | null; scrubbing: boolean; seeks: number[] };
  const remote = (page: Page, from: number, steps: Step[]): Promise<Seen[]> =>
    page.evaluate(async ([from, steps]) => {
      const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
      const t0 = performance.now();
      const seen: Seen[] = [];
      for (const s of steps as Step[]) {
        if (s[0] === "wait") await sleep(s[1]);
        else if (s[0] === "read") seen.push({ t: Math.round(performance.now() - t0), scrub: document.getElementById("ov-scrub")!.textContent, scrubbing: document.getElementById("ov-seek")!.classList.contains("scrub"),
          seeks: ((window as any).__avplayCalls as any[]).slice(from as number).filter((c) => c[0] === "seekTo").map((c) => c[1] as number) });
        else window.dispatchEvent(new KeyboardEvent(s[0] === "up" ? "keyup" : "keydown", { key: s[1], keyCode: s[2], repeat: s[0] === "repeat", bubbles: true }));
      }
      return seen;
    }, [from, steps] as const);
  const FF: [string, number] = ["MediaFastForward", 417];
  const RW: [string, number] = ["MediaRewind", 412];
  const RIGHT: [string, number] = ["ArrowRight", 39];
  /** A press: the key going down and up, as a tap on the remote. */
  const tap = (k: [string, number]): Step[] => [["down", ...k], ["up", ...k]];
  /** A film of 2 h playing from 20:00, so no step below meets a bound (the fake's own stream is 60 s). */
  const twoHourFilm = async (page: Page) => { await page.evaluate(() => { (window as any).__avplay.setDuration(7_200_000); (window as any).__avplay.jump(1_200_000); }); };

  // DEB-5849 (FR-7) — the picture of where a scrub lands. The mock media server gives Big Buck Bunny one sheet of six tiles, one every 10 s;
  // Sintel has none. A sheet is counted where the media server answers it, so "no request before" and "once" are read from the source.
  const sheetsAsked = async (request: APIRequestContext) => (await (await request.get(`${JF_URL}/__mock/stats`)).json()).trickplay as number;
  const clock = (text: string | null) => { const p = (text ?? "").trim().split(":").map(Number); return p.reduceRight((ms, v, i) => ms + v * 1000 * 60 ** (p.length - 1 - i), 0); };

  test("the first arrow step on the bar shows the tile with the step's background-position, no sheet is asked for before it, and Back hides it", async ({ page, request }) => {
    test.setTimeout(150_000);
    // The sheets are counted where the page asks for them: the backend keeps a sheet on disk once it has fetched it, so a title another test
    // already scrubbed is answered without a media server call and the mock's own count would read 0 here.
    let asked = 0;
    page.on("request", (r) => { if (/\/previews\/.*\.jpg/.test(r.url())) asked++; });
    await playing(page, request, "e2e-player-phone-5849-a");
    await page.keyboard.press("ArrowUp");                    // hidden: acts, focus Play → the seek bar
    await expect(page.locator("#ov-seek")).toHaveClass(/\bfoc\b/);
    await page.waitForTimeout(700);
    expect(asked, "Play and the controls coming up ask for no sheet").toBe(0);
    // DEB-11793 (FR-3) — a tap lands 0.8 s later by itself, so the tile is read with → held: the target glides on to the 60 s stream's end and waits there.
    await page.keyboard.down("ArrowRight");
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await expect(page.locator("#ov-scrub"), "a held → reaches the end of the stream").toHaveText("1:00", { timeout: 6_000 });
    await expect(page.locator("#ov-trick"), "hidden until its sheet has loaded, then shown").toHaveClass(/\bon\b/, { timeout: 15_000 });
    const where = async () => page.evaluate(() => getComputedStyle(document.getElementById("ov-trick-pic")!).backgroundPosition.replace(/-0px/g, "0px"));
    const tileOf = async () => { const n = Math.min(Math.floor(clock(await page.locator("#ov-scrub").textContent()) / 10_000), 5); return `${-(n % 10) * 320}px ${-Math.floor(n / 10) * 180}px`.replace(/-0px/g, "0px"); };
    expect(await where(), "the tile of the scrub position, in pixels of the sheet").toBe(await tileOf());
    const box = await page.locator("#ov-trick").boundingBox();
    expect(box!.width).toBeCloseTo(592, 0);
    expect(box!.height).toBeCloseTo(332, 0);
    expect(asked, "one sheet, and the glide is inside it").toBe(1);
    await page.keyboard.up("ArrowRight");
    await page.keyboard.press("Escape");                     // Back closes the scrub
    await expect(page.locator("#ov-seek")).not.toHaveClass(/\bscrub\b/);
    await expect(page.locator("#ov-trick")).toBeHidden();
  });

  test("a title with no preview pictures shows the time only", async ({ page, request }) => {
    test.setTimeout(150_000);
    const asked0 = await sheetsAsked(request);
    await playing(page, request, "e2e-player-phone-5849-b", "Sintel");
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#ov-seek")).toHaveClass(/\bfoc\b/);
    await page.keyboard.down("ArrowRight");                  // held: a tap would have landed by itself after 0.8 s
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await expect(page.locator("#ov-scrub")).toHaveText(/\d/);
    await page.waitForTimeout(1_000);
    await expect(page.locator("#ov-trick")).toBeHidden();
    expect(await sheetsAsked(request) - asked0).toBe(0);
    await page.keyboard.up("ArrowRight");
  });

  test("OK on hidden controls pauses and shows them with Play focused; the bar is built once with its seven parts", async ({ page, request }) => {
    test.setTimeout(150_000);
    const { pageErrors } = await playing(page, request, "e2e-player-phone-5025-a");
    const from = (await avplayCalls(page)).length;
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "pause", from);
    await expect(page.locator("#overlay")).toHaveClass(/\bon\b/);
    await expect(page.locator("#ov-play")).toHaveClass(/\bfoc\b/);
    await expect(page.locator("#ov-play")).toHaveText("▶");
    await expect(page.locator("#ov-title")).not.toHaveText("");
    await expect(page.locator("#ov-elapsed")).toHaveText(/\d/);
    await expect(page.locator("#ov-total")).toHaveText(/\d/);
    for (const id of ["ov-back", "ov-b10", "ov-f30", "ov-tracks"]) await expect(page.locator(`#${id}`)).toBeVisible();
    await expect(page.locator("#ov-next"), "no next episode is known for a film").toBeHidden();
    // OK on a shown Play toggles it again.
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "play", from);
    await expect(page.locator("#ov-play")).toHaveText("❚❚");
    expect(pageErrors, pageErrors.join("\n")).toEqual([]);
  });

  // DEB-11793 (DEB-11787, FR-3) — ← / → with the controls hidden show them and seek, with focus on the seek bar (replaces R350's walk from the
  // remembered control in the Samsung player); the −10s / +30s buttons on the row are taps that add up and land once.
  test("→ with the controls hidden shows them with focus on the bar and seeks +30 s once, 0.8 s later; ↑ and ↓ keep FR-29", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-5025-b");
    await twoHourFilm(page);
    const from = (await avplayCalls(page)).length;
    const [pressed] = await remote(page, from, [...tap(RIGHT), ["read"]]);
    expect(pressed.seeks, "the seek lands after the wait, not with the key").toEqual([]);
    expect(pressed.scrubbing).toBe(true);
    await expect(page.locator("#overlay")).toHaveClass(/\bon\b/);
    await expect(page.locator("#ov-seek"), "the first press puts the focus on the seek bar").toHaveClass(/\bfoc\b/);
    const seek = await waitForAvplayCall(page, "seekTo", from);
    expect(Number(seek.call[1])).toBeGreaterThanOrEqual(1_200_000 + 30_000);
    expect(Number(seek.call[1])).toBeLessThanOrEqual(1_200_000 + 40_000);
    await page.waitForTimeout(1_200);
    expect(await calls(page, "seekTo", from), "one seek").toHaveLength(1);
    // ↓ on the bar goes to Play, and from Play ← walks the row: −10s, and each OK is a tap.
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#ov-play")).toHaveClass(/\bfoc\b/);
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#ov-b10"), "off the bar ← still walks the row").toHaveClass(/\bfoc\b/);
    const back = (await avplayCalls(page)).length;
    await page.keyboard.press("Enter");
    const rewound = await waitForAvplayCall(page, "seekTo", back);
    expect(Number(rewound.call[1])).toBeGreaterThanOrEqual(1_200_000 + 20_000);
    expect(Number(rewound.call[1])).toBeLessThanOrEqual(1_200_000 + 35_000);
  });

  test("OK on +30s three times adds up and lands once; −10s the same, ahead of the wait it does not seek", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-11793-a");
    await twoHourFilm(page);
    await page.keyboard.press("ArrowDown");                  // hidden: ↓ reveals, focus Play
    await page.keyboard.press("ArrowRight");                 // +30s
    await expect(page.locator("#ov-f30")).toHaveClass(/\bfoc\b/);
    const from = (await avplayCalls(page)).length;
    const seen = await remote(page, from, [...tap(["Enter", 13]), ["wait", 200], ...tap(["Enter", 13]), ["wait", 200], ...tap(["Enter", 13]), ["read"]]);
    expect(seen[0].seeks, "nothing seeks while the taps are coming").toEqual([]);
    expect(seen[0].scrubbing).toBe(true);
    expect(clock(seen[0].scrub), "+90 s from the playhead").toBeGreaterThanOrEqual(1_200_000 + 90_000);
    expect(clock(seen[0].scrub)).toBeLessThanOrEqual(1_200_000 + 100_000);
    const seek = await waitForAvplayCall(page, "seekTo", from);
    expect(Number(seek.call[1])).toBeGreaterThanOrEqual(1_200_000 + 90_000);
    await page.waitForTimeout(1_500);
    expect(await calls(page, "seekTo", from), "one seek for three taps").toHaveLength(1);
  });

  test("on the seek bar ← and → are taps of −10 / +30 that land by themselves 0.8 s after the last; OK lands at once; Back cancels", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-5025-c");
    await twoHourFilm(page);
    let from = (await avplayCalls(page)).length;
    await page.keyboard.press("ArrowUp");                    // hidden: acts, focus Play → the seek bar
    await expect(page.locator("#ov-seek")).toHaveClass(/\bfoc\b/);
    // → and ←, 250 ms apart (a press within 150 ms of the last release would continue it), then OK before the wait is out.
    let seen = await remote(page, from, [...tap(RIGHT), ["wait", 250], ...tap(["ArrowLeft", 37]), ["wait", 100], ["read"], ...tap(["Enter", 13]), ["read"]]);
    expect(seen[0].scrubbing).toBe(true);
    expect(clock(seen[0].scrub), "+30 s then −10 s from the playhead").toBeGreaterThanOrEqual(1_200_000 + 20_000);
    expect(clock(seen[0].scrub)).toBeLessThanOrEqual(1_200_000 + 30_000);
    expect(seen[0].seeks, "a scrub seeks nothing until it lands").toEqual([]);
    expect(seen[1].seeks, "OK lands it at once").toHaveLength(1);
    expect(seen[1].scrubbing).toBe(false);
    await page.waitForTimeout(1_500);
    expect(await calls(page, "seekTo", from), "the timer does not land it a second time").toHaveLength(1);
    // A tap left alone lands by itself.
    from = (await avplayCalls(page)).length;
    await page.keyboard.press("ArrowRight");
    await waitForAvplayCall(page, "seekTo", from);
    await expect(page.locator("#ov-seek")).not.toHaveClass(/\bscrub\b/);
    // A second scrub, abandoned with Back: the controls stay up and nothing seeks.
    from = (await avplayCalls(page)).length;
    seen = await remote(page, from, [...tap(["ArrowLeft", 37]), ["read"], ...tap(["Escape", 27]), ["read"], ["wait", 1_400], ["read"]]);
    expect(seen[0].scrubbing).toBe(true);
    expect(seen[1].scrubbing, "Back cancels the scrub").toBe(false);
    expect(seen[2].seeks, "nothing seeks, even after the wait").toEqual([]);
    await expect(page.locator("#overlay")).toHaveClass(/\bon\b/);
    // ↓ from the bar goes to Play.
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#ov-play")).toHaveClass(/\bfoc\b/);
  });

  // DEB-11793 (FR-3, FR-1) — a hold glides: 30× from 0.4 s, doubling every 0.8 s, up to runtime ÷ 5 s (1440× on a 2 h film). The keys are played
  // in the page with the key repeats a held remote sends, which are never steps.
  test("holding ▶▶ for 5 s glides faster and faster with no steps, and seeks once, 0.8 s after the release, a little short of the time shown", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-11793-b");
    await twoHourFilm(page);
    const from = (await avplayCalls(page)).length;
    const held: Step[] = [["down", ...FF]];
    for (let i = 0; i < 50; i++) { held.push(["wait", 100], ["repeat", ...FF]); if (i === 9) held.push(["read"]); }
    held.push(["read"], ["up", ...FF], ["read"], ["wait", 500], ["read"]);
    const seen = await remote(page, from, held);
    const [at1s, at5s, released, before] = seen;
    const start = 1_200_000;
    expect(clock(at1s.scrub) - start, "1 s in: the tap and about 25 s of glide at 30× rising to 50×").toBeGreaterThanOrEqual(45_000);
    expect(clock(at1s.scrub) - start).toBeLessThanOrEqual(150_000);
    expect(clock(at5s.scrub) - start, "5 s in: the whole ramp, 20 to 45 min of a 2 h film").toBeGreaterThanOrEqual(15 * 60_000);
    expect(clock(at5s.scrub) - start).toBeLessThanOrEqual(55 * 60_000);
    expect(at5s.seeks, "a glide seeks nothing while it runs").toEqual([]);
    expect(before.seeks, "0.8 s after the release it has not landed yet at +0.5 s").toEqual([]);
    const seek = await waitForAvplayCall(page, "seekTo", from);
    expect(Number(seek.call[1])).toBeGreaterThanOrEqual(start + 15 * 60_000);
    expect(Number(seek.call[1]), "a little before the spot shown at the release (the take-back of 0.2 s at 1440×)").toBeLessThanOrEqual(clock(released.scrub));
    await page.waitForTimeout(1_500);
    expect(await calls(page, "seekTo", from), "one seek for the whole hold, and the repeats were never steps").toHaveLength(1);
  });

  /** DEB-11794 — the chip's three parts as the page lays them out, in one read, and the runs of dark (#0a0c13 chevrons) along a painted row of the white chip. */
  const rects = (page: Page) => page.evaluate(() => { const r = (id: string) => { const b = document.getElementById(id)!.getBoundingClientRect(); return { x: b.x, y: b.y, width: b.width, height: b.height }; }; return { mark: r("ov-scrub-fwd"), back: r("ov-scrub-back"), time: r("ov-scrub-t") }; });
  const dark = (row: [number, number, number][]) => { let n = 0, inside = false; for (const [r, g, b] of row) { const d = r < 110 && g < 110 && b < 130; if (d && !inside) n++; inside = d; } return n; };

  // DEB-11794 (FR-6, DEB-12097) — the speed mark in the time chip: ▶▶ from the start of a glide, ▶▶▶ from 100×, ▶▶▶▶ only at the top speed (1440× on a 2 h film), pointing the way of
  // travel, in #0a0c13 on the white chip, gone on release, none on a tap. The chevrons are counted from the pixels the page paints, along a row under the top of the mark.
  test("the time chip shows ▶▶ then ▶▶▶ then ▶▶▶▶ as a hold ramps, nothing on a tap, painted after the time, and goes on release", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-11794-c");
    await twoHourFilm(page);
    const from = (await avplayCalls(page)).length;
    // A tap: the chip shows the time and no chevron.
    await remote(page, from, [...tap(FF), ["wait", 100]]);
    expect(await page.locator("#ov-scrub svg").count(), "a tap glides nothing and shows no mark").toBe(0);
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await page.waitForTimeout(1_200);   // it has landed
    // A hold, kept down from the page with the repeats a remote sends, and the chip's chevron count sampled every 40 ms in the page's own clock.
    const start = () => page.evaluate(([key, code]) => {
      const w = window as any; w.__marks = []; w.__t0 = performance.now();
      const fire = (type: string, repeat: boolean) => window.dispatchEvent(new KeyboardEvent(type, { key: key as string, keyCode: code as number, repeat, bubbles: true }));
      fire("keydown", false);
      w.__rep = setInterval(() => fire("keydown", true), 100);
      w.__rec = setInterval(() => w.__marks.push([Math.round(performance.now() - w.__t0), document.querySelectorAll("#ov-scrub-fwd svg").length, document.querySelectorAll("#ov-scrub-back svg").length]), 40);
      w.__release = () => { clearInterval(w.__rep); fire("keyup", false); };
    }, FF);
    await start();
    // At the top speed (1440× at 4.9 s held on a 2 h film) the mark is four chevrons. The chip moves with the target, so it is read where it stands still: the target pinned at the end.
    await expect.poll(() => page.locator("#ov-scrub-fwd svg").count(), { timeout: 12_000, intervals: [50] }).toBe(4);
    await expect(page.locator("#ov-scrub-t"), "the hold has reached the end of the film, where the chip stops").toHaveText("2:00:00", { timeout: 15_000 });
    const at = await rects(page);
    expect(at.mark.x, "forward: after the time").toBeGreaterThan(at.time.x + at.time.width);
    expect(at.mark.x - (at.time.x + at.time.width), "10 px from the time").toBeCloseTo(10, 0);
    expect(at.mark.width, "four chevrons of 14 px, touching").toBeCloseTo(56, 0);
    expect(dark(await paintedRow(page, at.mark.x, at.mark.y + 3, at.mark.width)), "four chevrons are painted dark on the white chip").toBe(4);
    await page.evaluate(() => (window as any).__release());
    const marks = await page.evaluate(() => (window as any).__marks as [number, number, number][]);
    const firstAt = (n: number) => marks.find((m) => m[1] >= n)?.[0] ?? -1;
    expect(marks.every((m) => m[2] === 0), "forward never draws a chevron before the time").toBe(true);
    expect(firstAt(2), "▶▶ from the start of the glide, 0.4 s in").toBeGreaterThan(300);
    expect(firstAt(2)).toBeLessThan(900);
    expect(firstAt(3), "▶▶▶ from 100×, about 1.8 s held").toBeGreaterThan(1_500);
    expect(firstAt(3)).toBeLessThan(2_300);
    expect(firstAt(4), "▶▶▶▶ only at the top speed, about 4.9 s held").toBeGreaterThan(4_300);
    expect(marks.some((m) => m[1] === 2) && marks.some((m) => m[1] === 3), "it counts 2 then 3 on the way").toBe(true);
    await expect.poll(() => page.locator("#ov-scrub svg").count(), { timeout: 3_000, message: "the mark goes on release" }).toBe(0);
  });

  test("going back the time chip shows ◀◀ before the time, painted, and nothing after it", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-11794-d");
    await twoHourFilm(page);
    await page.evaluate(() => (window as any).__avplay.jump(5_400_000));
    await page.evaluate(([key, code]) => {
      const w = window as any;
      const fire = (type: string, repeat: boolean) => window.dispatchEvent(new KeyboardEvent(type, { key: key as string, keyCode: code as number, repeat, bubbles: true }));
      fire("keydown", false); w.__rep = setInterval(() => fire("keydown", true), 100);
      w.__release = () => { clearInterval(w.__rep); fire("keyup", false); };
    }, RW);
    await expect.poll(() => page.locator("#ov-scrub-back svg").count(), { timeout: 8_000, intervals: [50] }).toBe(4);
    await expect(page.locator("#ov-scrub-t"), "the hold has reached the start of the film, where the chip stops").toHaveText("0:00", { timeout: 15_000 });
    expect(await page.locator("#ov-scrub-fwd svg").count(), "nothing after the time going back").toBe(0);
    const bk = await rects(page);
    expect(bk.back.x + bk.back.width, "back: before the time, 10 px off it").toBeCloseTo(bk.time.x - 10, 0);
    expect(dark(await paintedRow(page, bk.back.x, bk.back.y + 3, bk.back.width)), "four chevrons painted before the time").toBe(4);
    await page.evaluate(() => (window as any).__release());
  });

  test("Back during a glide cancels it: playback stays where it was, nothing seeks", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-11793-c");
    await twoHourFilm(page);
    const from = (await avplayCalls(page)).length;
    const seen = await remote(page, from, [["down", ...FF], ["wait", 1_200], ["read"], ["up", ...FF], ["wait", 200], ...tap(["Escape", 27]), ["read"], ["wait", 1_400], ["read"]]);
    expect(seen[0].scrubbing).toBe(true);
    expect(seen[1].scrubbing).toBe(false);
    expect(seen[2].seeks).toEqual([]);
  });

  test("→ on the seek bar lands by itself 0.8 s after the key goes up, and ▶▶ three times fast lands once at +90 s", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-11793-d");
    await twoHourFilm(page);
    let from = (await avplayCalls(page)).length;
    await page.keyboard.press("ArrowUp");
    await expect(page.locator("#ov-seek")).toHaveClass(/\bfoc\b/);
    const seen = await remote(page, from, [...tap(RIGHT), ["wait", 600], ["read"], ["wait", 500], ["read"]]);
    expect(seen[0].seeks, "not yet at 0.6 s").toEqual([]);
    expect(seen[1].seeks, "landed by 1.1 s").toHaveLength(1);
    // ▶▶ three times, 220 ms apart.
    await page.waitForTimeout(1_000);
    from = (await avplayCalls(page)).length;
    const at = await remote(page, from, [...tap(FF), ["read"], ["wait", 220], ...tap(FF), ["read"], ["wait", 220], ...tap(FF), ["read"], ["wait", 1_500], ["read"]]);
    const base = clock(at[0].scrub) - 30_000;
    expect(clock(at[1].scrub) - base, "+60 s after two").toBeGreaterThanOrEqual(60_000);
    expect(clock(at[2].scrub) - base, "+90 s after three").toBeGreaterThanOrEqual(90_000);
    expect(clock(at[2].scrub) - base).toBeLessThanOrEqual(92_000);
    expect(at[2].seeks, "nothing seeks while the keys are coming").toEqual([]);
    expect(at[3].seeks, "one seek for three presses").toHaveLength(1);
    expect(at[3].seeks[0]).toBeGreaterThanOrEqual(clock(at[2].scrub) - 1_000);
  });

  test("OK on Audio & subtitles opens the picker, and ↓ no longer does", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-5025-d");
    await page.keyboard.press("ArrowDown");                  // hidden: ↓ only reveals
    await expect(page.locator("#overlay")).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowDown");                  // the row: ↓ does nothing
    await expect(page.locator("#picker")).not.toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#ov-tracks")).toHaveClass(/\bfoc\b/);
    await page.keyboard.press("Enter");
    await expect(page.locator("#picker")).toHaveClass(/\bon\b/);
    await expect(page.locator("#overlay"), "the controls hold behind the picker").toHaveClass(/\bon\b/);
  });

  // DEB-5124 (DEB-5025, FR-29) — QA DEB-5076: a Tizen remote's media keys arrive as XF86* names and key codes. Playwright cannot
  // type those names, so the page gets the events a Tizen webview would raise.
  // DEB-11793 (FR-3) — a press is a key going down and up; a key that never came up would be a hold.
  const tizenKey = (page: Page, key: string, keyCode: number) =>
    page.evaluate(([k, c]) => { for (const type of ["keydown", "keyup"]) window.dispatchEvent(new KeyboardEvent(type, { key: k as string, keyCode: c as number, bubbles: true })); }, [key, keyCode]);

  const tizenDown = (page: Page, key: string, keyCode: number) =>
    page.evaluate(([k, c]) => { window.dispatchEvent(new KeyboardEvent("keydown", { key: k as string, keyCode: c as number, bubbles: true })); }, [key, keyCode]);
  const tizenUp = (page: Page, key: string, keyCode: number) =>
    page.evaluate(([k, c]) => { window.dispatchEvent(new KeyboardEvent("keyup", { key: k as string, keyCode: c as number, bubbles: true })); }, [key, keyCode]);

  test("Tizen's media-key names and key codes act with focus on Audio & subtitles", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-5124-a");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#ov-tracks")).toHaveClass(/\bfoc\b/);
    let from = (await avplayCalls(page)).length;
    await tizenKey(page, "XF86PlayBack", 10252);
    await waitForAvplayCall(page, "pause", from);
    from = (await avplayCalls(page)).length;
    await tizenKey(page, "XF86AudioPlay", 415);
    await waitForAvplayCall(page, "play", from);
    from = (await avplayCalls(page)).length;
    await tizenKey(page, "XF86AudioPause", 19);
    await waitForAvplayCall(page, "pause", from);
    from = (await avplayCalls(page)).length;
    await tizenKey(page, "Unidentified", 417);               // the fast-forward key code, whatever its name
    // DEB-8849 (FR-3) — it starts a scrub on the bar and lands once, 0.8 s after the press (DEB-11793).
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await expect(page.locator("#ov-seek"), "◀◀/▶▶ move the focus to the bar").toHaveClass(/\bfoc\b/);
    const seek = await waitForAvplayCall(page, "seekTo", from);
    expect(Number(seek.call[1])).toBeGreaterThanOrEqual(30_000);
    expect(await calls(page, "seekTo", from)).toHaveLength(1);
  });

  // DEB-8859 (DEB-8849, FR-3) — ◀◀/▶▶ scrub with the picture and land once (0.8 s after the last key since DEB-11793). The fake stream is 60 s long,
  // so ▶▶ held runs to the last tile and waits there, clamped to the duration.
  test("▶▶ held shows the tile at the end of the stream and seeks once on its release; Enter lands a ◀◀ at once; Back cancels", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-8859-a");
    let from = (await avplayCalls(page)).length;
    await tizenDown(page, "MediaFastForward", 417);
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await expect(page.locator("#ov-seek")).toHaveClass(/\bfoc\b/);
    await expect(page.locator("#ov-scrub"), "a hold runs to the end of a 60 s stream").toHaveText("1:00", { timeout: 6_000 });
    await expect(page.locator("#ov-trick")).toHaveClass(/\bon\b/, { timeout: 15_000 });
    const where = () => page.evaluate(() => getComputedStyle(document.getElementById("ov-trick-pic")!).backgroundPosition.replace(/-0px/g, "0px"));
    expect(await where(), "the last tile of the sheet, 5 of 0..5").toBe(`${-5 * 320}px 0px`);
    expect(await calls(page, "seekTo", from), "nothing seeks while the key is down").toHaveLength(0);
    await page.waitForTimeout(1_500);                        // well past the bound, so the release's 0.2 s take-back still ends on it
    await tizenUp(page, "MediaFastForward", 417);
    const seek = await waitForAvplayCall(page, "seekTo", from);
    expect(Number(seek.call[1])).toBeGreaterThanOrEqual(59_000);
    await page.waitForTimeout(2_000);
    expect(await calls(page, "seekTo", from), "one seek for the hold").toHaveLength(1);
    await expect(page.locator("#ov-seek")).not.toHaveClass(/\bscrub\b/);

    // Enter lands at once, ahead of the timer.
    from = (await avplayCalls(page)).length;
    const seen = await remote(page, from, [...tap(RW), ["read"], ...tap(["Enter", 13]), ["read"]]);
    expect(seen[0].scrubbing).toBe(true);
    expect(seen[0].seeks).toEqual([]);
    expect(seen[1].seeks, "OK landed it inside the key's own handler").toHaveLength(1);
    await page.waitForTimeout(2_000);
    expect(await calls(page, "seekTo", from), "the timer does not seek a second time").toHaveLength(1);

    // Back cancels: the scrub ends, nothing seeks, even after the wait.
    from = (await avplayCalls(page)).length;
    await tizenKey(page, "MediaRewind", 412);
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#ov-seek")).not.toHaveClass(/\bscrub\b/);
    await page.waitForTimeout(1_400);
    expect(await calls(page, "seekTo", from)).toHaveLength(0);
  });

  test("the title without sheets: ▶▶ shows the time only and lands once", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-8859-b", "Sintel");
    const from = (await avplayCalls(page)).length;
    await tizenDown(page, "MediaFastForward", 417);
    await expect(page.locator("#ov-seek")).toHaveClass(/\bscrub\b/);
    await expect(page.locator("#ov-scrub")).toHaveText(/\d/);
    await expect(page.locator("#ov-trick")).toBeHidden();
    expect(await calls(page, "seekTo", from)).toHaveLength(0);
    await page.waitForTimeout(2_500);
    await tizenUp(page, "MediaFastForward", 417);
    const seek = await waitForAvplayCall(page, "seekTo", from);
    expect(Number(seek.call[1])).toBeGreaterThanOrEqual(59_000);
    await page.waitForTimeout(2_000);
    expect(await calls(page, "seekTo", from)).toHaveLength(1);
  });

  test("the focused Play keeps its glyph visible, and captions rise above the bar while it is up", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-5124-b");
    await page.evaluate(() => { document.getElementById("cues")!.classList.add("on"); document.getElementById("cues")!.textContent = "A caption"; });
    const cues = page.locator("#cues");
    const floor = (await cues.boundingBox())!;
    await page.keyboard.press("ArrowDown");
    await expect(page.locator("#ov-play")).toHaveClass(/\bfoc\b/);
    const colours = await page.locator("#ov-play").evaluate((n) => { const s = getComputedStyle(n); return [s.color, s.backgroundColor]; });
    expect(colours[0], "the glyph is not drawn in the disc's own colour").not.toEqual(colours[1]);
    const barTop = (await page.locator("#ov-bottom").boundingBox())!.y;
    await expect.poll(async () => { const b = await cues.boundingBox(); return b ? b.y + b.height : Infinity; }).toBeLessThanOrEqual(barTop);
    await expect(page.locator("#overlay")).not.toHaveClass(/\bon\b/, { timeout: 6_000 });
    await expect.poll(async () => { const b = await cues.boundingBox(); return b ? b.y + b.height : 0; }).toBeCloseTo(floor.y + floor.height, 0);
  });

  test("the controls hide 3.6 s after the last key while playing, and stay while paused; Back hides, then stops", async ({ page, request }) => {
    test.setTimeout(150_000);
    await playing(page, request, "e2e-player-phone-5025-e");
    const overlay = page.locator("#overlay");
    await page.keyboard.press("ArrowDown");
    await expect(overlay).toHaveClass(/\bon\b/);
    await page.waitForTimeout(2_800);
    await expect(overlay, "still up inside 3.6 s").toHaveClass(/\bon\b/);
    await expect(overlay).not.toHaveClass(/\bon\b/, { timeout: 3_000 });
    // Paused: the controls come up and stay well past 3.6 s.
    await page.keyboard.press("Enter");
    await expect(overlay).toHaveClass(/\bon\b/);
    await page.waitForTimeout(5_000);
    await expect(overlay, "held while paused").toHaveClass(/\bon\b/);
    // Back hides them; Back again stops.
    await page.keyboard.press("Escape");
    await expect(overlay).not.toHaveClass(/\bon\b/);
    await expect(page.locator("#idle")).not.toHaveClass(/\bon\b/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#idle")).toHaveClass(/\bon\b/, { timeout: 10_000 });
  });
});

// DEB-5396 (DEB-5394, FR-36) — the next episode's encode starts before the card: at the credits marker, or 60 s before the end with
// none, and a viewer who goes back, stops or cancels leaves nothing running. The backend is stood in for by page.route (as the title
// page's spec does), so this proves what the app SENDS and when, not what the encoder does with it. The fake AVPlay's stream is 120 s.
test.describe("DEB-5394 FR-36 — the next episode's encode starts before the card", () => {
  const API = "http://app:9505";
  const SEGMENTS = { credits_start_ms: 80_000 };

  type Seen = { prewarms: any[]; cancels: any[]; starts: any[]; stops: any[]; push: (message: object) => void };

  /** A two-episode series; the first plays from its page with the second as `nextId`. [segments]: the first episode's markers. */
  async function playingFirst(page: Page, segments: object | null, autoplayNext = true, turnOffInSettings = false): Promise<Seen> {
    const sockets: any[] = [];
    const seen: Seen = { prewarms: [], cancels: [], starts: [], stops: [], push: (message) => sockets.forEach((ws) => ws.send(JSON.stringify(message))) };
    const card = { id: "sr1", kind: "SERIES", title: "Paper Series", year: 2024, genre: null, rating: null, poster_url: "/api/tv/image/sr1-poster", backdrop_url: "/api/tv/image/sr1-backdrop" };
    const episode = (id: string, n: number, title: string, extra: object = {}) => ({ id, episode_number: n, title, runtime: 40, overview: null, still_url: `/api/tv/image/${id}-still`, ...extra });
    const series = { card, synopsis: "x", cast: [], related: [], logo_url: null,
      seasons: [{ index: 1, name: "Season 1", episodes: [episode("e1", 1, "Opening Reel", segments ? { segments } : {}), episode("e2", 2, "Second Reel")] }] };
    const feed = { heroes: [], channels: [], rows: [{ id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [card] }], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none" };
    await page.addInitScript(fakeAvPlayInitScript);
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
      (window as any).__avplay.setDuration(120_000);
    });
    await page.routeWebSocket(/\/api\/tv\/events/, (ws) => { sockets.push(ws); });   // accepted, silent until a test pushes the phone's command
    const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    await page.route(`${API}/**`, async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      const body = req.postData() ? JSON.parse(req.postData()!) : null;
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") return json(route, 200, feed);
      if (path === "/api/tv/series/sr1") return json(route, 200, series);
      if (path === "/api/tv/playstate") return json(route, 200, {});
      if (path === "/api/tv/config") return json(route, 200, { autoplay_next: autoplayNext });
      if (path === "/api/tv/playback/prewarm") { seen.prewarms.push(body); return json(route, 200, { status: "warm" }); }
      if (path === "/api/tv/playback/prewarm/cancel") { seen.cancels.push(body); return route.fulfill({ status: 204 }); }
      if (path === "/api/tv/playback/start") {
        seen.starts.push(body);
        return json(route, 200, { jellyfin_base_url: API, access_token: "", item_id: body.item_id, container: "ts", direct_play: false,
          hls_url: `${API}/hls/${body.item_id}/master.m3u8`, start_position_ms: 0, expires_at: 9_999_999_999 });
      }
      if (path === "/api/tv/playback/stop") { seen.stops.push(body); return route.fulfill({ status: 204 }); }
      if (path.startsWith("/api/tv/")) return route.fulfill({ status: 204 });
      return json(route, 404);
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    if (turnOffInSettings) {
      // DEB-5632 (DEB-5621 FR-11): Settings ▸ Playback ▸ Autoplay next episode, OK, Back to Home.
      await page.keyboard.press("ArrowUp");
      for (let i = 0; i < 4; i++) await page.keyboard.press("ArrowRight");
      await page.keyboard.press("Enter");
      await page.keyboard.press("ArrowDown");
      await page.keyboard.press("Enter");
      await page.keyboard.press("ArrowDown");   // Autoplay next episode
      await expect(page.locator("#set-autoplay-next")).toHaveClass(/focused/);
      await page.keyboard.press("Enter");
      await expect(page.locator("#set-autoplay-next")).toHaveAttribute("aria-checked", "false");
      await page.keyboard.press("Escape");
      await expect(page.locator("#nav-profile")).toHaveClass(/focused/);   // Back lands where Settings was opened from
      await page.keyboard.press("ArrowDown");
      await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    }
    await page.keyboard.press("Enter");
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "open");
    await expect.poll(() => seen.starts.map((s) => s.item_id)).toEqual(["e1"]);
    return seen;
  }
  const jump = (page: Page, ms: number) => page.evaluate((m) => (window as any).__avplay.jump(m), ms);
  const settle = (page: Page) => page.waitForTimeout(800);   // a few 250 ms ticks of the segment loop

  test("with a credits marker: nothing before it, one prewarm for nextId at it, and none sooner at 60 s before the end", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, SEGMENTS);
    await jump(page, 70_000);                       // inside the last 60 s, but before the credits: the marker decides
    await settle(page);
    expect(seen.prewarms).toEqual([]);
    await jump(page, 81_000);
    await expect.poll(() => seen.prewarms.length).toBe(1);
    expect(seen.prewarms[0].item_id).toBe("e2");
    expect(seen.prewarms[0].capabilities).toEqual(seen.starts[0].capabilities);
    await settle(page);
    expect(seen.prewarms, "one post, not one per tick").toHaveLength(1);
  });

  test("with no marker: nothing at 59 s, one prewarm at 60 s before the end (the card's last second is later)", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, null);
    await jump(page, 50_000);
    await settle(page);
    expect(seen.prewarms).toEqual([]);
    await jump(page, 60_500);
    await expect.poll(() => seen.prewarms.map((p) => p.item_id)).toEqual(["e2"]);
    await expect(page.locator("#nextup"), "the card is not up yet").not.toHaveClass(/\bon\b/);
  });

  test("a seek back before the trigger posts the cancel, and going past it again warms again", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, null);
    await jump(page, 62_000);
    await expect.poll(() => seen.prewarms).toHaveLength(1);
    // −10 s on the controls: ArrowDown reveals them on Play (a hidden ← / → is a seek since DEB-11793), one ArrowLeft reaches −10 s.
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowLeft");
    await expect(page.locator("#ov-b10")).toHaveClass(/\bfoc\b/);
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "e2" }]);
    await jump(page, 65_000);
    await expect.poll(() => seen.prewarms).toHaveLength(2);
  });

  const seeks = (page: Page) => page.evaluate(() => (window as any).__avplayCalls.filter((c: any[]) => c[0] === "seekTo").map((c: any[]) => c[1]));

  test("a seek back before the marker while the card shows posts no cancel, and the countdown's start adopts the warm job", async ({ page }) => {
    test.setTimeout(90_000);
    const seen = await playingFirst(page, SEGMENTS);
    await jump(page, 81_000);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    await expect.poll(() => seen.prewarms).toHaveLength(1);
    // The card owns OK and Back on the remote, so the seek comes as the phone's absolute seek, to 70 s: under the 80 s marker.
    seen.push({ type: "player_command", command: "seek", args: { position_ms: 70_000 } });
    await expect.poll(() => seeks(page)).toEqual([70_000]);
    await settle(page);
    expect(seen.cancels, "the card is up: the seek drops nothing").toEqual([]);
    await expect.poll(() => seen.starts.map((s) => s.item_id), { timeout: 20_000 }).toEqual(["e1", "e2"]);
    await settle(page);
    expect(seen.cancels, "the countdown's start is the adoption").toEqual([]);
    expect(seen.prewarms, "and nothing is warmed a second time").toHaveLength(1);
  });

  test("the same seek back with no card showing posts the cancel", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, null);    // no marker: the warm is at 60 s, the card in the last second
    await jump(page, 62_000);
    await expect.poll(() => seen.prewarms).toHaveLength(1);
    await expect(page.locator("#nextup")).not.toHaveClass(/\bon\b/);
    seen.push({ type: "player_command", command: "seek", args: { position_ms: 40_000 } });
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "e2" }]);
  });

  test("a forward seek that re-prepares posts no cancel and no second prewarm", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, null);
    await jump(page, 62_000);
    await expect.poll(() => seen.prewarms).toHaveLength(1);
    await page.evaluate(() => (window as any).__avplay.zeroAfterSeek(3_000));   // AVPlay reads 0 while it re-prepares
    await page.keyboard.press("ArrowDown");         // hidden: ↓ reveals, focus Play (a hidden → is a seek since DEB-11793)
    await page.keyboard.press("ArrowRight");
    await expect(page.locator("#ov-f30")).toHaveClass(/\bfoc\b/);
    await page.keyboard.press("Enter");             // +30 s, landed 0.8 s later
    await expect.poll(() => page.evaluate(() => (window as any).__avplayCalls.filter((c: any[]) => c[0] === "seekTo").length)).toBe(1);
    await page.waitForTimeout(4_500);               // the zero window and a few ticks after it
    expect(seen.cancels, "a forward seek never cancels").toEqual([]);
    expect(seen.prewarms, "so there is no second prewarm").toHaveLength(1);
  });

  test("the countdown starting nextId posts no cancel, with autoplay on", async ({ page }) => {
    test.setTimeout(90_000);
    const seen = await playingFirst(page, SEGMENTS);
    await jump(page, 81_000);
    await expect.poll(() => seen.prewarms).toHaveLength(1);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    await expect.poll(() => seen.starts.map((s) => s.item_id), { timeout: 20_000 }).toEqual(["e1", "e2"]);
    await settle(page);
    expect(seen.cancels, "the start is the adoption; nothing is cancelled").toEqual([]);
    expect(seen.prewarms).toHaveLength(1);
  });

  test("DEB-5632: autoplay turned off from Settings leaves the card waiting, and nothing starts nextId", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, SEGMENTS, true, true);   // the server's config says on; Settings turns it off
    await jump(page, 81_000);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    await expect(page.locator("#nu-c")).toHaveText("Next");
    await page.waitForTimeout(12_000);                              // past the 10 s a running countdown takes
    expect(seen.starts.map((s) => s.item_id)).toEqual(["e1"]);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    await expect(page.locator("#nu-c")).toHaveText("Next");
  });

  test("OK on the card and the controls' Next start nextId with no cancel", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, SEGMENTS);
    await jump(page, 81_000);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.starts.map((s) => s.item_id)).toEqual(["e1", "e2"]);
    await settle(page);
    expect(seen.cancels).toEqual([]);
  });

  test("Back on the card posts the cancel, and the title then plays on with nothing warming", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, SEGMENTS);
    await jump(page, 81_000);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    await expect.poll(() => seen.prewarms).toHaveLength(1);
    await page.keyboard.press("Escape");
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "e2" }]);
    await expect(page.locator("#nextup")).not.toHaveClass(/\bon\b/);
    await settle(page);
    expect(seen.prewarms, "a cancelled card does not warm again").toHaveLength(1);
  });

  test("Back out of the player after the prewarm cancels it; with autoplay off the prewarm still starts", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await playingFirst(page, null, false);
    await jump(page, 61_000);
    await expect.poll(() => seen.prewarms.map((p) => p.item_id)).toEqual(["e2"]);
    await page.keyboard.press("Escape");            // hides nothing (controls are down): stops the title
    await expect.poll(() => seen.cancels).toEqual([{ item_id: "e2" }]);
  });
});

// DEB-5081 (DEB-5078, FR-33) — a start that fails on our encoder before its first picture is asked once more, out of sight. The backend is
// stood in for by page.route, so this proves what the app SENDS and shows: how many starts, the stops and reports between them, and that
// the error screen never draws on a start that was asked again and played.
test.describe("DEB-5078 FR-33 — a start that fails on our encoder is asked once more", () => {
  const API = "http://app:9505";

  type Seen = { starts: any[]; stops: any[]; qoe: any[] };

  /** [encoders]: the `encoder` each successive start's ticket carries (undefined = the field is absent, as an older server sends it). */
  async function boot(page: Page, encoders: Array<string | undefined>): Promise<Seen> {
    const seen: Seen = { starts: [], stops: [], qoe: [] };
    const card = { id: "m1", kind: "MOVIE", title: "Paper Moon", year: 2024, genre: null, rating: null, poster_url: "/api/tv/image/m1-poster", backdrop_url: "/api/tv/image/m1-backdrop" };
    const detail = { card, synopsis: "x", runtime: 90, cast: [], related: [], logo_url: null };
    const feed = { heroes: [], channels: [], rows: [{ id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [card] }], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none" };
    await page.addInitScript(fakeAvPlayInitScript);
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    await page.route(`${API}/**`, async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") return json(route, 200, feed);
      if (path === "/api/tv/movie/m1") return json(route, 200, detail);
      if (path === "/api/tv/playstate") return json(route, 200, {});
      if (path === "/api/tv/playback/qoe") { seen.qoe.push(JSON.parse(req.postData()!)); return route.fulfill({ status: 204 }); }
      if (path === "/api/tv/playback/start") {
        const n = seen.starts.length;
        seen.starts.push(JSON.parse(req.postData() ?? "{}"));
        const encoder = encoders[Math.min(n, encoders.length - 1)];
        return json(route, 200, { jellyfin_base_url: API, access_token: "", item_id: "m1", container: "ts", direct_play: false,
          hls_url: `${API}/hls/m1/${n}/master.m3u8`, start_position_ms: 0, expires_at: 9_999_999_999, ...(encoder ? { encoder } : {}) });
      }
      if (path === "/api/tv/playback/stop") { seen.stops.push(JSON.parse(req.postData() ?? "{}")); return route.fulfill({ status: 204 }); }
      if (path.startsWith("/api/tv/")) return route.fulfill({ status: 204 });
      return json(route, 404);
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    return seen;
  }
  const failNext = (page: Page, times: number) => page.evaluate((n) => { (window as any).__avplay.failPrepareTimes = n; }, times);
  const pressPlay = async (page: Page) => {
    await page.keyboard.press("Enter");
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
  };
  const opens = (page: Page) => page.evaluate(() => (window as any).__avplayCalls.filter((c: any[]) => c[0] === "open").map((c: any[]) => c[1]));
  /** Every frame of the page's own state that says *That didn't start*: the failed view must never be on, at any moment of the run. */
  const watchFailed = (page: Page) => page.evaluate(() => {
    (window as any).__failedSeen = false;
    new MutationObserver(() => { if (document.getElementById("failed")?.classList.contains("on")) (window as any).__failedSeen = true; })
      .observe(document.getElementById("failed")!, { attributes: true, attributeFilter: ["class"] });
  });
  const failedSeen = (page: Page) => page.evaluate(() => (window as any).__failedSeen as boolean);

  test("a failure before the first picture on our encoder makes exactly one more start, with no error screen, and the second ticket plays", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, ["ours", "jellyfin"]);
    await watchFailed(page);
    await failNext(page, 1);
    await pressPlay(page);
    await expect.poll(() => seen.starts.length, { timeout: 15_000 }).toBe(2);
    await expect.poll(() => opens(page).then((o: string[]) => o.length), { timeout: 15_000 }).toBe(2);
    await waitForAvplayCall(page, "play");
    await expect(page.locator("#loading"), "the loading view is what the viewer sees until it plays").not.toHaveClass(/\bon\b/, { timeout: 15_000 });
    expect(await opens(page), "the second ticket is the one opened").toEqual([expect.stringContaining("/hls/m1/0/"), expect.stringContaining("/hls/m1/1/")]);
    expect(await failedSeen(page), "the error screen never drew").toBe(false);
    await page.waitForTimeout(1_000);
    expect(seen.starts, "and there is no third start").toHaveLength(2);
    expect(seen.starts[1], "the same item, the same capabilities").toMatchObject({ item_id: seen.starts[0].item_id, capabilities: seen.starts[0].capabilities });
    // The failed attempt is closed as any failed start: its own report with start_failure_status, and the session stopped at 0.
    expect(seen.stops[0], "the failed attempt's session is stopped at 0").toMatchObject({ item_id: "m1", position_ms: 0 });
    expect(seen.qoe[0], "each attempt reports as its own start").toMatchObject({ item_id: "m1", per_item: true, start_failure_status: -1 });
  });

  test("a second failure shows the error, and asks no third time", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, ["ours", "ours"]);
    await failNext(page, 2);
    await pressPlay(page);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 15_000 });
    await page.waitForTimeout(1_000);
    expect(seen.starts).toHaveLength(2);
    await expect.poll(() => seen.qoe.filter((q) => q.start_failure_status === -1).length).toBe(2);
  });

  test("a ticket with no encoder goes straight to the error", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, [undefined, "ours"]);
    await failNext(page, 1);
    await pressPlay(page);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 15_000 });
    await page.waitForTimeout(1_000);
    expect(seen.starts, "Jellyfin's or an older server's stream is not asked again").toHaveLength(1);
  });

  test("an error after the first frame makes no second start", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, ["ours", "ours"]);
    await pressPlay(page);
    const opened = await waitForAvplayCall(page, "open");
    await waitForAvplayCall(page, "play", opened.index);
    await expect.poll(() => page.evaluate(() => (window as any).webapis.avplay.getCurrentTime()), { timeout: 10_000 }).toBeGreaterThan(1_000);   // the first frame is a few ticks in
    await page.waitForTimeout(1_000);
    await page.evaluate(() => (window as any).__avplay.error("PLAYER_ERROR_CONNECTION_FAILED"));
    // DEB-5685 (FR-63) — the error is asked for again at the position first (this boot answers /playback/restream with nothing, so every try fails, 0 + 2 + 4 + 8 s), and only then ends.
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 30_000 });
    await page.waitForTimeout(1_000);
    expect(seen.starts, "a restream is not a start").toHaveLength(1);
  });

  test("Back during the second ask leaves nothing playing and makes no further start", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, ["ours", "ours"]);
    // Hold the second start so Back lands while it is in flight.
    let release!: () => void;
    const held = new Promise<void>((r) => { release = r; });
    let starts = 0, inFlight = 0;   // counted here, because the boot's own handler only records a start once it is let through
    await page.route(`${API}/api/tv/playback/start`, async (route) => { if (starts++ >= 1) { inFlight++; await held; } await route.fallback(); });
    await failNext(page, 1);
    await pressPlay(page);
    // Back only once the second ask is on the wire: before that the title is still the first attempt's (loaded), and Back means something else.
    await expect.poll(() => inFlight, { timeout: 15_000 }).toBe(1);
    await expect(page.locator("#loading")).toHaveClass(/\bon\b/);
    await page.keyboard.press("Escape");
    await expect(page.locator("#idle")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    release();
    await expect.poll(() => seen.starts.length, { timeout: 10_000 }).toBe(2);   // the held start is answered, and the app drops it
    await page.waitForTimeout(1_500);
    expect(await opens(page), "the second ticket is never opened").toHaveLength(1);
    await expect(page.locator("#failed")).not.toHaveClass(/\bon\b/);
  });
});

// DEB-5694 (DEB-5685, FR-63) — a play that loses the network after its first picture is asked for again at its position, and every end sends
// its stop with the position, retried. The backend is stood in for by page.route; `page.clock` jumps the 1/2 s stop waits and the 2/4/8 s restream waits.
test.describe("DEB-5685 FR-63 — a play that loses the network picks up where it was", () => {
  const API = "http://app:9505";

  type Seen = { starts: any[]; restreams: any[]; stops: any[]; qoe: any[]; progress: any[]; order: string[] };

  /**
   * [qoeStatuses]: the status each successive error report (one with play_error) is answered with (the last repeats). [restreamStatuses] / [stopStatuses]: the status each successive call is answered with (the last repeats); 200 on a restream is a new ticket.
   * [encoder]: the start ticket's encoder (undefined = the field is absent); [directPlay]: the start ticket's direct_play.
   */
  async function boot(page: Page, opts: { restreamStatuses?: number[]; stopStatuses?: number[]; qoeStatuses?: number[]; encoder?: string; directPlay?: boolean; twoAudio?: boolean } = {}): Promise<Seen> {
    const { restreamStatuses = [200], stopStatuses = [204], qoeStatuses = [204], encoder = "ours", directPlay = false, twoAudio = false } = opts;
    const seen: Seen = { starts: [], restreams: [], stops: [], qoe: [], progress: [], order: [] };
    const card = { id: "m1", kind: "MOVIE", title: "Paper Moon", year: 2024, genre: null, rating: null, poster_url: "/api/tv/image/m1-poster", backdrop_url: "/api/tv/image/m1-backdrop" };
    const detail = { card, synopsis: "x", runtime: 90, cast: [], related: [], logo_url: null };
    const feed = { heroes: [], channels: [], rows: [{ id: "new", title: "New Arrivals", kind: "NEWLY_ADDED", items: [card] }], tile_shape: "POSTER", hero_height_pct: 48, focus_detail: "none" };
    await page.addInitScript(fakeAvPlayInitScript);
    await page.addInitScript(() => {
      localStorage.setItem("ravilo.screen.serverUrl", "http://app:9505");
      localStorage.setItem("ravilo.screen.profiles", JSON.stringify([{ userId: "viewer", displayName: "Test Viewer", token: "test-token" }]));
    });
    await page.clock.install();   // time still flows; `page.clock.runFor` jumps it, firing every timer on the way
    const json = (route: any, status: number, body: object = {}) => route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    const ticketFor = (n: number) => ({ jellyfin_base_url: API, access_token: "", item_id: "m1", container: "ts", direct_play: directPlay,
      hls_url: `${API}/hls/m1/${n}/master.m3u8`, start_position_ms: 0, expires_at: 9_999_999_999, ...(encoder ? { encoder } : {}),
      ...(twoAudio ? { audio_stream_index: 1, audio: [{ index: 1, language: "eng", label: "English", codec: "aac", channels: 2, is_default: true }, { index: 2, language: "dan", label: "Dansk", codec: "aac", channels: 2 }] } : {}) });
    const nth = (statuses: number[], n: number) => statuses[Math.min(n, statuses.length - 1)];
    await page.route(`${API}/**`, async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      if (req.method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/home") return json(route, 200, feed);
      if (path === "/api/tv/movie/m1") return json(route, 200, detail);
      if (path === "/api/tv/playstate") return json(route, 200, {});
      if (path === "/api/tv/playback/start") { seen.starts.push(JSON.parse(req.postData() ?? "{}")); return json(route, 200, ticketFor(0)); }
      if (path === "/api/tv/playback/restream") {
        const n = seen.restreams.length;
        seen.restreams.push(JSON.parse(req.postData() ?? "{}"));
        const status = nth(restreamStatuses, n);
        return status === 200 ? json(route, 200, ticketFor(seen.restreams.length)) : json(route, status);
      }
      if (path === "/api/tv/playback/qoe") {
        const body = JSON.parse(req.postData() ?? "{}");
        const n = seen.qoe.filter((q) => q.play_error != null).length;   // [qoeStatuses] answers the error reports only; every other report is 204
        seen.qoe.push(body); seen.order.push("qoe");
        const status = body.play_error != null ? nth(qoeStatuses, n) : 204;
        return status < 300 ? route.fulfill({ status }) : json(route, status);
      }
      if (path === "/api/tv/playback/stop") {
        seen.order.push("stop");
        const n = seen.stops.length;
        seen.stops.push(JSON.parse(req.postData() ?? "{}"));
        const status = nth(stopStatuses, n);
        return status < 300 ? route.fulfill({ status }) : json(route, status);
      }
      if (path === "/api/tv/playback/progress") { seen.progress.push(JSON.parse(req.postData() ?? "{}")); return route.fulfill({ status: 204 }); }
      if (path.startsWith("/api/tv/")) return route.fulfill({ status: 204 });
      return json(route, 404);
    });
    await page.goto(SCREEN_URL);
    await expect(page.locator("#home-row-0-tile-0")).toHaveClass(/focused/);
    return seen;
  }
  /** Opens the title and plays it to a few ticks past its first frame (the fake's playhead ticks every 250 ms). */
  async function playPastFirstFrame(page: Page) {
    await page.keyboard.press("Enter");
    await expect(page.locator("#detail-play")).toHaveClass(/focused/);
    await page.keyboard.press("Enter");
    const opened = await waitForAvplayCall(page, "open");
    await waitForAvplayCall(page, "play", opened.index);
    await expect.poll(() => page.evaluate(() => (window as any).webapis.avplay.getCurrentTime()), { timeout: 10_000 }).toBeGreaterThan(1_000);
    await page.waitForTimeout(500);
  }
  const lose = (page: Page) => page.evaluate(() => (window as any).__avplay.error("PLAYER_ERROR_CONNECTION_FAILED"));
  const opens = (page: Page) => page.evaluate(() => (window as any).__avplayCalls.filter((c: any[]) => c[0] === "open").map((c: any[]) => c[1]));
  /** Jumps [ms] of the page's clock once [count] calls have reached the server and the app has had a moment to arm its next wait. */
  const advance = async (page: Page, calls: () => number, count: number, ms: number) => {
    await expect.poll(calls, { timeout: 10_000 }).toBe(count);
    await page.waitForTimeout(300);
    expect(calls(), "no call before its wait has run").toBe(count);
    await page.clock.runFor(ms);
  };

  test("an error after the first frame on our encoder restreams once at the position, under the buffering view, and plays on", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page);
    await playPastFirstFrame(page);
    await lose(page);
    await expect(page.locator("#buffering")).toHaveClass(/\bon\b/);
    await expect.poll(() => seen.restreams.length, { timeout: 10_000 }).toBe(1);
    expect(seen.restreams[0].position_ms, "asked at the position the play was lost at").toBeGreaterThan(1_000);
    await expect.poll(() => opens(page).then((o: string[]) => o.length), { timeout: 10_000 }).toBe(2);
    expect(await opens(page), "the new ticket is the one opened").toEqual([expect.stringContaining("/hls/m1/0/"), expect.stringContaining("/hls/m1/1/")]);
    await expect(page.locator("#failed")).not.toHaveClass(/\bon\b/);
    await page.waitForTimeout(1_000);
    expect(seen.restreams, "once").toHaveLength(1);
    expect(seen.starts, "a restream is not a start").toHaveLength(1);
    expect(seen.stops, "the play goes on, so nothing stops it").toHaveLength(0);
  });

  test("a restream answered 500 three times then 200 is asked again at 2, 4 and 8 s and plays on", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { restreamStatuses: [500, 500, 500, 200] });
    await playPastFirstFrame(page);
    await lose(page);
    await advance(page, () => seen.restreams.length, 1, 2_000);
    await advance(page, () => seen.restreams.length, 2, 4_000);
    await advance(page, () => seen.restreams.length, 3, 8_000);
    await expect.poll(() => seen.restreams.length, { timeout: 10_000 }).toBe(4);
    await expect.poll(() => opens(page).then((o: string[]) => o.length), { timeout: 10_000 }).toBe(2);
    expect(await opens(page)).toEqual([expect.stringContaining("/hls/m1/0/"), expect.stringContaining("/hls/m1/4/")]);
    for (const r of seen.restreams) expect(r.position_ms, "every try is asked at the position the play was lost at").toBe(seen.restreams[0].position_ms);
    await expect(page.locator("#failed")).not.toHaveClass(/\bon\b/);
    expect(seen.stops).toHaveLength(0);
  });

  test("four failed restreams end on R237's copy with a stop at the position", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { restreamStatuses: [500] });
    await playPastFirstFrame(page);
    await lose(page);
    await advance(page, () => seen.restreams.length, 1, 2_000);
    await advance(page, () => seen.restreams.length, 2, 4_000);
    await advance(page, () => seen.restreams.length, 3, 8_000);
    await expect.poll(() => seen.restreams.length, { timeout: 10_000 }).toBe(4);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await expect(page.locator("#failed-t")).not.toHaveText("");
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.stops[0]).toMatchObject({ item_id: "m1" });
    expect(seen.stops[0].position_ms, "the stop carries the position").toBe(seen.restreams[0].position_ms);
    expect(seen.restreams, "and no fifth try").toHaveLength(4);
  });

  test("a new stream that errors again before its position moves ends the play", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page);
    await playPastFirstFrame(page);
    await lose(page);
    await page.evaluate(() => (window as any).__avplay.zeroAfterSeek(60_000));   // the second stream reads 0 after its seek to the position: it has not moved
    await expect.poll(() => opens(page).then((o: string[]) => o.length), { timeout: 10_000 }).toBe(2);
    await waitForAvplayCall(page, "seekTo");
    await lose(page);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.stops[0].position_ms, "stopped at the position it was asked for").toBe(seen.restreams[0].position_ms);
    expect(seen.restreams, "no second restream").toHaveLength(1);
  });

  test("a stream that is not ours ends on the error as before, now with its stop", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { encoder: "jellyfin" });
    await playPastFirstFrame(page);
    await lose(page);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.stops[0].position_ms).toBeGreaterThan(1_000);
    expect(seen.restreams, "Jellyfin's stream is not asked for again").toHaveLength(0);
  });

  // DEB-9201 (FR-3, FR-4, FR-5) — the final report says how the item ended; a player error says which one.
  const finals = (seen: Seen) => seen.qoe.filter((q) => q.ended_by != null);

  test("DEB-9201: an error after the first frame of a direct play posts ended_by error with its code, then the stop", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { directPlay: true, encoder: "direct" });
    await playPastFirstFrame(page);
    await page.evaluate(() => (window as any).__avplay.error("PLAYER_ERROR_NOT_SUPPORTED_FILE"));
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0]).toMatchObject({ item_id: "m1", ended_by: "error", play_error: "PLAYER_ERROR_NOT_SUPPORTED_FILE", play_error_recovery_tried: false });
    expect(finals(seen)[0].play_error_position_ms).toBeGreaterThan(0);
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.order.lastIndexOf("qoe"), "the report goes before the stop").toBeLessThan(seen.order.indexOf("stop"));
  });

  test("DEB-9201: an error report answered 500 is posted again", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { directPlay: true, encoder: "direct", qoeStatuses: [500, 204] });
    await playPastFirstFrame(page);
    await page.evaluate(() => (window as any).__avplay.error("PLAYER_ERROR_NOT_SUPPORTED_FILE"));
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    await page.clock.runFor(1_000);
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(2);
    expect(finals(seen)[1]).toMatchObject({ ended_by: "error", play_error: "PLAYER_ERROR_NOT_SUPPORTED_FILE" });
  });

  test("DEB-9201: four failed restreams end with play_error_recovery_tried true", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { restreamStatuses: [500] });
    await playPastFirstFrame(page);
    await lose(page);
    await advance(page, () => seen.restreams.length, 1, 2_000);
    await advance(page, () => seen.restreams.length, 2, 4_000);
    await advance(page, () => seen.restreams.length, 3, 8_000);
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0]).toMatchObject({ ended_by: "error", play_error: "PLAYER_ERROR_CONNECTION_FAILED", play_error_recovery_tried: true });
  });

  test("DEB-9201: an error detail that carries a URL and no code posts unknown", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { directPlay: true, encoder: "direct" });
    await playPastFirstFrame(page);
    await page.evaluate(() => (window as any).__avplay.error("failed to read http://app:9505/Videos/abc/stream.mkv?x=1"));
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0]).toMatchObject({ ended_by: "error", play_error: "unknown" });
    expect(JSON.stringify(seen.qoe), "nothing of the message reaches the wire").not.toContain("stream.mkv");
  });

  test("DEB-9201: Back posts viewer with no play_error, and the stream's end posts end", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page);
    await playPastFirstFrame(page);
    for (let i = 0; i < 3 && !(await page.locator("#idle").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0].ended_by).toBe("viewer");
    expect(finals(seen)[0].play_error ?? null).toBeNull();
    await page.keyboard.press("Enter");
    await page.keyboard.press("Enter");
    await waitForAvplayCall(page, "play");
    await expect.poll(() => page.evaluate(() => (window as any).webapis.avplay.getCurrentTime()), { timeout: 10_000 }).toBeGreaterThan(1_000);
    await page.evaluate(() => (window as any).__avplay.complete());
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(2);
    expect(finals(seen)[1].ended_by).toBe("end");
  });

  test("DEB-9201: hiding the app posts hidden", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page);
    await playPastFirstFrame(page);
    await page.evaluate(() => { Object.defineProperty(document, "hidden", { configurable: true, get: () => true }); document.dispatchEvent(new Event("visibilitychange")); });
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0].ended_by).toBe("hidden");
  });

  // DEB-10001 (DEB-9201 FR-4, amended) — a play that dies while its stream is being opened again: FR-32's freeze asks for the stream, and
  // the play ends before the new stream has shown a picture.
  /** Holds the picture until FR-32 asks for the stream again (1 s to call it a freeze, 5 s more to ask), and returns once the answer is opening. */
  async function freezeUntilReopened(page: Page, seen: Seen) {
    await page.evaluate(() => (window as any).__avplay.hold());
    await expect.poll(() => seen.restreams.length, { timeout: 15_000 }).toBeGreaterThanOrEqual(1);   // a reopen that fails is asked for again at once
    expect(seen.restreams[0].position_ms, "asked at the position the picture froze at").toBeGreaterThan(1_000);
    await expect.poll(() => opens(page).then((o: string[]) => o.length), { timeout: 10_000 }).toBeGreaterThanOrEqual(2);
  }
  /** The reopened stream says PLAYING, shows no picture and reads 40 ms (the fake's `stuckOpens`). */
  async function stuckStreamPlaying(page: Page) {
    const calls = await avplayCalls(page);
    await waitForAvplayCall(page, "play", calls.map((c) => c[0]).lastIndexOf("open"));
    expect(await page.evaluate(() => (window as any).webapis.avplay.getCurrentTime()), "AVPlay's own position is the new stream's first 40 ms").toBe(40);
  }

  test("DEB-10001: a reopened stream that fails to prepare twice ends with play_error_recovery_tried true, at the position it was asked for", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page);
    await playPastFirstFrame(page);
    await page.evaluate(() => { const av = (window as any).__avplay; av.failPrepareTimes = 2; av.failPrepareTimesWith = "PLAYER_ERROR_CONNECTION_FAILED"; });
    await freezeUntilReopened(page, seen);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    expect(seen.restreams, "FR-32's ask, then FR-44's second one").toHaveLength(2);
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0]).toMatchObject({ ended_by: "error", play_error: "PLAYER_ERROR_CONNECTION_FAILED", play_error_recovery_tried: true, play_error_position_ms: seen.restreams[0].position_ms });
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.stops[0].position_ms, "the stop carries the position").toBe(seen.restreams[0].position_ms);
    expect(seen.starts, "none of it is a start").toHaveLength(1);
  });

  test("DEB-10001: a direct play whose reopened stream dies before its picture reports the position it was asked for, then stops there", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { directPlay: true, encoder: "direct" });
    await playPastFirstFrame(page);
    await page.evaluate(() => { (window as any).__avplay.stuckOpens = 1; });
    await freezeUntilReopened(page, seen);
    await stuckStreamPlaying(page);
    await lose(page);
    await expect(page.locator("#failed")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await expect.poll(() => finals(seen).length, { timeout: 10_000 }).toBe(1);
    expect(finals(seen)[0]).toMatchObject({ ended_by: "error", play_error: "PLAYER_ERROR_CONNECTION_FAILED", play_error_recovery_tried: false, play_error_position_ms: seen.restreams[0].position_ms });
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.stops[0].position_ms, "stopped where it froze, not at the new stream's 40 ms").toBe(seen.restreams[0].position_ms);
    expect(seen.order.lastIndexOf("qoe"), "the report goes before the stop").toBeLessThan(seen.order.indexOf("stop"));
    expect(seen.starts, "an error after the play's first picture is not a failed start").toHaveLength(1);
    expect(seen.restreams, "a direct play is not asked for again").toHaveLength(1);
  });

  test("DEB-10001: on our encoder the same error is FR-63's — asked again at the position, never a second start", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page);
    await playPastFirstFrame(page);
    await page.evaluate(() => { (window as any).__avplay.stuckOpens = 1; });
    await freezeUntilReopened(page, seen);
    await stuckStreamPlaying(page);
    await lose(page);
    await expect.poll(() => seen.restreams.length, { timeout: 10_000 }).toBe(2);
    expect(seen.restreams[1].position_ms, "asked again where it froze").toBe(seen.restreams[0].position_ms);
    await expect.poll(() => opens(page).then((o: string[]) => o.length), { timeout: 10_000 }).toBe(3);
    await expect.poll(() => page.evaluate(() => (window as any).webapis.avplay.getCurrentTime()), { timeout: 10_000 }).toBeGreaterThan(seen.restreams[0].position_ms);
    await expect(page.locator("#failed")).not.toHaveClass(/\bon\b/);
    expect(seen.starts, "FR-33's second start is for a start that showed no picture").toHaveLength(1);
    expect(finals(seen), "the play goes on, so nothing ended").toHaveLength(0);
    expect(seen.stops).toHaveLength(0);
  });

  test("DEB-10001: while the reopened stream has shown no picture, progress and Back's stop carry the position it was asked for", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { directPlay: true, encoder: "direct" });
    await playPastFirstFrame(page);
    await page.evaluate(() => { (window as any).__avplay.stuckOpens = 1; });
    await freezeUntilReopened(page, seen);
    await stuckStreamPlaying(page);
    const before = seen.progress.length;
    await page.clock.runFor(11_000);   // past the 10 s progress tick
    await expect.poll(() => seen.progress.length, { timeout: 10_000 }).toBeGreaterThan(before);
    for (const p of seen.progress.slice(before)) expect(p.position_ms, "progress is where it froze").toBe(seen.restreams[0].position_ms);
    for (let i = 0; i < 3 && !(await page.locator("#idle").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");   // the first Back may only hide the controls
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(1);
    expect(seen.stops[0].position_ms, "Back stops where it froze").toBe(seen.restreams[0].position_ms);
    await expect.poll(() => finals(seen).map((q) => q.ended_by), { timeout: 10_000 }).toEqual(["viewer"]);
  });

  test("DEB-10015: an audio change made while the reopened stream has shown no picture asks at the position it was asked for, not at 0", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { twoAudio: true });
    await playPastFirstFrame(page);
    await page.evaluate(() => { (window as any).__avplay.stuckOpens = 1; });
    await freezeUntilReopened(page, seen);
    await stuckStreamPlaying(page);
    await openPickerFromChrome(page);
    await expect(page.locator("#picker")).toHaveClass(/\bon\b/);
    await page.keyboard.press("ArrowDown");   // Dansk
    await page.keyboard.press("Enter");
    await expect.poll(() => seen.restreams.length, { timeout: 10_000 }).toBe(2);
    expect(seen.restreams[1].audio_stream_index, "the pick").toBe(2);
    expect(seen.restreams[1].position_ms, "asked where the picture froze, not at the new stream's 40 ms").toBe(seen.restreams[0].position_ms);
  });

  test("a stop answered 500 twice is sent a third time, 1 s then 2 s apart, with the same position", async ({ page }) => {
    test.setTimeout(60_000);
    const seen = await boot(page, { stopStatuses: [500, 500, 204] });
    await playPastFirstFrame(page);
    for (let i = 0; i < 3 && !(await page.locator("#idle").evaluate((e) => e.classList.contains("on"))); i++) await page.keyboard.press("Escape");   // the first Back may only hide the controls
    await expect(page.locator("#idle")).toHaveClass(/\bon\b/, { timeout: 10_000 });
    await advance(page, () => seen.stops.length, 1, 1_000);
    await advance(page, () => seen.stops.length, 2, 2_000);
    await expect.poll(() => seen.stops.length, { timeout: 10_000 }).toBe(3);
    await page.clock.runFor(10_000);
    await page.waitForTimeout(300);
    expect(seen.stops, "answered the third time, so no fourth").toHaveLength(3);
    expect(new Set(seen.stops.map((s) => s.position_ms)).size, "the same position each time").toBe(1);
    expect(seen.stops[0].position_ms).toBeGreaterThan(1_000);
  });
});

async function bootAndSignIn(page: Page, request: APIRequestContext, phoneDevice = "e2e-player-phone-r264"): Promise<{ phoneToken: string; screenId: string }> {
  await ownSignInBucket(page);
  await page.goto(SCREEN_URL, { waitUntil: "domcontentloaded", timeout: 10_000 });
  await page.locator("#setupHost").fill(process.env.APP_URL_FROM_SCREEN ?? "http://app:9505");
  await page.locator("#setupConnect").click();
  await expect(page.locator("#signin")).toHaveClass(/\bon\b/, { timeout: 15_000 });
  const codeLocator = page.locator("#signin-code");
  await expect(codeLocator).not.toHaveText("", { timeout: 10_000 });
  const code = (await codeLocator.textContent())?.replace(/\s/g, "");

  const login = await request.post("/api/tv/login", {
    data: { username: JF_USER, password: JF_PASS, device_id: phoneDevice, device_name: "E2E Player Phone" },
    headers: R252,
  });
  expect(login.status(), await login.text()).toBe(200);
  const phoneToken = (await login.json()).device_token as string;
  const auth = { authorization: `Bearer ${phoneToken}` };
  const screenIds = async (): Promise<string[]> =>
    ((await (await request.get("/api/remote/devices", { headers: auth })).json()) as any[]).filter((d) => d.kind === "tv" && d.platform === "tizen").map((d) => d.device_id);
  const before = new Set(await screenIds());

  const pair = await request.post("/api/tv/signin/approve", { headers: auth, data: { code } });
  expect(pair.status(), await pair.text()).toBe(204);

  let screenId = "";
  await expect
    .poll(async () => {
      const devices = (await (await request.get("/api/remote/devices", { headers: auth })).json()) as any[];
      const mine = devices.find((d) => d.kind === "tv" && d.platform === "tizen" && !before.has(d.device_id) && d.online === true);
      screenId = mine?.device_id ?? "";
      return screenId !== "";
    }, { timeout: 15_000 })
    .toBe(true);
  return { phoneToken, screenId };
}
