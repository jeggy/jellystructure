/* ===========================================================================
   The browse page's header on one line — the round's ONE data file.

   Every number and every string in every picture comes from here, so "do these
   pictures agree with each other?" is something a reviewer can check instead of
   trust (PROCESS.md, "Derive every number in every picture from one array").

   The stand-in corpus is the brief's, named exactly, plus the invented titles
   already in design/ravilo/ravilo-data.js for the grid behind the header
   (SKILL-house.md: reuse a name before inventing one). Nothing here names
   anything the household owns.

   The i18n strings are LIFTED FROM THE SHIPPED i18n/{en,fo,da}.json, key by
   key, not translated here. The shipped file wins wherever a string already
   exists; a disagreement would be information, and there is none — the brief's
   Faroese "Heim" and Danish "Hjem" are nav.home verbatim.
   =========================================================================== */
window.BH = (function () {

  /* ---- strings, by language, each with the key it came from ---------------- */
  const STR = {
    en: {
      'browse.titles': '{count} titles',
      'browse.title_one': '1 title',
      'nav.home': 'Home',
      'nav.discover': 'Discover',
      'nav.movies': 'Movies',
      'seg.networks': 'Networks',
      'browse.facet.genre': 'Genre',
      'browse.facet.type': 'Type',
      'browse.facet.maturity': 'Maturity',
      'browse.facet.year': 'Year',
      'browse.facet.watched': 'Watched',
      'browse.facet.audio': 'Audio',
      'browse.facet.channel': 'Collection',
      'browse.facet.quality': 'Quality',
      'browse.facet.people': 'Cast or crew',
      'browse.sort': 'Sort',
      'browse.sort.recent': 'Recently added'
    },
    fo: {
      'browse.titles': '{count} heitir',
      'browse.title_one': '1 heiti',
      'nav.home': 'Heim',
      'nav.discover': 'Uppdaga',
      'nav.movies': 'Filmar',
      'seg.networks': 'Sjónvarpsrásir',
      'browse.facet.genre': 'Sjangra',
      'browse.facet.type': 'Slag',
      'browse.facet.maturity': 'Aldursmark',
      'browse.facet.year': 'Áratíggju',
      'browse.facet.watched': 'Sætt',
      'browse.facet.audio': 'Ljóð',
      'browse.facet.channel': 'Savn',
      'browse.facet.quality': 'Góðska',
      'browse.facet.people': 'Leikarar og lið',
      'browse.sort': 'Raða',
      'browse.sort.recent': 'Komið nýliga'
    },
    da: {
      'browse.titles': '{count} titler',
      'browse.title_one': '1 titel',
      'nav.home': 'Hjem',
      'nav.discover': 'Opdag',
      'nav.movies': 'Film',
      'seg.networks': 'Stationer',
      'browse.facet.genre': 'Genre',
      'browse.facet.type': 'Type',
      'browse.facet.maturity': 'Aldersgrænse',
      'browse.facet.year': 'Årti',
      'browse.facet.watched': 'Set',
      'browse.facet.audio': 'Lyd',
      'browse.facet.channel': 'Samling',
      'browse.facet.quality': 'Kvalitet',
      'browse.facet.people': 'Skuespillere og hold',
      'browse.sort': 'Sortér',
      'browse.sort.recent': 'Senest tilføjet'
    }
  };

  /* English groups thousands with a comma; Danish and Faroese with a full stop.
     Only the Movies state has a four-digit count and it is drawn in English, so
     this is here to be correct rather than because a picture needs it. */
  function groupNum(n, lang) {
    const sep = lang === 'en' ? ',' : '.';
    return String(n).replace(/\B(?=(\d{3})+(?!\d))/g, sep);
  }

  /* The count line. FR-6: existing strings only, and the singular is its own
     key rather than a plural rule applied to the plural string. */
  function countText(n, lang) {
    const s = STR[lang];
    return n === 1 ? s['browse.title_one']
                   : s['browse.titles'].replace('{count}', groupNum(n, lang));
  }

  /* ---- the facet bar, which this round does not touch --------------------
     Drawn because FR-3's whole point is that the bar moves UP, so it has to be
     in frame to be seen moving. Ten facets plus the sort, exactly the shipped
     set, in the shipped order. */
  const FACETS = ['browse.facet.genre', 'browse.facet.type', 'browse.facet.maturity',
    'browse.facet.year', 'browse.facet.watched', 'browse.facet.audio',
    'browse.facet.channel', 'browse.facet.quality', 'browse.facet.people'];

  /* ---- the grid behind the header ----------------------------------------
     Invented titles already in the repo's stand-in corpus, with flat invented
     colour blocks for art. No real film, no household filename, no picture
     file: the art is a CSS gradient so there is nothing to mistake for a
     capture. The header is the subject; this is here for FR-3 only. */
  const ART = [
    ['Nordvest', 'linear-gradient(155deg,#1d3a5c,#4a6f8f)'],
    ['Havets Hjarta', 'linear-gradient(155deg,#123b3a,#2f7d6c)'],
    ['Arvur', 'linear-gradient(155deg,#3b1f3e,#7a4a6b)'],
    ['Hraðar Ljós', 'linear-gradient(155deg,#4a2318,#9c5a2c)'],
    ['Jarnvegur', 'linear-gradient(155deg,#2a2d35,#5c6270)'],
    ['Midnight Sun Patrol', 'linear-gradient(155deg,#17304a,#3f6d93)'],
    ['Iron Veil', 'linear-gradient(155deg,#33261a,#6e5333)'],
    ['Phantom Circuit', 'linear-gradient(155deg,#241a3d,#53418c)'],
    ['Havets Folk', 'linear-gradient(155deg,#0f2f38,#2a6b78)'],
    ['Fjollerne i Nord', 'linear-gradient(155deg,#3d2b14,#8a6a2e)'],
    ['Lundin og vinir', 'linear-gradient(155deg,#1c3f2a,#4d8a56)'],
    ['Spring', 'linear-gradient(155deg,#2f3a16,#6f8a34)']
  ];

  /* ---- the states ---------------------------------------------------------
     `crumb` is an array of the breadcrumb's parts, so a direction can decide
     for itself what glyph goes between them (FR-6: a separator is a glyph, not
     a string). `count: null` is FR-5's loading state — the count has not landed
     and its place on the line holds a skeleton.

     `give` is FR-4's give-way stage, drawn rather than computed: 'ellipsis' is
     the first stage (the breadcrumb ellipsises), 'drop' is the second (it is
     gone and the title ellipsises). The real threshold is a measurement the
     build makes; a canvas can only show what each stage looks like. */
  const STATES = {
    'seeded':       { lang: 'en', crumb: ['nav.home'], title: 'Nordic Noir', count: 24, nav: 'home' },
    'discover':     { lang: 'en', crumb: ['nav.discover', 'seg.networks'], title: 'Harbour Television', count: 132, nav: 'discover' },
    'person':       { lang: 'en', crumb: ['The Lighthouse Keeper'], crumbRaw: true, title: 'Anna Jacobsen', role: 'Director', count: 7, nav: 'home' },
    'movies':       { lang: 'en', crumb: null, title: 'nav.movies', titleKey: true, count: 1248, nav: 'movies' },
    'long':         { lang: 'en', crumb: ['nav.discover', 'seg.networks'], title: 'The Long Winter Nights of the North Atlantic Documentary Series', count: 132, nav: 'discover', give: 'ellipsis' },
    'long-dropped': { lang: 'en', crumb: ['nav.discover', 'seg.networks'], title: 'The Long Winter Nights of the North Atlantic Documentary Series', count: 132, nav: 'discover', give: 'drop' },
    'loading':      { lang: 'en', crumb: ['nav.home'], title: 'Nordic Noir', count: null, nav: 'home' },
    'singular':     { lang: 'en', crumb: ['nav.home'], title: 'Nordic Noir', count: 1, nav: 'home' },
    'faroese':      { lang: 'fo', crumb: ['nav.home'], title: 'Nordic Noir', count: 24, nav: 'home' },
    'danish':       { lang: 'da', crumb: ['nav.home'], title: 'Nordic Noir', count: 24, nav: 'home' }
  };

  /* ---- what each option is ----------------------------------------------- */
  const OPTIONS = {
    today: { name: 'Today', note: 'the shipped three-line header, for comparison' },
    a: { name: 'A · Lead-in', note: 'breadcrumb leads in, title dominates, count trails it' },
    b: { name: 'B · Split', note: 'title left; breadcrumb and count as one quiet meta cluster, right' },
    c: { name: 'C · Set', note: 'breadcrumb, title and count typeset as one object between hairline rules' }
  };

  /* TV geometry, read out of design/ravilo/ravilo.css rather than chosen here.
     The mockup's TV pixel IS the Tizen pixel: both are the Android TV dp
     doubled (1920×1080 at density 2 is a 960 dp stage), so a number here
     halves to dp and carries to screen.css unchanged. */
  const TV = { stage: [1920, 1080], hpad: 64, appbar: 92, screenTop: 120 };

  function t(key, lang) { return (STR[lang] || STR.en)[key] || key; }

  return { STR, STATES, OPTIONS, FACETS, ART, TV, t, countText, groupNum };
})();
