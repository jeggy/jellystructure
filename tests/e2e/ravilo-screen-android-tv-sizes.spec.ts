import { test, expect, Page } from "@playwright/test";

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

test("About, the language flags and the load failure are Android TV's at 2x (DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0">
    <div class="detail-about"><h2 class="home-heading">About</h2><div class="about-grid"><div class="about-row"><div class="about-label">Studio</div><div class="about-value">Invented</div></div></div></div>
    <div class="detail-langs"><div class="lang-group"><span class="lang-label">AUDIO</span><img class="lang-flag" alt=""><span class="lang-more">+2</span></div><span class="lang-dot">·</span></div>
    <div class="load-failure"><h2 class="load-failure-title">Title</h2><p class="load-failure-body">Body</p></div></div>`);
  expect(await px(page, ".detail-about .home-heading", "font-size")).toBe("36px");
  expect(await px(page, ".about-label", "font-size")).toBe("22px");
  expect(await px(page, ".about-value", "font-size")).toBe("30px");
  expect(await box(page, ".lang-flag")).toEqual({ w: 52, h: 36 });
  expect(await px(page, ".lang-label", "font-size")).toBe("18px");
  expect(await px(page, ".lang-more", "font-size")).toBe("20px");
  expect(await px(page, ".lang-dot", "font-size")).toBe("28px");
  expect(await px(page, ".load-failure-title", "font-size")).toBe("40px");
  expect(await px(page, ".load-failure-body", "font-size")).toBe("28px");
});

test("Search and a person page are Android TV's at 2x (DEB-5852 FR-1)", async ({ page }) => {
  await mount(page, `<div id="shell-body" style="height:auto;padding:0"><div class="browse-page">
    <p class="browse-crumb">Cast</p><h1 class="browse-heading">Name</h1><p class="browse-role">Actor</p><p class="browse-count">12 titles</p>
    <div class="search-bar"><input class="shell-target search-field" value="x"><div class="shell-target detail-btn search-clear">Clear</div></div>
    <div class="search-hint">Try</div></div></div>`);
  expect(await px(page, ".browse-heading", "font-size")).toBe("56px");
  expect(await px(page, ".browse-count", "font-size")).toBe("32px");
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
