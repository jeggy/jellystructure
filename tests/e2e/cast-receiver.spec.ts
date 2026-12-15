import { test, expect } from "@playwright/test";
import { openReceiver, castSent } from "./helpers/cast-receiver";
import { scannedItemId } from "./helpers/screen-cast";

// R297 + R299 — the Chromecast receiver, driven through the REAL ravilo-cast.js bundle with a fake CAF
// (helpers/cast-receiver.ts). Two things went wrong on real TVs on 2026-09-24 and both are pinned here:
//   R297: the receiver declared AC-3/E-AC-3 it could not play, the backend's transcoding profile
//         repeated the claim, Jellyfin copied AC-3 through, and every cast died two seconds in.
//   R299: a load that failed was reported to the phone as "ended", which the phone showed as
//         "Lost contact… it may still be playing" — with the receiver reachable and idle.
const APP_URL = process.env.APP_URL ?? "http://localhost:9505";
const JF_URL = process.env.JELLYFIN_URL ?? "http://localhost:8096";
const JF_USER = process.env.JELLYFIN_USER ?? "admin";
const JF_PASS = process.env.JELLYFIN_PASS ?? "password";
const R252 = { "x-ravilo-platform": "phone", "x-ravilo-version": "9.99" };

test.describe("Chromecast receiver (R297, R299)", () => {
  test("declares only the audio the device can play, and a failed load is said once and honestly", async ({ page, request }) => {
    test.setTimeout(120_000);
    const pageErrors: string[] = [];

    // ── A fake phone: signs in, and mints the hand-off code the receiver enrols with (218 FR-218-9). ──
    const login = await request.post("/api/tv/login", {
      data: { username: JF_USER, password: JF_PASS, device_id: "e2e-cast-phone-r297", device_name: "E2E Cast Phone" }, headers: R252,
    });
    expect(login.status(), await login.text()).toBe(200);
    const phoneToken = (await login.json()).device_token as string;
    const handoff = await request.post("/api/tv/cast/handoff", { headers: { authorization: `Bearer ${phoneToken}`, ...R252 } });
    expect(handoff.status(), await handoff.text()).toBe(200);
    const code = (await handoff.json()).code as string;
    const itemId = await scannedItemId(request, phoneToken, "Sintel", { username: JF_USER, password: JF_PASS });

    // ── The receiver boots and, on LOAD, enrols, probes the device and negotiates with the real backend. ──
    await openReceiver(page, APP_URL);
    const statsBefore = await (await request.get(`${JF_URL}/__mock/stats`)).json();
    const load = await page.evaluate(
      (d) => (window as any).__castLoad(d),
      { server_url: APP_URL, code, item_id: itemId, title: "Sintel", kicker: "Short film", art_url: "/api/tv/image/e2e-still", device_name: "E2E Chromecast", lang: "en", sub_size: "M" },
    );
    expect(load, "the interceptor should hand CAF a request with a stream").not.toBeNull();
    expect(load.contentId).toBeTruthy();

    // DEB-8625 (DEB-8622 FR-1, FR-3, FR-4) — the card the receiver reports: a typed movie, its two lines and an absolute picture.
    expect(load.metadata.metadataType).toBe(1);
    expect(load.metadata.title).toBe("Sintel");
    expect(load.metadata.subtitle).toBe("Short film");
    expect(load.metadata.images.map((i: { url: string }) => i.url)).toEqual([`${APP_URL.replace(/\/$/, "")}/api/tv/image/e2e-still`]);

    // R297 FR-R297-1 — audio is probed like video, and the answer decides what is declared.
    const probes = await page.evaluate(() => (window as any).__castCanDisplay as string[][]);
    expect(probes.some(([m, c]) => m === "audio/mp4" && c === "ac-3")).toBe(true);
    expect(probes.some(([m, c]) => m === "audio/mp4" && c === "ec-3")).toBe(true);
    expect(probes.some(([m, c]) => m === "audio/mp4" && c === "opus")).toBe(true);

    // R297 FR-R297-4 — the backend's transcoding profile carries only audio the client declared. The
    // mock Jellyfin records the DeviceProfile the backend negotiated with.
    const negotiated = await (await request.get(`${JF_URL}/__mock/last-playback-info`)).json();
    expect(negotiated.itemId).toBe(itemId);
    const profile = negotiated.body.DeviceProfile;
    expect(profile, "the backend must send a DeviceProfile").toBeTruthy();
    expect(profile.DirectPlayProfiles, "an HLS-only receiver gets no direct-play profile (R245 amendment)").toEqual([]);
    const audio = String(profile.TranscodingProfiles[0].AudioCodec).split(",");
    expect(audio).toContain("aac");
    expect(audio).not.toContain("ac3");
    expect(audio).not.toContain("eac3");

    // The receiver told the phone it has media (a "status" message), nothing else so far.
    await expect.poll(async () => (await castSent(page)).map((m) => m.type)).toContain("status");
    expect((await castSent(page)).map((m) => m.type)).not.toContain("failed");

    // ── R299 FR-R299-1 — a load error is reported as "failed", once, and the receiver goes idle. ──
    // CAF reports a failed load on ERROR (player still IDLE) and again on MEDIA_FINISHED(ERROR).
    await page.evaluate(() => { (window as any).__castState = "IDLE"; (window as any).__castFire("ERROR", { detailedErrorCode: 905, reason: "e2e" }); });
    await expect.poll(async () => (await castSent(page)).filter((m) => m.type === "failed").length, { timeout: 10_000 }).toBe(1);
    await page.evaluate(() => (window as any).__castFire("MEDIA_FINISHED", { endedReason: "ERROR" }));
    await page.waitForTimeout(500); // bounded: a second report would arrive within a tick of the event
    const afterFailure = (await castSent(page)).map((m) => m.type);
    expect(afterFailure.filter((t) => t === "failed")).toHaveLength(1);
    expect(afterFailure).not.toContain("ended");
    const failedMsg = (await castSent(page)).find((m) => m.type === "failed");
    expect(failedMsg.item_id).toBe(itemId);
    expect(failedMsg.title).toBe("Sintel");
    await expect(page.locator("#idle")).toHaveClass(/\bon\b/);
    // …and the backend was told to stop the session exactly once (phase 180 teardown).
    await expect.poll(async () => (await (await request.get(`${JF_URL}/__mock/stats`)).json()).stopped - statsBefore.stopped, { timeout: 10_000 }).toBe(1);

    // ── A real end is still an end: a second load, then MEDIA_FINISHED(END_OF_STREAM) → "ended". ──
    const handoff2 = await request.post("/api/tv/cast/handoff", { headers: { authorization: `Bearer ${phoneToken}`, ...R252 } });
    const load2 = await page.evaluate(
      (d) => (window as any).__castLoad(d),
      { server_url: APP_URL, code: (await handoff2.json()).code, item_id: itemId, title: "Sintel", device_name: "E2E Chromecast", lang: "en", sub_size: "M" },
    );
    expect(load2).not.toBeNull();
    await page.evaluate(() => { (window as any).__castState = "PLAYING"; (window as any).__castFire("MEDIA_FINISHED", { endedReason: "END_OF_STREAM" }); });
    await expect.poll(async () => (await castSent(page)).filter((m) => m.type === "ended").length, { timeout: 10_000 }).toBe(1);
    expect((await castSent(page)).filter((m) => m.type === "failed")).toHaveLength(1);

    expect(pageErrors).toEqual([]);
  });

  // 289 — a LOAD over something that is playing. CAF ends the item before with MEDIA_FINISHED(INTERRUPTED), and it
  // does so after the receiver has taken the new item as its own: on a real speaker (2026-09-30) the receiver then
  // stopped the NEW item on the server, said "failed" and went idle — Next, an album over an album and a film's
  // track change all ended in silence.
  test("a load that replaces what is playing is neither an end nor a failure (289)", async ({ page, request }) => {
    test.setTimeout(120_000);
    const pageErrors: string[] = [];
    const login = await request.post("/api/tv/login", {
      data: { username: JF_USER, password: JF_PASS, device_id: "e2e-cast-phone-289", device_name: "E2E Cast Phone 289" }, headers: R252,
    });
    expect(login.status(), await login.text()).toBe(200);
    const phoneToken = (await login.json()).device_token as string;
    const code = async () => (await (await request.post("/api/tv/cast/handoff", { headers: { authorization: `Bearer ${phoneToken}`, ...R252 } })).json()).code as string;
    const itemId = await scannedItemId(request, phoneToken, "Sintel", { username: JF_USER, password: JF_PASS });
    const data = async () => ({ server_url: APP_URL, code: await code(), item_id: itemId, title: "Sintel", device_name: "E2E Chromecast 289", lang: "en", sub_size: "M" });

    await openReceiver(page, APP_URL);
    expect(await page.evaluate((d) => (window as any).__castLoad(d), await data())).not.toBeNull();
    await page.evaluate(() => { (window as any).__castState = "PLAYING"; });
    const statsBefore = await (await request.get(`${JF_URL}/__mock/stats`)).json();

    // The second LOAD, with the framework's INTERRUPTED both while the load is being prepared and once it is handed over.
    const second = await page.evaluate(async (d) => {
      const w = window as any;
      const pending = w.__castLoad(d);
      w.__castFire("MEDIA_FINISHED", { endedReason: "INTERRUPTED" });
      await new Promise((r) => setTimeout(r, 0));
      w.__castFire("MEDIA_FINISHED", { endedReason: "INTERRUPTED" });
      const r = await pending;
      w.__castFire("MEDIA_FINISHED", { endedReason: "INTERRUPTED" });
      return r;
    }, await data());
    expect(second, "the new item is handed to the player").not.toBeNull();
    expect(second.contentId).toBeTruthy();
    await page.waitForTimeout(1_000); // bounded: a "failed" or a second stop would follow the event within a tick
    const types = (await castSent(page)).map((m) => m.type);
    expect(types).not.toContain("failed");
    expect(types).not.toContain("ended");
    await expect(page.locator("#idle")).not.toHaveClass(/\bon\b/);
    // The item before was stopped once, under its own session; the new one was not stopped at all.
    expect((await (await request.get(`${JF_URL}/__mock/stats`)).json()).stopped - statsBefore.stopped).toBe(1);

    // The new item is alive: its own end is still an end.
    await page.evaluate(() => (window as any).__castFire("MEDIA_FINISHED", { endedReason: "END_OF_STREAM" }));
    await expect.poll(async () => (await castSent(page)).filter((m) => m.type === "ended").length, { timeout: 10_000 }).toBe(1);
    expect((await castSent(page)).filter((m) => m.type === "failed")).toHaveLength(0);
    expect(pageErrors).toEqual([]);
  });

  // 289 (FR-289-5) — a speaker has no display, and the receiver used to empty the whole page there. That took the
  // framework's own <cast-media-player> with it: on a real speaker every load after the first failed with 905, and
  // every converted song with Shaka's "Cannot read property 'insertRule' of null".
  test("on a speaker the receiver removes its own screens and leaves the framework's player (289)", async ({ page }) => {
    await openReceiver(page, APP_URL, { headless: true });
    await expect(page.locator("cast-media-player")).toHaveCount(1);
    await expect(page.locator("#idle")).toHaveCount(1);   // nothing is removed before the first LOAD asks what the device is
    // What the device is gets asked at the top of the LOAD, before any request: a server nothing answers on is enough
    // (and keeps this test out of the sign-in limiter's count).
    const load = await page.evaluate((d) => (window as any).__castLoad(d), { server_url: "http://127.0.0.1:9", code: "000000", item_id: "none", title: "—", device_name: "E2E Speaker", lang: "en", sub_size: "M" });
    expect(load, "no server, no stream").toBeNull();
    await expect(page.locator("cast-media-player")).toHaveCount(1);
    await expect(page.locator("body > section, body > div")).toHaveCount(0);
    // The log channel says what was loaded, apart from the messages a phone builds its state from.
    const notes = await page.evaluate(() => ((window as any).__castNotes as any[]).map((n) => String(n.note)));
    expect(notes.some((n) => n.startsWith("load none"))).toBe(true);
    expect((await castSent(page)).map((m) => m.type)).toEqual(["noserver"]);
  });

  // DEB-4994 (R285 FR-R285-4 b′) — the receiver keeps the active text subtitle itself. Its fake CAF reports no active track
  // at all (`getActiveIds()` is `[]` throughout, as it is when CAF drops a track it could not load), and a pick still
  // reaches the layer by every path: the LOAD's default, a phone's EDIT_TRACKS_INFO, our `subtitle` command, and — the one
  // thing that does come from CAF — the platform's own caption control.
  test("the receiver draws the text subtitle it was given, picked and cleared without CAF reporting any (DEB-4994)", async ({ page, request }) => {
    test.setTimeout(120_000);
    const pageErrors: string[] = [];
    const login = await request.post("/api/tv/login", {
      data: { username: JF_USER, password: JF_PASS, device_id: "e2e-cast-phone-4994", device_name: "E2E Cast Phone 4994" }, headers: R252,
    });
    expect(login.status(), await login.text()).toBe(200);
    const phoneToken = (await login.json()).device_token as string;
    const handoff = await request.post("/api/tv/cast/handoff", { headers: { authorization: `Bearer ${phoneToken}`, ...R252 } });
    const code = (await handoff.json()).code as string;
    const itemId = await scannedItemId(request, phoneToken, "Sintel", { username: JF_USER, password: JF_PASS });

    // The ticket the backend hands the receiver gets two text tracks (the first the default), each a path on this server
    // that needs the device token — the shape DEB-2205 gave an embedded track. Everything else in it is the real ticket.
    const files: Record<string, string> = {
      "/api/tv/subtitles/e2e4994/0.vtt": "WEBVTT\n\n1\n00:00:01.000 --> 00:00:50.000\nFirst track line\n",
      "/api/tv/subtitles/e2e4994/1.vtt": "WEBVTT\n\n1\n00:00:01.000 --> 00:00:50.000\nSecond track line\n",
    };
    const asked: Array<{ path: string; authorization: string | undefined }> = [];
    await page.route("**/api/tv/playback/start", async (route) => {
      const real = await route.fetch();
      const ticket = await real.json();
      ticket.burned_subtitle_index = null;
      ticket.subtitles = [
        { index: 3, language: "eng", label: "English", is_default: true, url: "/api/tv/subtitles/e2e4994/0.vtt", delivery_method: "external" },
        { index: 4, language: "dan", label: "Dansk", is_default: false, url: "/api/tv/subtitles/e2e4994/1.vtt", delivery_method: "external" },
      ];
      await route.fulfill({ response: real, json: ticket });
    });
    await page.route("**/api/tv/subtitles/e2e4994/*.vtt", async (route) => {
      const path = new URL(route.request().url()).pathname;
      asked.push({ path, authorization: route.request().headers()["authorization"] });
      await route.fulfill({ status: 200, contentType: "text/vtt", body: files[path] ?? "WEBVTT\n\n" });
    });

    await openReceiver(page, APP_URL);
    const load = await page.evaluate(
      (d) => (window as any).__castLoad(d),
      { server_url: APP_URL, code, item_id: itemId, title: "Sintel", device_name: "E2E Chromecast", lang: "en", sub_size: "M" },
    );
    expect(load, "the interceptor should hand CAF a request with a stream").not.toBeNull();
    const cue = page.locator("#subtitle");
    const clock = (sec: number) => page.evaluate((s) => { (window as any).__castTime = s; }, sec);
    const edit = (ids: number[] | undefined) => page.evaluate((a) => (window as any).__castEdit(a === undefined ? { type: "EDIT_TRACKS_INFO" } : { type: "EDIT_TRACKS_INFO", activeTrackIds: a }), ids);
    const command = (index: number) => page.evaluate((i) => (window as any).__castCommand({ type: "subtitle", index: i }), index);
    const cueElements = () => page.locator("#subtitle").count();

    // The LOAD's shown track is drawn at its cue's time — and not before it.
    await clock(0);
    await expect(cue).toHaveText("");
    await clock(2);
    await expect(cue).toHaveText("First track line", { timeout: 10_000 });
    await expect(cue).toHaveClass(/\bon\b/);
    // …fetched by the receiver with the device token, once (CAF is handed an empty file, never this URL).
    expect(asked.map((a) => a.path)).toEqual(["/api/tv/subtitles/e2e4994/0.vtt"]);
    expect(asked[0].authorization).toMatch(/^Bearer \S+/);

    // A phone's EDIT_TRACKS_INFO: [101] → track 1, [] → off, [100] → track 0 again; each is handed back to CAF as it came.
    expect(await edit([101])).toBe("same");
    await expect(cue).toHaveText("Second track line", { timeout: 10_000 });
    expect(await edit([])).toBe("same");
    await expect(cue).toHaveText("");
    await expect(cue).not.toHaveClass(/\bon\b/);
    expect(await edit([100])).toBe("same");
    await expect(cue).toHaveText("First track line");
    // A style or language-only edit has no activeTrackIds and leaves the pick as it is.
    expect(await edit(undefined)).toBe("same");
    await page.waitForTimeout(800); // bounded: a clear would land within a tick or two
    await expect(cue).toHaveText("First track line");

    // Our own `subtitle` command: a text index, then Off.
    await command(1);
    await expect(cue).toHaveText("Second track line");
    await command(-1);
    await expect(cue).toHaveText("");
    await command(0);
    await expect(cue).toHaveText("First track line");

    // CAF's report stays empty all through: the receiver asked it for each pick, and none was needed for the layer.
    expect(await page.evaluate(() => (window as any).__castActive)).toEqual([]);
    expect(await page.evaluate(() => (window as any).__castSetActive)).toEqual([[101], [], [100]]);

    // The platform's caption control: CAF's report turning to [101] on its own switches the layer…
    await page.evaluate(() => { (window as any).__castActive = [101]; });
    await expect(cue).toHaveText("Second track line", { timeout: 10_000 });
    // …and its report going empty again clears nothing the receiver holds.
    await page.evaluate(() => { (window as any).__castActive = []; });
    await page.waitForTimeout(800);
    await expect(cue).toHaveText("Second track line");

    // One cue element at a time, and the clock past the cue's end draws nothing.
    expect(await cueElements()).toBe(1);
    await clock(60);
    await expect(cue).toHaveText("");

    // The play ends as a real one does, so its session is not left counting against the receivers' ceiling (`max_sessions`)
    // for the next spec: the layer clears with it, and the backend is told to stop.
    const stoppedBefore = (await (await request.get(`${JF_URL}/__mock/stats`)).json()).stopped as number;
    await page.evaluate(() => { (window as any).__castState = "PLAYING"; (window as any).__castFire("MEDIA_FINISHED", { endedReason: "END_OF_STREAM" }); });
    await expect.poll(async () => (await castSent(page)).filter((m) => m.type === "ended").length, { timeout: 10_000 }).toBe(1);
    await expect.poll(async () => (await (await request.get(`${JF_URL}/__mock/stats`)).json()).stopped - stoppedBefore, { timeout: 10_000 }).toBe(1);
    expect(pageErrors).toEqual([]);
  });
});

// DEB-5843 (FR-1, FR-4, FR-6, FR-7) — "Are you still watching?" on the Chromecast receiver. Ten unattended auto-advances and 90 minutes
// since the last sender command or PLAY / PAUSE / SEEK; the clock is Playwright's, so the 90 and the 30 minutes are jumped. The backend is
// answered by the test (no scan, no Jellyfin): this proves what the receiver decides, draws and sends, not what a Chromecast's CAF does.
test.describe("DEB-5843 FR-6 — Are you still watching? on the Chromecast receiver", () => {
  const MIN = 60_000;
  const STILL_WATCHING_EPISODES = 10;   // mirrors shared/.../StillWatching.kt
  const API = APP_URL;
  const episodes = Array.from({ length: STILL_WATCHING_EPISODES + 2 }, (_, i) => ({ id: `ep-${i + 1}`, title: `Reel ${i + 1}`, kicker: `S1 · E${i + 1}`, credits_start_ms: 80_000 }));

  async function openSeries(page: import("@playwright/test").Page, viewerCount?: number) {
    await page.clock.install();
    const json = (route: any, body: object) => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
    await page.route(`${API}/api/**`, async (route) => {
      const path = new URL(route.request().url()).pathname;
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204 });
      if (path === "/api/tv/cast/redeem") {
        return json(route, { device_token: "t", session: { device_id: "d", user_id: "u", display_name: "Viewer", is_admin: false } });
      }
      if (path === "/api/tv/config") return json(route, viewerCount === undefined ? { autoplay_next: true, skip_secs: 6 } : { autoplay_next: true, skip_secs: 6, still_watching_episodes: viewerCount });
      if (path === "/api/tv/playback/start") {
        const body = JSON.parse(route.request().postData() ?? "{}");
        return json(route, {
          jellyfin_base_url: API, access_token: "", item_id: body.item_id, container: "ts", direct_play: false,
          hls_url: `${API}/hls/${body.item_id}/master.m3u8`, start_position_ms: 0, expires_at: 9_999_999_999,
        });
      }
      return route.fulfill({ status: 204 });
    });
    await openReceiver(page, API);
    await page.evaluate(() => { (window as any).__castDuration = 120; });
  }
  const load = (page: any, data: object) => page.evaluate((d: object) => (window as any).__castLoad(d), data);
  const first = (page: any, eps: object[] = episodes) => load(page, { server_url: API, code: "abc123", item_id: "ep-1", title: "Reel 1", device_name: "E2E", lang: "en", sub_size: "M", episodes: eps, current_index: 0 });
  const timeAt = (page: any, sec: number) => page.evaluate((s: number) => { (window as any).__castTime = s; (window as any).__castFire("TIME_UPDATE", { currentMediaTime: s }); }, sec);
  const loads = (page: any): Promise<any[]> => page.evaluate(() => (window as any).__castLoads);
  const calls = (page: any): Promise<string[]> => page.evaluate(() => (window as any).__castPlayerCalls);
  const sentOf = async (page: any, type: string) => (await castSent(page)).filter((m) => m.type === type);

  /** The receiver's own next load, handed back through the interceptor as CAF would. */
  async function followLoad(page: any, n: number) {
    await expect.poll(async () => (await loads(page)).length).toBe(n);
    const req = (await loads(page))[n - 1];
    await load(page, req.customData);
  }

  /** Episode 1 from a sender, then episodes 2 to 10 by the countdown, standing at episode 10's card with [quietMinutes] gone since.
   *  [viewerCount] is the caster's `still_watching_episodes` (DEB-8666): the card stood at is episode [viewerCount] (0 stands at 10,
   *  where the rule would have asked); left out, the config carries none and the built-in 10 holds. */
  async function toTenthCard(page: any, quietMinutes: number, eps: object[] = episodes, lastAtSec = 81, quietBefore = false, viewerCount?: number) {
    await openSeries(page, viewerCount);
    expect(await first(page, eps)).not.toBeNull();
    for (let n = 1; n < (viewerCount ? viewerCount : STILL_WATCHING_EPISODES); n++) {
      await timeAt(page, 81);
      await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
      await page.clock.runFor(8_000);   // skip_secs 6, then the tick
      await followLoad(page, n);
    }
    if (quietBefore) await page.clock.fastForward(quietMinutes * MIN);   // DEB-8650 — the ask is already due when the card comes up
    await timeAt(page, lastAtSec);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    if (!quietBefore) await page.clock.fastForward(quietMinutes * MIN);
  }

  // DEB-8650 — the tenth episode has no credits marker: its card comes 1 s before the end and the countdown runs on past it.
  const noMarkerTenth = episodes.map((e, i) => (i === STILL_WATCHING_EPISODES - 1 ? { id: e.id, title: e.title, kicker: e.kicker } : e));
  const stopsPosted = (page: any, into: { item_id: string; position_ms: number }[]) =>
    page.on("request", (r: any) => { if (new URL(r.url()).pathname === "/api/tv/playback/stop") into.push(JSON.parse(r.postData() ?? "{}")); });

  test("episodes 2 to 10 start by themselves and, 90 minutes on, the 11th asks: paused, no buttons, nothing advances, the senders are told", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91);
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    await expect(page.locator("#nu-c")).toHaveText("Press play to keep watching");
    await expect(page.locator("#nu-t")).toHaveText(`Reel ${STILL_WATCHING_EPISODES + 1}`);
    await expect(page.locator("#nextup")).toHaveClass(/\bon\b/);
    expect(await calls(page)).toContain("pause");
    expect((await loads(page)).length, "the 11th episode did not load").toBe(STILL_WATCHING_EPISODES - 1);
    const status = (await sentOf(page, "status")).at(-1);
    expect(status.still_watching, "the status says the ask is up").toBe(true);
    expect(status.nextup_secs ?? null, "and carries no countdown").toBeNull();
    await page.clock.runFor(60_000);
    expect((await loads(page)).length, "and it waits").toBe(STILL_WATCHING_EPISODES - 1);
  });

  // DEB-8670 (DEB-8666 FR-4) — the caster's own count, from the config its device token loaded, decides the ask and the hold.
  test("DEB-8666 — the caster's count 0: 90 quiet minutes and the 11th still loads by itself, no ask", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91, episodes, 81, false, 0);
    await page.clock.runFor(8_000);
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
    await expect(page.locator("#nu-k")).not.toHaveText("Are you still watching?");
    expect(await calls(page), "nothing is paused").not.toContain("pause");
  });

  test("DEB-8666 — the caster's count 0, no credits marker: no episode is held short of its end", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91, noMarkerTenth, 119, true, 0);
    expect(await calls(page), "not held, though 90 quiet minutes have gone").not.toContain("pause");
    await page.clock.runFor(8_000);
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
    await expect(page.locator("#nu-k")).not.toHaveText("Are you still watching?");
  });

  test("DEB-8666 — the caster's count 3: episodes 2 and 3 load by themselves and, 90 minutes on, the 4th asks", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91, episodes, 81, false, 3);
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    expect(await calls(page)).toContain("pause");
    expect((await loads(page)).length, "the 4th episode did not load").toBe(2);
  });

  test("DEB-8666 — the caster's count 3, no credits marker, ask due: the item is held paused short of its end", async ({ page }) => {
    test.setTimeout(150_000);
    const noMarkerThird = episodes.map((e, i) => (i === 2 ? { id: e.id, title: e.title, kicker: e.kicker } : e));
    await toTenthCard(page, 91, noMarkerThird, 119, true, 3);
    expect(await calls(page), "held paused as the countdown starts").toContain("pause");
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    expect((await loads(page)).length).toBe(2);
  });

  test("ten short episodes do not ask: the 11th loads by itself", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 0);
    await page.clock.runFor(8_000);
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
    await expect(page.locator("#nu-k")).not.toHaveText("Are you still watching?");
  });

  test("a PLAY from the TV remote or a sender continues; a PAUSE is only input", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91);
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    expect(await page.evaluate(() => (window as any).__castIntercept("PAUSE")), "a PAUSE goes through").toBe("same");
    expect((await loads(page)).length).toBe(STILL_WATCHING_EPISODES - 1);
    expect(await page.evaluate(() => (window as any).__castIntercept("PLAY")), "a PLAY is taken by the receiver").toBeNull();
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
    expect((await loads(page))[STILL_WATCHING_EPISODES - 1].customData.item_id).toBe(`ep-${STILL_WATCHING_EPISODES + 1}`);
  });

  test("a sender's next or nextup_play continues too", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91);
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    await page.evaluate(() => (window as any).__castCommand({ type: "nextup_play" }));
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
  });

  test("a sender's nextup_cancel ends at the idle view", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91);
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    await page.evaluate(() => (window as any).__castCommand({ type: "nextup_cancel" }));
    await expect.poll(async () => (await sentOf(page, "ended")).length).toBeGreaterThan(0);
    await expect(page.locator("#nextup")).not.toHaveClass(/\bon\b/);
    expect((await loads(page)).length).toBe(STILL_WATCHING_EPISODES - 1);
  });

  test("an ask left alone for 30 minutes ends at the idle view", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91);
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    await page.clock.fastForward(31 * MIN);
    await page.clock.runFor(1_000);
    await expect.poll(async () => (await sentOf(page, "ended")).length).toBeGreaterThan(0);
    await expect(page.locator("#nextup")).not.toHaveClass(/\bon\b/);
    expect((await loads(page)).length).toBe(STILL_WATCHING_EPISODES - 1);
  });

  // DEB-8650 (DEB-5843 FR-6) — an episode with no credits marker ends under the countdown, and CAF drops the media session of an ended
  // item, so a PLAY of an old phone or the TV remote never reached the interceptor (CAF answered INVALID_MEDIA_SESSION_ID). When the
  // ask is due the item is held paused short of its end: a session remains for the PLAY, and the stop is the one the answer sends.
  test("DEB-8650 — no credits marker, ask due: the item is held paused short of its end, and a PLAY continues", async ({ page }) => {
    test.setTimeout(150_000);
    const stops: { item_id: string; position_ms: number }[] = [];
    stopsPosted(page, stops);
    await toTenthCard(page, 91, noMarkerTenth, 119, true);
    expect(await calls(page), "held paused as the countdown starts, 1 s before the end").toContain("pause");
    expect(await page.evaluate(() => (window as any).__castState)).toBe("PAUSED");
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    expect(stops.filter((x) => x.item_id === `ep-${STILL_WATCHING_EPISODES}`), "the item is not stopped before the answer").toEqual([]);
    expect(await page.evaluate(() => (window as any).__castIntercept("PLAY")), "a PLAY is taken by the receiver").toBeNull();
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
    expect((await loads(page))[STILL_WATCHING_EPISODES - 1].customData.item_id).toBe(`ep-${STILL_WATCHING_EPISODES + 1}`);
    await page.clock.runFor(2_000);   // the stop is a coroutine on the faked clock
    await expect.poll(() => stops.filter((x) => x.item_id === `ep-${STILL_WATCHING_EPISODES}`).length).toBe(1);
    expect(stops.find((x) => x.item_id === `ep-${STILL_WATCHING_EPISODES}`)!.position_ms, "left at its end: watched by R347's rule").toBeGreaterThanOrEqual(108_000);
    await expect(page.locator("#nextup"), "the ask is answered: its card is gone").not.toHaveClass(/\bon\b/);
  });

  // DEB-8758 (DEB-5843 FR-6, FR-7) — on a real CAF the receiver's own pause() comes back through the PAUSE interceptor; counted as a
  // person's input it zeroed the count and the clock and the ask never showed (the hub, 12-14).
  test("DEB-8758 — the held pause is echoed through the PAUSE interceptor as a real CAF does: the ask still shows", async ({ page }) => {
    test.setTimeout(150_000);
    await page.addInitScript(() => { (window as any).__castEchoPause = true; });
    await toTenthCard(page, 91, noMarkerTenth, 119, true);
    expect(await calls(page)).toContain("pause");
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    expect((await loads(page)).length, "no eleventh episode loaded by itself").toBe(STILL_WATCHING_EPISODES - 1);
  });

  test("DEB-8758 — a person's PAUSE (outside the receiver's own) still resets the clock: the next episode loads, no ask", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91, noMarkerTenth, 119, true);
    await page.clock.runFor(3_000);   // past the own-pause window
    await page.evaluate(() => (window as any).__castIntercept("PAUSE"));
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).not.toHaveText("Are you still watching?");
  });

  test("DEB-8650 — a PLAY during the held countdown is input: the next episode loads, no ask", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91, noMarkerTenth, 119, true);
    expect(await page.evaluate(() => (window as any).__castIntercept("PLAY")), "while no ask is up a PLAY goes through").toBe("same");
    await page.clock.runFor(8_000);
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
    await expect(page.locator("#nu-k")).not.toHaveText("Are you still watching?");
  });

  test("DEB-8650 — no credits marker, ask NOT due: the item is not held (R384: the next episode waits for the end)", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 0, noMarkerTenth, 119);
    expect(await calls(page), "nothing is paused").not.toContain("pause");
    await page.clock.runFor(8_000);
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
  });

  test("DEB-8650 — a credits-marker episode paused under the ask: a PLAY continues (unchanged)", async ({ page }) => {
    test.setTimeout(150_000);
    await toTenthCard(page, 91);
    expect(await calls(page), "the countdown over the credits does not pause").not.toContain("pause");
    await page.clock.runFor(8_000);
    await expect(page.locator("#nu-k")).toHaveText("Are you still watching?");
    expect(await calls(page)).toContain("pause");
    expect(await page.evaluate(() => (window as any).__castIntercept("PLAY"))).toBeNull();
    await expect.poll(async () => (await loads(page)).length).toBe(STILL_WATCHING_EPISODES);
  });
});
