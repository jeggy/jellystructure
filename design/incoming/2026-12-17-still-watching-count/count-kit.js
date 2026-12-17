/* The kit every page of this round draws from: the shipped switch row, the new count row, the glyphs. */
(function () {
  'use strict';
  var C = window.COUNT;
  var G = {
    minus: '<svg viewBox="0 0 16 16"><path d="M3.5 8h9"/></svg>',
    plus: '<svg viewBox="0 0 16 16"><path d="M3.5 8h9M8 3.5v9"/></svg>',
    left: '<svg viewBox="0 0 16 16"><path d="M10.5 3.2 4.6 8l5.9 4.8z"/></svg>',
    right: '<svg viewBox="0 0 16 16"><path d="M5.5 3.2 11.4 8l-5.9 4.8z"/></svg>',
  };

  /* ToggleRow (TV and phone): the label, the On/Off pill. */
  function toggle(label, on, t, focused) {
    return '<div class="cr-row' + (focused ? ' f' : '') + '"><span class="cr-l">' + label + '</span><span class="cr-onp' + (on ? '' : ' off') + '">' + (on ? t.on : t.off) + '</span></div>';
  }

  /* The count row: a ToggleRow's box, the label, and − n + where the pill was. One focus target on a D-pad. */
  function countRow(f, t) {
    var B = f.dir === 'B' && f.focus;
    var lo = f.n <= C.MIN, hi = f.n >= C.MAX;
    var k = function (which, dis) {
      var cls = 'cr-k' + (dis ? ' dis' : '') + (f.pressed === which ? ' pr' : '');
      var glyph = B ? (which === 'fewer' ? G.left : G.right) : (which === 'fewer' ? G.minus : G.plus);
      return '<span class="' + cls + '" role="button" aria-label="' + (which === 'fewer' ? t.fewer : t.more) + '"' + (dis ? ' aria-disabled="true"' : '') + '><i>' + glyph + '</i></span>';
    };
    var num = '<span class="cr-num' + (f.typing ? ' field' : '') + '">' + f.n + '</span>';
    return '<div class="cr-row cnt' + (f.focus === 'count' ? ' f' : '') + (B ? ' dirB' : '') + '"><span class="cr-l">' + t.count + '</span>' +
      '<span class="cr-step">' + k('fewer', lo) + num + k('more', hi) + '</span></div>';
  }

  function statusbar() {
    return '<div class="statusbar"><span>9:41</span><span class="ic">' +
      '<svg width="17" height="12" viewBox="0 0 17 12" fill="currentColor"><rect x="0" y="7" width="3" height="5" rx="1"/><rect x="4.5" y="4.5" width="3" height="7.5" rx="1"/><rect x="9" y="2" width="3" height="10" rx="1"/><rect x="13.5" y="0" width="3" height="12" rx="1"/></svg>' +
      '<svg width="25" height="12" viewBox="0 0 25 12" fill="none"><rect x="1" y="1" width="20" height="10" rx="3" stroke="currentColor" stroke-opacity=".5"/><rect x="2.5" y="2.5" width="15" height="7" rx="1.5" fill="currentColor"/></svg>' +
      '</span></div>';
  }

  /* Gboard's number pad, as KeyboardType.Number opens it. */
  function keyboard() {
    var keys = [['1'], ['2'], ['3'], ['−', 'fn'], ['4'], ['5'], ['6'], ['␣', 'fn'], ['7'], ['8'], ['9'], ['⌫', 'fn'], [',', 'fn'], ['0'], ['.', 'fn'], ['✓', 'go']];
    return '<div class="cr-kb">' + keys.map(function (k) { return '<b' + (k[1] ? ' class="' + k[1] + '"' : '') + '>' + k[0] + '</b>'; }).join('') + '</div>';
  }

  window.COUNT_KIT = { G: G, toggle: toggle, countRow: countRow, statusbar: statusbar, keyboard: keyboard };
})();
