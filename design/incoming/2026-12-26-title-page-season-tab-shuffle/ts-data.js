/* ================================================================================================
   ts-data.js — what round 6 adds to round 5's data (tp-data.js and tn-data.js, loaded first and
   unchanged). One stand-in, invented:

     · a short series of 6 episodes in one season, so Shuffle is not drawn (R343 FR-5: 9 or more
       counted episodes). Three watched, S01E04 at 50 % of 44 min, so the primary reads
       Resume · S01E04 · 22 min left. No trailer; in Continue Watching, so it has More.

   Nordvest (2 seasons, 14 episodes, resuming S02E03) and Lundin og vinir (one season of 13) are
   round 5's, unchanged. No new string: Shuffle as a button is detail.shuffle, which ships.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP;
  var names = ['Kjølurin', 'Fyrsta lagið', 'Nøkur bord', 'Ribbini', 'Tjøra', 'Á sjónum'];
  var descs = [
    'An old boat-builder takes on one last apprentice, and one last hull.',
    'The keel is laid, and the apprentice learns why it must wait a winter.',
    'Planks come from a neighbour who has not spoken to the yard in years.',
    'The ribs go in, and so does an offer to buy the yard.',
    'Tar, rain, and a deadline the whole village has heard about.',
    'The boat goes into the water, with everyone watching from the quay.'
  ];
  var eps = names.map(function (n, i) {
    return { n: i + 1, title: n, mins: 44, desc: descs[i], pct: i < 3 ? 100 : i === 3 ? 50 : 0,
      air: new Date(Date.UTC(2025, 2, 4 + i * 7)).toISOString().slice(0, 10) };
  });
  S.SHORT = {
    id: 'short', pic: 'sea', kind: 'series', name: 'Bátasmiðjan', year: 2025, age: '7',
    genres: ['Drama'], imdb: null, logo: null,
    synopsis: 'Six evenings in a boat-builder’s yard on a small island, from the first plank to the launch.',
    seasons: [eps], next: null, trailer: false, inCW: true, inList: false, audio: true, subs: true,
    cast: [{ n: 'Jógvan Mikkelsen', r: 'Boat-builder' }, { n: 'Rannvá Dam', r: 'Apprentice' }, { n: 'Hans Poulsen', r: 'Neighbour' }],
    about: []
  };
  S.SHORT.audioL = [{ name: 'Faroese', cc: 'fo' }];
  S.SHORT.subsL = [{ name: 'Danish', cc: 'dk' }, { name: 'English', cc: 'gb' }];
  S.SHORT.total = 6; S.SHORT.watched = 3;
  S.SHORT.resume = { season: 1, ep: 4, title: names[3], left: 22, pct: 50 };
})();
