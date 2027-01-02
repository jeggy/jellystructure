import { test, expect, Page } from "@playwright/test";
import { paintedAt } from "./helpers/painted-at";

// DEB-6300 (DEB-5852 FR-1) — the rest of the shell's text and boxes at 2 px per dp of Android TV's size. The page is the shipped
// widget; markup with the shell's own class names is put in it, so the computed style is the stylesheet's alone.
const SCREEN_URL = process.env.RAVILO_SCREEN_CAST_URL ?? "http://localhost:8092";

test.use({ viewport: { width: 1920, height: 1080 } });

async function mount(page: Page, html: string) {
  await page.goto(SCREEN_URL);
  await page.evaluate(markup => {
    const host = document.createElement("div");
    host.id = "size-probe";
    host.style.cssText = "position:absolute;top:0;left:0;width:1728px;z-index:50";
    host.innerHTML = markup;
    document.body.appendChild(host);
  }, html);
}

const px = (page: Page, selector: string, property: string) =>
  page.locator(selector).first().evaluate((element, name) => getComputedStyle(element).getPropertyValue(name), property);
const box = (page: Page, selector: string) =>
  page.locator(selector).first().evaluate(element => { const r = element.getBoundingClientRect(); return { w: Math.round(r.width), h: Math.round(r.height) }; });

test("Settings is PageTitle 56, section header 24, chips 28 on a 20 px corner, a switch row 1600 wide (DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0"><h1 class="set-title">Settings</h1><h2>Language</h2>
    <div class="set-choices"><div class="set-choice">English</div></div>
    <div class="set-switch on"><span>Autoplay</span><span class="set-switch-track"></span></div>
    <div id="set-server-address">example.test</div><div id="set-server-note">note</div><div class="set-version">v</div></div>`);
  expect(await px(page, "#size-probe h1", "font-size")).toBe("56px");
  expect(await px(page, "#size-probe h2", "font-size")).toBe("24px");
  expect(await px(page, "#size-probe h2", "margin-top")).toBe("64px");
  expect(await px(page, ".set-choice", "font-size")).toBe("28px");
  expect(await px(page, ".set-choice", "border-top-left-radius")).toBe("20px");
  expect(await px(page, ".set-switch", "font-size")).toBe("30px");
  expect(await box(page, ".set-switch")).toMatchObject({ w: 1600 });
  expect(await box(page, ".set-switch-track")).toEqual({ w: 112, h: 56 });
});

// DEB-12034 (one-focus-look-on-the-tv-white-face-no-ring FR-4, FR-13, FR-11) — a focused switch row is the #8e82ff face with the switch redrawn in faceInk:
// On is a filled #0a0c13 track with a white knob, Off an outlined one. The On track used to keep .set-switch.on's #7b6ef0 (same specificity, later rule).
test("a focused Settings switch is redrawn in faceInk, On filled and Off outlined, on the white face (DEB-12034, FR-4, FR-13)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0">
    <div id="sw-on" class="set-switch on focused"><span>Autoplay</span><span class="set-switch-track"></span></div>
    <div id="sw-off" class="set-switch focused"><span>Skip</span><span class="set-switch-track"></span></div></div>`);
  const at = async (selector: string, dx: number, dy: number) => {
    const r = await page.locator(selector).first().evaluate(e => { const b = e.getBoundingClientRect(); return { x: b.left, y: b.top }; });
    return paintedAt(page, r.x + dx, r.y + dy);
  };
  const FACE = [0x8e, 0x82, 0xff], INK = [10, 12, 19], WHITE = [255, 255, 255];
  expect(await px(page, "#sw-on .set-switch-track", "background-color")).toBe("rgb(10, 12, 19)");
  expect(await px(page, "#sw-off .set-switch-track", "background-color")).toBe("rgba(0, 0, 0, 0)");
  expect(await px(page, "#sw-off .set-switch-track", "box-shadow")).toContain("rgb(10, 12, 19)");
  expect(await at("#sw-on", 10, 10)).toEqual(FACE);                       // the face beside the switch
  expect(await at("#sw-on .set-switch-track", 10, 28)).toEqual(INK);      // On: the track, left of the knob
  expect(await at("#sw-on .set-switch-track", 84, 28)).toEqual(WHITE);    // On: the knob, right
  expect(await at("#sw-off .set-switch-track", 100, 28)).toEqual(FACE);   // Off: the inside of the outline is the face
  expect(await at("#sw-off .set-switch-track", 2, 28)).toEqual(INK);      // Off: the 4 px outline
  expect(await at("#sw-off .set-switch-track", 28, 28)).toEqual(INK);     // Off: the dark knob, left
});

// DEB-12068 (one-focus-look-on-the-tv-white-face-no-ring FR-15, FR-11) — a button is white in focus again, a dark label on it; chips and choice rows keep #8e82ff.
// Read from the pixels the page paints, not only the style it asks for (CLAUDE.md, DEB-11932).
test("a focused .detail-btn, .auth-button and .person-more are the white face; a .tl-chip and a .profile-choice keep #8e82ff (DEB-12068, FR-15)", async ({ page }) => {
  await mount(page, `<div style="padding:40px;background:#0a0c13">
    <div id="b-detail" class="detail-btn focused" style="display:inline-block">Play</div>
    <button id="b-auth" class="auth-button">Sign in</button>
    <div id="b-more" class="person-more focused" style="display:inline-block">More</div>
    <div id="b-chip" class="tl-chip focused" style="display:inline-block">Action</div>
    <button id="b-choice" class="profile-choice">Someone</button></div>`);
  await page.locator("#b-auth").focus();
  await page.locator("#size-probe").evaluate(e => { (e as HTMLElement).style.transition = "none"; });
  await page.waitForTimeout(400);                                            // the 150 ms face and growth have settled
  const look = (selector: string) => page.locator(selector).evaluate(e => {
    const s = getComputedStyle(e), before = getComputedStyle(e, "::before");
    return { bg: s.backgroundColor, beforeBg: before.backgroundColor, beforeOpacity: before.opacity, color: s.color };
  });
  const face = async (selector: string) => {                                 // a pixel on the face, clear of the label: 6 px in from the left edge
    const r = await page.locator(selector).evaluate(e => { const b = e.getBoundingClientRect(); return { x: b.left, y: b.top + b.height / 2 }; });
    return paintedAt(page, r.x + 8, r.y);
  };
  const WHITE = [255, 255, 255], CHIP = [0x8e, 0x82, 0xff];
  expect(await look("#b-detail")).toMatchObject({ beforeBg: "rgb(255, 255, 255)", beforeOpacity: "1", color: "rgb(10, 12, 19)" });
  expect(await look("#b-auth")).toMatchObject({ bg: "rgb(255, 255, 255)", color: "rgb(10, 12, 19)" });
  expect(await look("#b-more")).toMatchObject({ bg: "rgb(255, 255, 255)", color: "rgb(10, 12, 19)" });
  expect(await look("#b-chip")).toMatchObject({ bg: "rgb(142, 130, 255)", color: "rgb(10, 12, 19)" });
  expect(await face("#b-detail"), "the detail button paints white").toEqual(WHITE);
  expect(await face("#b-auth"), "the auth button paints white").toEqual(WHITE);
  expect(await face("#b-more"), "the person More paints white").toEqual(WHITE);
  expect(await face("#b-chip"), "the chip keeps #8e82ff").toEqual(CHIP);
  await page.locator("#b-choice").focus();
  expect(await look("#b-choice")).toMatchObject({ bg: "rgb(142, 130, 255)", color: "rgb(10, 12, 19)" });
  expect(await face("#b-choice"), "the choice row keeps #8e82ff").toEqual(CHIP);
});

test("About, the language flag and the load failure are Android TV's at 2x (DEB-5852 FR-1; the title page's heading and flag line moved into Details, DEB-9839 FR-9)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0">
    <div class="detail-details"><div class="about-grid"><div class="about-row"><div class="about-label">Studio</div><div class="about-value">Invented</div></div></div></div>
    <div class="details-langs"><span class="details-lang"><img class="lang-flag" alt=""></span></div>
    <div class="load-failure"><h2 class="load-failure-title">Title</h2><p class="load-failure-body">Body</p></div></div>`);
  expect(await px(page, ".about-label", "font-size")).toBe("22px");
  expect(await px(page, ".about-value", "font-size")).toBe("30px");
  expect(await box(page, ".details-lang .lang-flag")).toEqual({ w: 44, h: 30 });   // Details' own flag: 44 x 30
  expect(await px(page, ".load-failure-title", "font-size")).toBe("40px");
  expect(await px(page, ".load-failure-body", "font-size")).toBe("28px");
});

test("Search and a person page are Android TV's at 2x (DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0"><div class="browse-page">
    <div class="browse-head"><h1 class="browse-heading">Name</h1><div class="browse-cluster"><span class="browse-crumb"><span class="browse-back"></span>Cast</span><span class="browse-dot">\u00B7</span><span class="browse-role">Actor</span><span class="browse-dot">\u00B7</span><span class="browse-count">12 titles</span></div></div>
    <div class="search-bar"><input class="shell-target search-field" value="x"><div class="shell-target detail-btn search-clear">Clear</div></div>
    <div class="search-hint">Try</div></div></div>`);
  expect(await px(page, ".browse-heading", "font-size")).toBe("56px");
  expect(await px(page, ".browse-count", "font-size")).toBe("26px");   // DEB-7460: the cluster is 13 sp (B · Split)
  expect(await px(page, ".browse-role", "font-size")).toBe("26px");
  expect(await px(page, ".browse-crumb", "font-size")).toBe("26px");
  expect((await box(page, ".search-field")).h).toBe(120);
  expect(await px(page, ".search-field", "font-size")).toBe("32px");
  expect(await px(page, ".search-field", "border-top-left-radius")).toBe("28px");
  expect(await px(page, ".search-hint", "font-size")).toBe("32px");
});

test("sign-in and the profile picker type is Android TV's at 2x (DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div class="auth-screen on" style="position:static;display:block;height:auto"><div class="auth-brand" style="position:static"><span>Ravilo</span></div>
    <div class="auth-center" style="position:static;transform:none"><h1 id="profile-picker-title">Who</h1><h1 id="plain">Sign in</h1>
    <div class="auth-hint">hint</div><button class="auth-button">Go</button></div></div>`);
  expect(await px(page, ".auth-brand", "font-size")).toBe("64px");
  expect(await px(page, "#profile-picker-title", "font-size")).toBe("56px");
  expect(await px(page, "#plain", "font-size")).toBe("40px");
  expect(await px(page, "#size-probe .auth-hint", "font-size")).toBe("28px");
  expect(await px(page, ".auth-button", "font-size")).toBe("28px");
});

// DEB-6628 (DEB-5852 FR-1) — the sign-in code screen against TvSignInScreen's CodeBody at 2 px per sp: title 29, label 11, code 56
// (68 with no QR, as the design draws it), hint 15. The password form keeps login.title's 20 sp.
const codeScreen = (layoutClass: string, password = false) => `<section id="signin" class="auth-screen on${password ? " password" : ""}" style="position:static;display:block;height:auto">
    <div class="auth-center" style="position:static;transform:none"><h1 id="signin-title">Sign in on this TV</h1>
    <div id="signin-code-view"><div class="auth-code-layout ${layoutClass}"><div class="auth-code-copy">
      <div id="signin-code-label" class="auth-label">Your code</div><div id="signin-code">ABC 123</div>
      <div id="signin-message" class="auth-hint">Open the app</div></div></div></div></div></section>`;

test("the sign-in code screen is Android TV's at 2x, with and without a QR (DEB-6628, DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, codeScreen(""));
  expect(await px(page, "#size-probe #signin-title", "font-size")).toBe("58px");
  expect(await px(page, "#size-probe #signin-code-label", "font-size")).toBe("22px");
  expect(await px(page, "#size-probe #signin-code", "font-size")).toBe("112px");
  expect(await px(page, "#size-probe #signin-code", "letter-spacing")).toBe("14px");
  expect(await px(page, "#size-probe #signin-message", "font-size")).toBe("30px");
  await page.evaluate(() => document.querySelector("#size-probe .auth-code-layout")!.classList.add("no-qr"));
  expect(await px(page, "#size-probe #signin-code", "font-size")).toBe("136px");
  expect(await px(page, "#size-probe #signin-code", "letter-spacing")).toBe("14px");
});

test("the password form's heading stays login.title's 20 sp (DEB-6628, DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, codeScreen("", true));
  expect(await px(page, "#size-probe #signin-title", "font-size")).toBe("40px");
});

// DEB-6630 (DEB-5852 FR-1, FR-2; DEB-4654 FR-3) — the Samsung shell against Android TV on the same engine, after the DEB-6341 side-by-side.
test("page titles are Space Grotesk, as Android TV's (DEB-6630, DEB-5852 FR-2)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0"><h1 class="set-title">Settings</h1><h1 class="browse-heading">Name</h1></div>
    <div class="auth-screen on" style="position:static;display:block;height:auto"><div class="auth-center" style="position:static;transform:none"><h1 id="profile-picker-title">Who</h1><h1 id="plain">Sign in</h1></div></div>`);
  for (const selector of ["#size-probe .set-title", "#size-probe .browse-heading", "#size-probe #profile-picker-title"])
    expect(await px(page, selector, "font-family")).toContain("Space Grotesk");
  expect(await px(page, "#size-probe #plain", "font-family")).not.toContain("Space Grotesk");   // the sign-in heading is not a page title
});

test("Settings' left edge is 160 px, every other page's 96 (DEB-6630, DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div id="shell-body" class="settings" style="height:auto"></div><div id="shell-body" style="height:auto"></div>`);
  const padding = (nth: number) => page.locator("#size-probe #shell-body").nth(nth).evaluate(element => getComputedStyle(element).paddingLeft);
  expect(await padding(0)).toBe("160px");
  expect(await padding(1)).toBe("96px");
});

test("the load failure is centred, with a compact 94 px Retry under 24 dp (DEB-6630, DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:600px;padding:0;overflow:visible"><div class="load-failure"><h2 class="load-failure-title">Title</h2><p class="load-failure-body">Body</p>
    <div class="shell-target detail-btn load-failure-retry">Retry</div></div></div>`);
  const retry = await page.locator("#size-probe .load-failure-retry").evaluate(element => { const r = element.getBoundingClientRect(); return { x: r.x, w: r.width, h: r.height, top: r.top }; });
  expect(retry.h).toBe(94);
  expect(retry.w).toBeLessThan(260);   // not the 1712 px the page was
  expect(Math.abs(retry.x + retry.w / 2 - 864)).toBeLessThanOrEqual(1);   // the probe is 1728 wide, so its middle is 864
  const body = await page.locator("#size-probe .load-failure-body").evaluate(element => element.getBoundingClientRect().bottom);
  expect(Math.round(retry.top - body)).toBe(48);   // 24 dp
  expect(await px(page, "#size-probe .load-failure", "text-align")).toBe("center");
});

test("the profile picker's tile is a 192 px round face with the initial and a 28 px name (DEB-6630, DEB-4654 FR-3)", async ({ page }) => {
  await mount(page, `<section id="profile-picker" class="auth-screen on" style="position:static;display:block;height:auto"><div class="auth-center" style="position:static;transform:none">
    <div id="profile-picker-body" class="profile-choices"><button class="profile-choice profile-tile focused"><span class="profile-face" data-initial="AB"></span><span class="profile-name">Ada Bee</span></button>
    <button class="profile-choice profile-tile"><span class="profile-face profile-plus"></span><span class="profile-name">Add user</span></button></div></div></section>`);
  expect(await page.locator("#size-probe .profile-face").first().evaluate(e => [(e as HTMLElement).offsetWidth, (e as HTMLElement).offsetHeight])).toEqual([192, 192]);   // layout size: the focused tile grows 1.10 by transform (DEB-11331, FR-7)
  expect(await px(page, "#size-probe .profile-face", "border-top-left-radius")).toBe("50%");
  expect(await px(page, "#size-probe .profile-name", "font-size")).toBe("28px");
  expect(await page.locator("#size-probe .profile-plus").evaluate(element => getComputedStyle(element, "::before").content)).toBe('"+"');
  expect(await page.locator("#size-probe .profile-face").first().evaluate(element => getComputedStyle(element, "::before").content)).toBe('"AB"');
  expect(await page.locator("#size-probe .profile-face").first().evaluate(element => getComputedStyle(element, "::after").opacity)).toBe("1");   // the ring on the focused tile
  expect(await page.locator("#size-probe .profile-face").nth(1).evaluate(element => getComputedStyle(element, "::after").opacity)).toBe("0");
});
