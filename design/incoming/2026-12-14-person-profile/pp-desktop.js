/* The person page as a profile — the one desktop frame (Mac, 1280 x 800), inside the real window
   shell with its sidebar. Spec FR-5: "Mac, Linux and Ravilo Web use the TV's layout at desktop
   widths"; this frame proves A holds there. It is the lean only. */
(function () {
  'use strict';
  const P = window.PP, K = window.PPK, TV = P.TV;
  const esc = K.esc;
  const sheet = document.getElementById('sheet');

  const IC = {
    home: '<path d="M4 11l8-7 8 7"/><path d="M6 10v9h12v-9"/>',
    compass: '<circle cx="12" cy="12" r="9"/><path d="M15.5 8.5l-2 5-5 2 2-5z"/>',
    bookmark: '<path d="M6 4h12v16l-6-4-6 4z"/>',
    film: '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M8 5v14M16 5v14"/>',
    tv: '<rect x="3" y="6" width="18" height="12" rx="2"/><path d="M8 3l4 3 4-3"/>',
    search: '<circle cx="11" cy="11" r="6"/><path d="M20 20l-4.5-4.5"/>',
    back: '<path d="M15 5l-7 7 7 7"/>',
    up: '<path d="M7 14l5-5 5 5"/>',
  };
  const ic = n => `<svg class="ic" viewBox="0 0 24 24">${IC[n]}</svg>`;

  /* the shipped mac sidebar: desktop-directions.css's .mside / .seg / .sfield / .nav / .who */
  const side = `<aside class="mside"><div class="lights"><i></i><i></i><i></i></div>
    <div class="seg"><b class="on">Films &amp; series</b><b>Music</b></div>
    <div class="sfield">${ic('search')}<span>Search films &amp; series</span></div>
    <div class="nav">
      <a>${ic('home')}<span>Home</span></a>
      <a>${ic('compass')}<span>Discover</span></a>
      <a>${ic('bookmark')}<span>My List</span></a>
      <h6>Library</h6>
      <a class="on">${ic('film')}<span>Films</span><span class="n">412</span></a>
      <a>${ic('tv')}<span>Series</span><span class="n">96</span></a>
    </div>
    <div class="who"><span class="av">E</span><div><div class="nm">Eyð</div>
      <div class="sub">Settings · Sign out</div></div>${ic('up')}</div></aside>`;

  const p = P.PEOPLE.sigrun, lang = 'en';
  const page = `<div class="mtb"><span class="gl">${ic('back')}</span></div>
    <div class="body pp-dxbody">
      <div class="pp-band">
        ${K.photoBox(p, '', 150, 225, 86)}
        <div class="pp-col">
          <div class="pp-name">${esc(p.name)}</div>
          ${K.cluster(p, lang)}
          ${K.facts(p, lang)}
          ${K.bio(p, lang, TV.aBioLines)}
          ${K.needsMore(p, 280) ? K.moreBtn(lang) : ''}
        </div></div>
      ${K.facetBar(lang, -1)}
      <div style="height:16px"></div>
      <div class="pp-dxgrid"><div class="grid">${p.grid.map(t =>
        `<div class="po"><div class="a" style="background:${P.grad(t)}">${esc(t)}</div>
          <div class="t">${esc(t)}</div></div>`).join('')}</div></div>
    </div>`;

  const d = document.createElement('div');
  d.className = 'pp-frame';
  d.innerHTML = `<h3 class="pp-h">Desktop · A, at 1280 x 800, inside the real window shell</h3>
    <p class="pp-sub">The Mac window with its sidebar, its unified toolbar and the page's own back
    control. A's band holds at two thirds of the TV's width: the photo is 150 x 225, the name 30 px,
    and the grid is the desktop's own <code>.grid</code> of <code>.po</code> posters, which
    auto-fills to five columns at this width instead of the TV's six. The profile, the facet bar and the first grid
    row are all on screen, as they are on the TV. The sidebar's glass is drawn flat here — the live
    desktop keeps its <code>backdrop-filter</code>; a canvas may not (it breaks the render).</p>
    <div class="pp-dx pp-shot" id="desktop-arrival">
      <div class="win mac" data-skin="aurora">${side}<div class="main">${page}</div></div>
    </div>`;
  sheet.appendChild(d);
})();
