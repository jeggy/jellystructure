/* The one array every picture in this round is drawn from (PROCESS.md: "derive every number from one array").
   Strings are the shipped i18n/*.json values where a key exists; the three new ones are the spec's FR-7a drafts.
   The stand-in viewer is "Sam". Nothing here names a title or a host. */
(function () {
  'use strict';
  var T = {
    en: {
      back: 'Back', settings: 'Settings', language: 'Language', playback: 'Playback',
      autoplay: 'Autoplay next episode', ask: "Ask if I'm still watching", count: 'Episodes before asking',
      sub: 'After this many episodes in a row, if nobody touches anything.',
      on: 'On', off: 'Off', home: 'Home screen', homeUse: 'Use Ravilo as home screen',
      homeOff: "The TV's own home screen opens, as usual.", account: 'Account', signedIn: 'Signed in as Sam',
      pw: 'Change password', signOut: 'Sign out', general: 'General', about: 'About', listening: 'Listening',
      even: 'Even out volume', evenSub: 'Songs from different albums play at the same loudness',
      fade: 'Sleep timer fade', fadeSub: 'The last 10 seconds get quieter before it stops',
      server: 'Server', changeServer: 'Change server', followTv: 'Follow the TV', preferences: 'Preferences',
      fewer: 'Fewer', more: 'More', navHome: 'Home', navMovies: 'Movies', navSeries: 'Series', navSearch: 'Search',
    },
    fo: {
      back: 'Aftur', settings: 'Stillingar', language: 'Mál', playback: 'Spæling',
      autoplay: 'Spæl næsta part sjálvvirkandi', ask: 'Spyr um eg enn hyggi', count: 'Partar áðrenn spurt verður',
      sub: 'Eftir so nógvar partar á rað, um eingin nertir við nakað.',
      on: 'Á', off: 'Av', home: 'Heimaskíggi', homeUse: 'Brúka Ravilo sum heimaskíggja',
      homeOff: 'Egni heimaskíggi sjónvarpsins opnast sum vanligt.', account: 'Konta', signedIn: 'Innritað/ur sum Sam',
      pw: 'Skift loyniorð', signOut: 'Rita út', fewer: 'Færri', more: 'Fleiri',
    },
  };
  var LANGS = ['English', 'Dansk', 'Føroyskt'];

  /* Every frame: id (= the PNG's name after the prefix), surface, language, switch, count, focus, what just happened. */
  var FRAMES = [
    // Android TV — SettingsContent, 10-foot, 1920 x 1080 at 2 px per dp
    { id: 'A-tv-on-10',            s: 'tv', lang: 'en', on: true,  n: 10, focus: null },
    { id: 'A-tv-off',              s: 'tv', lang: 'en', on: false, n: 0,  focus: null },
    { id: 'A-tv-focused-10',       s: 'tv', lang: 'en', on: true,  n: 10, focus: 'count' },
    { id: 'A-tv-focused-right-17', s: 'tv', lang: 'en', on: true,  n: 17, focus: 'count', pressed: 'more' },
    { id: 'A-tv-focused-1',        s: 'tv', lang: 'en', on: true,  n: 1,  focus: 'count' },
    { id: 'A-tv-fo-focused-10',    s: 'tv', lang: 'fo', on: true,  n: 10, focus: 'count' },
    { id: 'B-tv-focused-10',       s: 'tv', lang: 'en', on: true,  n: 10, focus: 'count', dir: 'B' },
    { id: 'B-tv-focused-right-17', s: 'tv', lang: 'en', on: true,  n: 17, focus: 'count', pressed: 'more', dir: 'B' },
    // Phone — SettingsContent, compact, Pixel 9 412 x 915 dp
    { id: 'A-phone-on-10',         s: 'phone', lang: 'en', on: true,  n: 10, focus: null },
    { id: 'A-phone-off',           s: 'phone', lang: 'en', on: false, n: 0,  focus: null },
    { id: 'A-phone-typing-17',     s: 'phone', lang: 'en', on: true,  n: 17, focus: null, typing: true },
    { id: 'A-phone-1',             s: 'phone', lang: 'en', on: true,  n: 1,  focus: null },
  ];
  var DESK = [
    // Mac — DesktopSettingsPanel, the Playback tab of the 600 px Settings window
    { id: 'A-mac-on-10', s: 'mac', on: true,  n: 10 },
    { id: 'A-mac-off',   s: 'mac', on: false, n: 0 },
    { id: 'A-mac-1',     s: 'mac', on: true,  n: 1 },
    { id: 'A-mac-99',    s: 'mac', on: true,  n: 99 },
    // Linux — GnomePreferences (AdwGroup / AdwRow / DeskSwitch), the same window
    { id: 'A-linux-on-10', s: 'linux', on: true,  n: 10 },
    { id: 'A-linux-off',   s: 'linux', on: false, n: 0 },
    { id: 'A-linux-1',     s: 'linux', on: true,  n: 1 },
    { id: 'A-linux-99',    s: 'linux', on: true,  n: 99 },
  ];
  var SAMSUNG = [
    { id: 'A-samsung-on-10',            on: true,  n: 10, focus: null },
    { id: 'A-samsung-off',              on: false, n: 0,  focus: null },
    { id: 'A-samsung-focused-10',       on: true,  n: 10, focus: 'count' },
    { id: 'A-samsung-focused-right-17', on: true,  n: 17, focus: 'count', pressed: 'more' },
  ];
  window.COUNT = { T: T, LANGS: LANGS, FRAMES: FRAMES, DESK: DESK, SAMSUNG: SAMSUNG, MIN: 1, MAX: 99 };
})();
