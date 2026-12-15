/* Ravilo localization — interface language per Jellyfin user (set in Jellystructure).
   Supported: English (en), Danish (da), Faroese (fo). window.t(key[, vars]) translates;
   window.setRaviloLang(code) switches; falls back to en for any missing key. */
(function () {
  const STR = {
    en: {
      /* R244 — phone player chrome (2026-09-16). No speed strings: playback speed
         was removed from the design entirely by owner decision the same day. */
      pl_subtitles: 'Subtitles', pl_episodes: 'Episodes', pl_next: 'Next', pl_lock: 'Lock', pl_guide: 'Guide',
      pl_locked_hint: 'Locked · hold to unlock', pl_rotate: 'Rotate to full screen',
      pl_fit: 'Fit', pl_fill: 'Fill', pl_play_now: 'Play now',
      pl_sub_size: 'Subtitle size', pl_size_s: 'Small', pl_size_m: 'Medium', pl_size_l: 'Large',
      pl_sub_size_note: 'Applies on this phone only.',
      /* R245 — casting. {device} is the Chromecast's own name, as the viewer named it. */
      cast_ready: 'Ready to play from your phone', cast_connecting: 'Connecting to {device}…',
      cast_connected: 'Casting to {device}', cast_reconnecting: 'Reconnecting to {device}…',
      cast_playing_on: 'Playing on {device}', cast_paused_on: 'Paused on {device}', cast_play_on: 'Play on {device}',
      cast_stop: 'Stop casting', cast_applies_on: 'Applies on {device}',
      cast_lost: 'Lost contact with {device}', cast_lost_sub: 'It may still be playing. Ravilo cannot reach it to check.',
      /* R299 · R270 as built — verbatim from the shipped i18n/en.json */
      cast_failed: '{device} couldn’t play this', cast_failed_sub: 'Try another title, or play it on this phone.', cast_play_here: 'Play on this phone', /* prospective R324 (speakers, research 2026-09-28 §7) — cast.play_on_phone reuses R299’s cast_play_here */ cast_speaker: 'Speaker', cast_take_over: 'Stop {app} and play here?', cast_take_over_sub: '{device} is playing {app}. Playing here stops it for whoever started it.', cast_still_playing: 'Still playing on {device}', cast_stop_room: 'Stop', cast_lyrics_on: 'Lyrics on {device}', cast_sheet_music: 'Play on…', cast_group: 'Speaker group', cast_busy_with: 'Busy · {app}', cast_speakers_ios: 'Speakers need the Android app for now',  screens_in_use: 'In use',
      cast_no_server: 'Can\u2019t reach your Ravilo server', cast_no_server_sub: 'Check that the server is on and try again from your phone.',
      srv_busy: 'The server is busy right now', srv_busy_sub: 'It will start as soon as it can.', cast_waiting: 'waiting {n} s',
      nav_top10: 'Top 10', request_fetch: 'Request', requesting: 'Requesting…', fetching: 'Fetching', in_library: '✓ In Library',
      watch_now: 'Watch Now', not_in_library: 'Not in your library yet', requested_via: 'Requested · fetching it now',
      in_queue: 'In queue', importing: 'Importing…', requested: 'Requested', failed: 'Failed', stalled: 'stalled', starting: 'starting', retry_fetch: 'Retry', watch_e1: 'Watch Now · E1',
      req_in_language: 'Request in…', req_change_language: 'Change language', req_waiting_for: 'Waiting for a {lang} release', req_in_progress: 'In progress', req_confirm_hint: 'Select confirms · Back cancels',
      upcoming: 'Airing soon', next_ep: 'Next episode', airs: 'airs', via_sonarr: 'Sonarr',
      top10_sub: 'Trending now · {region}', weeks_on: '{n} wks trending', new_this_week: 'New this week',
      why_trending: 'Why it’s trending', rank_in: '#{n} in {region}', views_week: '{v} this week', via_source: 'via {src}',
      nav_home: 'Home', nav_movies: 'Movies', nav_series: 'Series', nav_mylist: 'My List',
      play: 'Play', resume: 'Resume', more_info: 'More Info', trailer: 'Trailer',
      add_list: 'My List', close: 'Close', see_all: 'See all', next_episode: 'Next episode',
      channels: 'Channels & Collections', channels_sub: 'Configured in Jellystructure',
      more_like_this: 'More Like This', back_home: 'Home', channel: 'Channel',
      channel_sub: 'The same rows you love, filtered to {name}. Continue watching, newly added, and every genre — scoped to this channel.',
      row_continue: 'Continue Watching', row_new_movies: 'Newly Added Movies',
      row_new_series: 'Newly Added Series', row_newly_added: 'Newly Added',
      whos_watching: 'Who\u2019s watching?', switch_profile: 'Switch profile', add_user: 'Add user',
      admin: 'admin', kids: 'KIDS', cancel: 'Cancel', back: 'Back',
      profiles_hint: 'Signed-in users stay on this TV — switching is instant. Manage in Jellystructure.',
      add_title: 'Add a user',
      add_sub: 'On your phone or computer, open Jellystructure → Ravilo → Pair a TV and enter this code. The new user is added here and stays signed in.',
      waiting: 'Waiting for approval…', search_ph: 'Search…', signed_in_as: 'Signed in as {name}',
      lt_live_tv: 'Live TV', lt_live: 'LIVE', lt_on_now: 'On Now', lt_next: 'Next', lt_now: 'Now',
      lt_channels: 'channels', lt_from_jellyfin: 'guide updates automatically',
      lt_open_guide: 'Open TV Guide', lt_guide_sub: 'Browse every channel', lt_tv_guide: 'TV Guide',
      lt_all_channels: 'All channels', lt_channel: 'Channel', lt_now_next: 'Now / Next',
      lt_browse: 'browse', lt_tune: 'tune', lt_change_channel: 'change channel', lt_no_channel: 'No channel',
      br_genre: 'Genre', br_type: 'Type', br_maturity: 'Maturity', br_year: 'Year', br_watched: 'Watched',
      br_audio: 'Audio', br_channel: 'Channel', br_quality: 'Quality', br_sort: 'Sort', br_titles: 'titles', br_person: 'Cast or crew',
      br_s_added: 'Recently added', br_s_year: 'Release year', br_s_maturity: 'Maturity', br_s_imdb: 'IMDb rating',
      br_reset: 'Reset filters', br_pick_any: 'pick any', br_from_row: 'From "{row}"',
      br_seerr_more: 'More with {name} · request on Seerr',
      /* the person page's profile (the-person-page-shows-who-they-are.md FR-5, FR-7); More is the shipped music.more */
      pp_more: 'More', pp_close: 'Close', pp_born: 'Born {date}', pp_died: 'Died {date} (aged {age})',
      br_w_unwatched: 'Unwatched', br_w_inprogress: 'In progress', br_w_watched: 'Watched',
      br_t_film: 'Film', br_t_series: 'Series',
      br_from: 'From', br_to: 'Up to', br_any: 'Any', br_range_hint: '◂ ▸ adjust · OK done',
    },
    da: {
      /* R244 / R245 — drafts. Where a string already exists above, the existing
         wording wins; these were not reviewed by a Danish speaker. */
      pl_subtitles: 'Undertekster', pl_episodes: 'Afsnit', pl_next: 'Næste', pl_lock: 'Lås', pl_guide: 'Guide',
      pl_locked_hint: 'Låst · hold for at låse op', pl_rotate: 'Drej for fuld skærm',
      pl_fit: 'Tilpas', pl_fill: 'Udfyld', pl_play_now: 'Spil nu',
      pl_sub_size: 'Størrelse på undertekster', pl_size_s: 'Lille', pl_size_m: 'Mellem', pl_size_l: 'Stor',
      pl_sub_size_note: 'Gælder kun på denne telefon.',
      cast_ready: 'Klar til at spille fra din telefon', cast_connecting: 'Forbinder til {device}…',
      cast_connected: 'Caster til {device}', cast_reconnecting: 'Forbinder igen til {device}…',
      cast_playing_on: 'Spiller på {device}', cast_paused_on: 'Pauset på {device}', cast_play_on: 'Spil på {device}',
      cast_stop: 'Stop casting', cast_applies_on: 'Gælder på {device}',
      cast_lost: 'Mistede forbindelsen til {device}', cast_lost_sub: 'Den spiller måske stadig. Ravilo kan ikke nå den.',
      /* R299 · R270 as built — verbatim from the shipped i18n/da.json */
      cast_failed: '{device} kunne ikke afspille dette', cast_failed_sub: 'Prøv en anden titel, eller afspil den på denne telefon.', cast_play_here: 'Afspil på denne telefon', /* prospective R324 (speakers, research 2026-09-28 §7) — draft */ cast_speaker: 'Højttaler', cast_take_over: 'Stop {app} og afspil her?', cast_take_over_sub: '{device} afspiller {app}. Afspiller du her, stopper det for den, der startede det.', cast_still_playing: 'Spiller stadig på {device}', cast_stop_room: 'Stop', cast_lyrics_on: 'Sangtekst på {device}', cast_sheet_music: 'Afspil på…', cast_group: 'Højttalergruppe', cast_busy_with: 'Optaget · {app}', cast_speakers_ios: 'Højttalere kræver Android-appen indtil videre',  screens_in_use: 'Optaget',
      cast_no_server: 'Kan ikke nå din Ravilo-server', cast_no_server_sub: 'Tjek at serveren er tændt, og prøv igen fra din telefon.',
      srv_busy: 'Serveren er travl lige nu', srv_busy_sub: 'Den starter, så snart den kan.', cast_waiting: 'venter {n} s',
      br_genre: 'Genre', br_type: 'Type', br_maturity: 'Aldersgrænse', br_year: 'Årti', br_watched: 'Set',
      br_audio: 'Lyd', br_channel: 'Kanal', br_quality: 'Kvalitet', br_sort: 'Sortér', br_titles: 'titler', br_person: 'Medvirkende',
      br_s_added: 'Senest tilføjet', br_s_year: 'Udgivelsesår', br_s_maturity: 'Aldersgrænse', br_s_imdb: 'IMDb-bedømmelse',
      br_reset: 'Nulstil filtre', br_pick_any: 'vælg frit', br_from_row: 'Fra "{row}"',
      br_seerr_more: 'Mere med {name} · anmod på Seerr',
      pp_more: 'Mere', pp_close: 'Luk', pp_born: 'Født {date}', pp_died: 'Død {date} ({age} år)',
      br_w_unwatched: 'Ikke set', br_w_inprogress: 'I gang', br_w_watched: 'Set',
      br_t_film: 'Film', br_t_series: 'Serie',
      br_from: 'Fra', br_to: 'Op til', br_any: 'Alle', br_range_hint: '◂ ▸ justér · OK bekræft',
      nav_top10: 'Top 10', request_fetch: 'Anmod', requesting: 'Anmoder…', fetching: 'Henter', in_library: '✓ I biblioteket',
      watch_now: 'Se nu', not_in_library: 'Ikke i dit bibliotek endnu', requested_via: 'Anmodet · henter den nu',
      in_queue: 'I kø', importing: 'Lægger ind…', requested: 'Anmodet', failed: 'Mislykkedes', stalled: 'gået i stå', starting: 'starter', retry_fetch: 'Prøv igen', watch_e1: 'Se nu · E1',
      req_in_language: 'Anmod på…', req_change_language: 'Skift sprog', req_waiting_for: 'Venter på en {lang}-udgivelse', req_in_progress: 'I gang', req_confirm_hint: 'Vælg bekræfter · Tilbage annullerer',
      upcoming: 'Kommer snart', next_ep: 'Næste afsnit', airs: 'sendes', via_sonarr: 'Sonarr',
      top10_sub: 'Populært nu · {region}', weeks_on: '{n} uger på listen', new_this_week: 'Ny i denne uge',
      why_trending: 'Hvorfor den er populær', rank_in: '#{n} i {region}', views_week: '{v} i denne uge', via_source: 'via {src}',
      nav_home: 'Hjem', nav_movies: 'Film', nav_series: 'Serier', nav_mylist: 'Min liste',
      play: 'Afspil', resume: 'Forts\u00e6t', more_info: 'Mere info', trailer: 'Trailer',
      add_list: 'Min liste', close: 'Luk', see_all: 'Se alle', next_episode: 'N\u00e6ste afsnit',
      channels: 'Kanaler & samlinger', channels_sub: 'Konfigureret i Jellystructure',
      more_like_this: 'Mere som dette', back_home: 'Hjem', channel: 'Kanal',
      channel_sub: 'De samme r\u00e6kker, filtreret til {name}. Forts\u00e6t med at se, nyligt tilf\u00f8jet og alle genrer — afgr\u00e6nset til denne kanal.',
      row_continue: 'Forts\u00e6t med at se', row_new_movies: 'Nye film',
      row_new_series: 'Nye serier', row_newly_added: 'Nye tilf\u00f8jelser',
      whos_watching: 'Hvem ser med?', switch_profile: 'Skift profil', add_user: 'Tilf\u00f8j bruger',
      admin: 'admin', kids: 'B\u00d8RN', cancel: 'Annuller', back: 'Tilbage',
      profiles_hint: 'Tilmeldte brugere bliver p\u00e5 dette tv — skift er \u00f8jeblikkeligt. Administr\u00e9r i Jellystructure.',
      add_title: 'Tilf\u00f8j en bruger',
      add_sub: 'P\u00e5 din telefon eller computer skal du \u00e5bne Jellystructure → Ravilo → Par et tv og indtaste denne kode. Den nye bruger tilf\u00f8jes her og forbliver logget ind.',
      waiting: 'Venter p\u00e5 godkendelse…', search_ph: 'S\u00f8g…', signed_in_as: 'Logget ind som {name}',
      lt_live_tv: 'Live TV', lt_live: 'LIVE', lt_on_now: 'Nu', lt_next: 'N\u00e6ste', lt_now: 'Nu',
      lt_channels: 'kanaler', lt_from_jellyfin: 'guiden opdateres automatisk',
      lt_open_guide: '\u00c5bn tv-guide', lt_guide_sub: 'Gennemse alle kanaler', lt_tv_guide: 'TV-guide',
      lt_all_channels: 'Alle kanaler', lt_channel: 'Kanal', lt_now_next: 'Nu / N\u00e6ste',
      lt_browse: 'gennemse', lt_tune: 'stil ind', lt_change_channel: 'skift kanal', lt_no_channel: 'Ingen kanal',
    },
    fo: {
      /* R244 / R245 — drafts, not reviewed by a Faroese speaker. */
      pl_subtitles: 'Undirtekstir', pl_episodes: 'Partar', pl_next: 'Næsti', pl_lock: 'Læs', pl_guide: 'Skrá',
      pl_locked_hint: 'Stongt · trýst og hald til at lata upp', pl_rotate: 'Vend fyri fullan skerm',
      pl_fit: 'Tilpassa', pl_fill: 'Fyll', pl_play_now: 'Spæl nú',
      pl_sub_size: 'Stødd á undirtekstum', pl_size_s: 'Lítil', pl_size_m: 'Miðal', pl_size_l: 'Stór',
      pl_sub_size_note: 'Virkar bert á hesi telefonini.',
      cast_ready: 'Klárt at spæla frá telefonini', cast_connecting: 'Sambindur við {device}…',
      cast_connected: 'Cast til {device}', cast_reconnecting: 'Sambindur aftur við {device}…',
      cast_playing_on: 'Spælir á {device}', cast_paused_on: 'Steðgað á {device}', cast_play_on: 'Spæl á {device}',
      cast_stop: 'Steðga casting', cast_applies_on: 'Virkar á {device}',
      cast_lost: 'Missti sambandið við {device}', cast_lost_sub: 'Sjónvarpið spælir kanska enn. Ravilo kann ikki ná tí.',
      /* R299 · R270 as built — verbatim from the shipped i18n/fo.json */
      cast_failed: '{device} kundi ikki spæla hetta', cast_failed_sub: 'Royn ein annan heiti, ella spæl tað á hesi telefonini.', cast_play_here: 'Spæl á hesi telefonini', /* prospective R324 (speakers, research 2026-09-28 §7) — draft */ cast_speaker: 'Hátalari', cast_take_over: 'Steðga {app} og spæl her?', cast_take_over_sub: '{device} spælir {app}. Spælir tú her, steðgar tað fyri tann, ið byrjaði tað.', cast_still_playing: 'Spælir enn á {device}', cast_stop_room: 'Steðga', cast_lyrics_on: 'Sangtekstur á {device}', cast_sheet_music: 'Spæl á…', cast_group: 'Hátalarabólkur', cast_busy_with: 'Upptikið · {app}', cast_speakers_ios: 'Hátalarar krevja Android-appina fyri tað mundi',  screens_in_use: 'Upptikið',
      cast_no_server: 'Kann ikki ná Ravilo-ambætaranum', cast_no_server_sub: 'Kanna um ambætarin er á, og royn aftur frá telefonini.',
      srv_busy: 'Ambætarin hevur mikið at gera nú', srv_busy_sub: 'Byrjar, so skjótt sum gjørligt.', cast_waiting: 'bíðar {n} s',
      br_genre: 'Sjangra', br_type: 'Slag', br_maturity: 'Aldursmark', br_year: 'Áratíggju', br_watched: 'Sætt',
      br_audio: 'Ljóð', br_channel: 'Savn', br_quality: 'Góðska', br_sort: 'Raða', br_titles: 'heiti', br_person: 'Leikarar',
      br_s_added: 'Nýliga lagt afturat', br_s_year: 'Útgávuár', br_s_maturity: 'Aldursmark', br_s_imdb: 'IMDb-meting',
      br_reset: 'Strika filtur', br_pick_any: 'vel frítt', br_from_row: 'Úr "{row}"',
      br_seerr_more: 'Meira við {name} · bið á Seerr',
      /* f. and d.: føddur / deyður take the person's gender, which the page does not know (FR-2.3) */
      pp_more: 'Meira', pp_close: 'Lat aftur', pp_born: 'f. {date}', pp_died: 'd. {date} ({age} ár)',
      br_w_unwatched: 'Ikki sætt', br_w_inprogress: 'Í gongd', br_w_watched: 'Sætt',
      br_t_film: 'Filmur', br_t_series: 'Røð',
      br_from: 'Frá', br_to: 'Upp til', br_any: 'Einki mark', br_range_hint: '◂ ▸ broyt · OK liðugt',
      nav_top10: 'Top 10', request_fetch: 'Bið um', requesting: 'Biður…', fetching: 'Heintar', in_library: '✓ Í savninum',
      watch_now: 'Hygg nú', not_in_library: 'Ikki í savninum enn', requested_via: 'Biðið · heintar hana nú',
      in_queue: 'Í røð', importing: 'Leggur inn…', requested: 'Umbiðið', failed: 'Miseydnaðist', stalled: 'steðgað', starting: 'byrjar', retry_fetch: 'Royn aftur', watch_e1: 'Sígj nú · E1',
      req_in_language: 'Bið um á…', req_change_language: 'Broyt mál', req_waiting_for: 'Bíðar eftir {lang} útgávu', req_in_progress: 'Í gongd', req_confirm_hint: 'Vel váttar · Aftur avlýsir',
      upcoming: 'Kemur skjótt', next_ep: 'Næsti partur', airs: 'verður sendur', via_sonarr: 'Sonarr',
      top10_sub: 'Vinsælt nú · {region}', weeks_on: '{n} vikur á listanum', new_this_week: 'Nýtt hesa viku',
      why_trending: 'Hví tað er vinsælt', rank_in: '#{n} í {region}', views_week: '{v} hesa viku', via_source: 'via {src}',
      nav_home: 'Heim', nav_movies: 'Filmar', nav_series: 'Seriur', nav_mylist: 'M\u00edn listi',
      play: 'Spæl', resume: 'Halt fram', more_info: 'Meira kunning', trailer: 'Trailer',
      add_list: 'M\u00edn listi', close: 'Lat aftur', see_all: 'S\u00ed alt', next_episode: 'N\u00e6sti partur',
      channels: 'R\u00e1sir & savn', channels_sub: 'Sett upp \u00ed Jellystructure',
      more_like_this: 'Meira líkt hesum', back_home: 'Heim', channel: 'Savn',
      channel_sub: 'Somu r\u00f8\u00f0irnar, sila\u00f0ar til {name}. Hald fram, n\u00fdtt og allir sjangrar — avmarka\u00f0 til hesa r\u00e1s.',
      row_continue: 'Halt fram at síggja', row_new_movies: 'Nýggjir filmar',
      row_new_series: 'Nýggjar seriur', row_newly_added: 'N\u00fdtt \u00ed savninum',
      whos_watching: 'Hv\u00f8r s\u00e6r?', switch_profile: 'Skift vanga', add_user: 'Legg til brúkara',
      admin: 'admin', kids: 'B\u00d8RN', cancel: 'Angra', back: 'Aftur',
      profiles_hint: 'Innrita\u00f0ir br\u00fakarar ver\u00f0a verandi \u00e1 hesum sj\u00f3nvarpi — skift er beinanvegin. Stj\u00f3rna \u00ed Jellystructure.',
      add_title: 'Legg afturat brúkara',
      add_sub: 'Á fartelefon ella telduni: opna Jellystructure → Ravilo → Para sj\u00f3nvarp og skriva henda kotu. N\u00fdggi br\u00fakarin ver\u00f0ur lagdur afturat her.',
      waiting: 'B\u00ed\u00f0ar eftir g\u00f3\u00f0kenning…', search_ph: 'Leita…', signed_in_as: 'Innrita\u00f0/ur sum {name}',
      lt_live_tv: 'Beinlei\u00f0is', lt_live: 'BEINLEI\u00d0IS', lt_on_now: 'Beinlei\u00f0is n\u00fa', lt_next: 'N\u00e6st', lt_now: 'N\u00fa',
      lt_channels: 'r\u00e1sir', lt_from_jellyfin: 'skr\u00e1in dagf\u00f8rist sj\u00e1lvvirkandi',
      lt_open_guide: 'Lat upp sj\u00f3nvarpsskr\u00e1', lt_guide_sub: 'S\u00ed allar r\u00e1sir', lt_tv_guide: 'Sj\u00f3nvarpsskr\u00e1',
      lt_all_channels: 'Allar r\u00e1sir', lt_channel: 'R\u00e1s', lt_now_next: 'N\u00fa / N\u00e6st',
      lt_browse: 'kaga', lt_tune: 'stilla', lt_change_channel: 'skift r\u00e1s', lt_no_channel: 'Eingin r\u00e1s',
    },
  };
  // tidy a couple of placeholder-y fo strings that slipped (keep clean fallbacks)
  STR.fo.play = 'Sp\u00e6l';
  STR.fo.row_continue = 'Hald fram';

  // ---- R221: genre row on the media detail ----
  Object.assign(STR.en, { genre_one: 'Genre', genre_many: 'Genres' });
  Object.assign(STR.da, { genre_one: 'Genre', genre_many: 'Genrer' });
  Object.assign(STR.fo, { genre_one: 'Sjangur', genre_many: 'Sjangrar' });

  // ---- R222: per-device slow-start note. Three strings, split so the lead sentence can be
  // emphasised structurally instead of with markup inside a translatable string. ----
  Object.assign(STR.en, { slow_lead: 'Slow to start on {device}.', slow_tail_expected: 'Give it a moment after you press play.',
    slow_tail_measured: 'The last few times it took about {n} seconds.', this_tv: 'this TV', this_phone: 'this phone' });
  Object.assign(STR.da, { slow_lead: 'Langsom at starte p\u00e5 {device}.', slow_tail_expected: 'Giv den et \u00f8jeblik, n\u00e5r du trykker afspil.',
    slow_tail_measured: 'De sidste par gange tog det omkring {n} sekunder.', this_tv: 'dette tv', this_phone: 'denne telefon' });
  Object.assign(STR.fo, { slow_lead: 'Seint at byrja \u00e1 {device}.', slow_tail_expected: 'Gev t\u00ed eitt eygnabrag\u00f0, t\u00e1 t\u00fa tr\u00fdstir sp\u00e6l.',
    slow_tail_measured: 'Seinastu fer\u00f0irnar t\u00f3k ta\u00f0 uml\u00ed\u00f0 {n} sekund.', this_tv: 'hesum sj\u00f3nvarpinum', this_phone: 'hesi telefonini' });

  // ---- Focus detail (the plate) + the detail page's About section. ----
  Object.assign(STR.en, {
    fd_audio: 'Audio', fd_subs: 'Subs', fd_nodesc: 'No description yet', fd_min_left: '{n} min left',
    about: 'About', about_sub: 'From your library \u00b7 scanned by Jellystructure',
    fact_runtime: 'Runtime', fact_per_ep: '{n} min per episode', fact_min: '{n} min',
    fact_first_aired: 'First aired', fact_released: 'Released', fact_director: 'Director',
    fact_network: 'Network', fact_studio: 'Studio', fact_country: 'Country',
    fact_language: 'Original language', fact_seasons: 'Seasons', fact_seasons_v: '{s} \u00b7 {n} episodes',
    fact_added: 'In your library since',
  });
  Object.assign(STR.da, {
    fd_audio: 'Lyd', fd_subs: 'Undertekst', fd_nodesc: 'Ingen beskrivelse endnu', fd_min_left: '{n} min tilbage',
    about: 'Om', about_sub: 'Fra dit bibliotek \u00b7 skannet af Jellystructure',
    fact_runtime: 'L\u00e6ngde', fact_per_ep: '{n} min pr. afsnit', fact_min: '{n} min',
    fact_first_aired: 'F\u00f8rst vist', fact_released: 'Udgivet', fact_director: 'Instrukt\u00f8r',
    fact_network: 'Kanal', fact_studio: 'Studie', fact_country: 'Land',
    fact_language: 'Originalsprog', fact_seasons: 'S\u00e6soner', fact_seasons_v: '{s} \u00b7 {n} afsnit',
    fact_added: 'I dit bibliotek siden',
  });
  Object.assign(STR.fo, {
    fd_audio: 'Lj\u00f3\u00f0', fd_subs: 'Undirtekst', fd_nodesc: 'Eingin lýsing enn', fd_min_left: '{n} min eftir',
    about: 'Um', about_sub: '\u00dar t\u00ednum savni \u00b7 skanna\u00f0 av Jellystructure',
    fact_runtime: 'Longd', fact_per_ep: '{n} min hv\u00f8rt part', fact_min: '{n} min',
    fact_first_aired: 'Fyrst v\u00edst', fact_released: '\u00datgivi\u00f0', fact_director: 'Leikstj\u00f3ri',
    fact_network: 'R\u00e1s', fact_studio: 'Studio', fact_country: 'Land',
    fact_language: 'Upprunam\u00e1l', fact_seasons: 'Seasonir', fact_seasons_v: '{s} \u00b7 {n} pettir',
    fact_added: '\u00cd t\u00ednum savni s\u00ed\u00f0an',
  });

  // ---- R343 — Reset progress + Shuffle on a series (direction B). da/fo are drafts. ----
  Object.assign(STR.en, { shuffle: 'Shuffle', shuffle_next: 'Next · shuffled', all_watched: 'All {n} episodes watched',
    reset_progress: 'Reset progress', reset_confirm: 'Press again · all {n} back to unwatched', reset_done: 'Progress reset · S01E01 is up next' });
  Object.assign(STR.da, { shuffle: 'Bland', shuffle_next: 'Næste · blandet', all_watched: 'Alle {n} afsnit set',
    reset_progress: 'Nulstil', reset_confirm: 'Tryk igen · alle {n} bliver usete', reset_done: 'Nulstillet · S01E01 er næste' });
  Object.assign(STR.fo, { shuffle: 'Blanda', shuffle_next: 'Næsti · blandað', all_watched: 'Allir {n} partarnir sæddir',
    reset_progress: 'Nullstilla', reset_confirm: 'Trýst aftur · allir {n} verða ósæddir', reset_done: 'Nullstilla · S01E01 er næstur' });

  // ---- music editions (owner 2026-10-04). da/fo are drafts. ----
  Object.assign(STR.en, { 'ed.play_album': 'Play album', 'ed.play_extras': 'Play album + extras', 'ed.extras': 'Extras · {e}', 'ed.n_extra': '+ {n} extra', 'ed.n_extras': '+ {n} extras', 'ed.bonus': 'Bonus',
    'ed.singles': 'Singles & B-sides', 'ed.n_bsides': '{n} B-sides', 'ed.one_bside': '1 B-side', 'ed.show': 'Show', 'ed.hide': 'Hide', 'ed.from_single': 'from {s} (single)', 'ed.single_from': 'Single from {a}',
    'ed.also_on': 'Also on {n} releases', 'ed.also_on_one': 'Also on 1 release', 'ed.sub_album': '{n} songs · the official order', 'ed.sub_extras': '{n} songs · extras, then the B-sides', 'ed.under': '{n} singles live under their album', 'ed.album': 'Album', 'ed.more_play': 'More ways to play' });
  Object.assign(STR.da, { 'ed.play_album': 'Afspil album', 'ed.play_extras': 'Afspil album + ekstra', 'ed.extras': 'Ekstra · {e}', 'ed.n_extra': '+ {n} ekstra', 'ed.n_extras': '+ {n} ekstra', 'ed.bonus': 'Bonus',
    'ed.singles': 'Singler og B-sider', 'ed.n_bsides': '{n} B-sider', 'ed.one_bside': '1 B-side', 'ed.show': 'Vis', 'ed.hide': 'Skjul', 'ed.from_single': 'fra {s} (single)', 'ed.single_from': 'Single fra {a}',
    'ed.also_on': 'Også på {n} udgivelser', 'ed.also_on_one': 'Også på 1 udgivelse', 'ed.sub_album': '{n} sange · den officielle rækkefølge', 'ed.sub_extras': '{n} sange · ekstra, så B-siderne', 'ed.under': '{n} singler ligger under deres album', 'ed.album': 'Album', 'ed.more_play': 'Flere måder at afspille' });
  Object.assign(STR.fo, { 'ed.play_album': 'Spæl fløgu', 'ed.play_extras': 'Spæl fløgu + eyka', 'ed.extras': 'Eyka · {e}', 'ed.n_extra': '+ {n} eyka', 'ed.n_extras': '+ {n} eyka', 'ed.bonus': 'Bonus',
    'ed.singles': 'Singlar og B-síður', 'ed.n_bsides': '{n} B-síður', 'ed.one_bside': '1 B-síða', 'ed.show': 'Vís', 'ed.hide': 'Fjal', 'ed.from_single': 'úr {s} (single)', 'ed.single_from': 'Single úr {a}',
    'ed.also_on': 'Eisini á {n} útgávum', 'ed.also_on_one': 'Eisini á 1 útgávu', 'ed.sub_album': '{n} løg · tann almenna raðfylgjan', 'ed.sub_extras': '{n} løg · eyka, síðan B-síðurnar', 'ed.under': '{n} singlar liggja undir fløgu síni', 'ed.album': 'Fløga', 'ed.more_play': 'Fleiri hættir at spæla' });

  // ---- music-play-all v3 (2026-10-22). da/fo are drafts; music.from_srch has no da/fo yet (falls back to en). ----
  Object.assign(STR.en, { 'music.shuffle_all': 'Shuffle all', 'music.capped': 'Playing {shown} of {total} songs', 'music.from_lib': 'Your library', 'music.from_srch': 'Search "{q}"' });
  Object.assign(STR.da, { 'music.shuffle_all': 'Bland alle', 'music.capped': 'Afspiller {shown} af {total} sange', 'music.from_lib': 'Dit bibliotek' });
  Object.assign(STR.fo, { 'music.shuffle_all': 'Blanda øll', 'music.capped': 'Spælir {shown} av {total} sangum', 'music.from_lib': 'Títt savn' });

  // ---- song versions (owner 2026-10-01: A · words, in jellystructure and Ravilo). The chip shows the short name. da/fo are drafts. ----
  Object.assign(STR.en, { 'ver.aria': 'Version:', 'ver.live': 'Live', 'ver.demo': 'Demo', 'ver.remix': 'Remix', 'ver.instrumental': 'Instrumental', 'ver.cover': 'Cover',
    'ver.acoustic': 'Acoustic', 'ver.edit': 'Edit', 'ver.alternate': 'Alternate', 'ver.session': 'Session' });
  Object.assign(STR.da, { 'ver.aria': 'Version:', 'ver.live': 'Live', 'ver.demo': 'Demo', 'ver.remix': 'Remix', 'ver.instrumental': 'Instrumental', 'ver.cover': 'Cover',
    'ver.acoustic': 'Akustisk', 'ver.edit': 'Edit', 'ver.alternate': 'Alternativ', 'ver.session': 'Session' });
  Object.assign(STR.fo, { 'ver.aria': 'Útgáva:', 'ver.live': 'Live', 'ver.demo': 'Demo', 'ver.remix': 'Remix', 'ver.instrumental': 'Instrumentalt', 'ver.cover': 'Cover',
    'ver.acoustic': 'Akustiskt', 'ver.edit': 'Edit', 'ver.alternate': 'Annað tak', 'ver.session': 'Session' });

  // ---- watched-state (R07) ----
  Object.assign(STR.en, {
    mark_watched: 'Mark Watched', watched: 'Watched', play_again: 'Play Again',
    mark_all_watched: 'Mark all watched', mark_all_unwatched: 'Mark all unwatched',
    watched_of: '{w} of {n} watched',
    toast_marked_watched: '\u2713 Marked watched',
    toast_marked_unwatched: 'Marked unwatched',
  });
  Object.assign(STR.da, {
    mark_watched: 'Mark\u00e9r som set', watched: 'Set', play_again: 'Afspil igen',
    mark_all_watched: 'Mark\u00e9r alle som set', mark_all_unwatched: 'Mark\u00e9r alle som uset',
    watched_of: '{w} af {n} set',
    toast_marked_watched: '\u2713 Markeret som set',
    toast_marked_unwatched: 'Markeret som uset',
  });
  // ---- Profile menu + Discover tabs (nav restructure) ----
  Object.assign(STR.en, { nav_discover: 'Discover', pm_switch: 'Switch', pm_continue: 'Continue Watching', pm_settings: 'Settings', pm_unpair: 'Unpair this TV', seg_coming: 'Coming Soon', seg_request: 'Request', request_sub: 'Browse the catalogue and request what is missing', search_seerr: 'Search Seerr' });
  Object.assign(STR.da, { nav_discover: 'Opdag', pm_switch: 'Skift', pm_continue: 'Fortsæt', pm_settings: 'Indstillinger', pm_unpair: 'Frakobl dette TV', seg_coming: 'Kommende', seg_request: 'Anmod', request_sub: 'Gennemse kataloget og anmod om det, der mangler', search_seerr: 'Søg i Seerr' });
  Object.assign(STR.fo, { nav_discover: 'Uppdaga', pm_switch: 'Skift', pm_continue: 'Hald fram', pm_settings: 'Stillingar', pm_unpair: 'Loys hetta sjónvarpið', seg_coming: 'Komandi skjótt', seg_request: 'Umbøn', request_sub: 'Kaga í savninum og bið um tað, sum vantar', search_seerr: 'Leita í Seerr' });

  // ---- Upcoming calendar ----
  Object.assign(STR.en, {
    nav_upcoming: 'Coming Soon', upcoming_sub: 'New episodes & movie premieres, coming soon',
    up_today: 'Today', up_tomorrow: 'Tomorrow', up_all: 'All', up_series: 'Series', up_movies: 'Movies',
    up_release: '{n} release', up_releases: '{n} releases', up_nothing: 'Nothing scheduled',
    up_airs_in: 'Airs in {n} days', up_airs_today: 'Airs today', up_airs_tomorrow: 'Airs tomorrow',
    up_schedule: 'Schedule', up_airdate: 'Air date', up_airtime: 'Air time', up_release_type: 'Release',
    up_network: 'Network', up_studio: 'Studio', up_monitored: 'Monitored', up_unmonitored: 'Not monitored',
    up_quality: 'Quality', up_arriving: 'Arriving soon', up_episode: 'Episode', up_movie: 'Movie', up_new_episode: 'New episode', up_premiere: 'Premiere', up_reldate: 'Release date',
  });
  Object.assign(STR.da, {
    nav_upcoming: 'Kommende', upcoming_sub: 'Nye afsnit & filmpremierer, kommer snart',
    up_episode: 'Afsnit', up_movie: 'Film', up_new_episode: 'Nyt afsnit', up_premiere: 'Premiere', up_arriving: 'Kommer snart', up_reldate: 'Udgivelsesdato', up_quality: 'Kvalitet',
    up_today: 'I dag', up_tomorrow: 'I morgen', up_all: 'Alle', up_series: 'Serier', up_movies: 'Film',
    up_airs_today: 'Sendes i dag', up_airs_tomorrow: 'Sendes i morgen', up_airs_in: 'Sendes om {n} dage',
    set_reminder: 'Mind mig', go_to_series: 'G\u00e5 til serie',
  });
  Object.assign(STR.fo, {
    nav_upcoming: 'Komandi', upcoming_sub: 'Nýggjar tættir & filmar, koma skjótt',
    up_episode: 'Partur', up_movie: 'Filmur', up_new_episode: 'Nýggjur partur', up_premiere: 'Frumsýning', up_arriving: 'Kemur skjótt', up_reldate: 'Útgevudato', up_quality: 'Góðska',
    up_today: '\u00cd dag', up_tomorrow: '\u00cd morgin', up_all: 'Alt', up_series: 'Seriur', up_movies: 'Filmar',
    up_airs_today: 'Kemur út í dag', up_airs_tomorrow: 'Kemur út í morgin', up_airs_in: 'Kemur út um {n} dagar',
    set_reminder: 'Minn meg', go_to_series: 'Far til s\u00f8gu',
  });

  Object.assign(STR.fo, {
    mark_watched: 'Merk sum s\u00e6tt', watched: 'S\u00e6tt', play_again: 'Sp\u00e6l aftur',
    mark_all_watched: 'Merk \u00f8ll sum s\u00e6dd', mark_all_unwatched: 'Merk \u00f8ll sum \u00f3s\u00e6dd',
    watched_of: '{w} av {n} s\u00e6dd',
    toast_marked_watched: '\u2713 Merkt sum s\u00e6tt',
    toast_marked_unwatched: 'Merkt sum \u00f3s\u00e6tt',
  });

  // ---- Upcoming: available + missing/overdue ----
  Object.assign(STR.en, {
    up_available: 'Already available', up_missing: 'Missing', up_due: 'Was due',
    up_missing_title: 'Missing from your library', up_missing_sub: 'Released, but not downloaded yet',
    up_aired_ago: 'Aired {n} days ago', up_released_ago: 'Released {n} days ago',
    up_aired_yest: 'Aired yesterday', up_released_yest: 'Released yesterday',
  });
  Object.assign(STR.da, {
    up_available: 'Allerede tilg\u00e6ngelig', up_missing: 'Mangler',
    up_missing_title: 'Mangler i dit bibliotek', up_missing_sub: 'Udgivet, men ikke hentet endnu',
    up_aired_ago: 'Sendt for {n} dage siden', up_released_ago: 'Udgivet for {n} dage siden',
    up_aired_yest: 'Sendt i g\u00e5r', up_released_yest: 'Udgivet i g\u00e5r',
  });
  Object.assign(STR.fo, {
    up_available: 'Longu t\u00f8kt', up_missing: 'Manglar', up_due: 'Skuldi komi\u00f0',
    up_missing_title: 'Manglar í savninum tínum', up_missing_sub: 'Givi\u00f0 \u00fat, men ikki heinta\u00f0 enn',
    up_aired_ago: 'Kom út fyri {n} døgum síðan', up_released_ago: 'Varð útgivið fyri {n} døgum síðan',
    up_aired_yest: 'Sent \u00ed gj\u00e1r', up_released_yest: 'Givi\u00f0 \u00fat \u00ed gj\u00e1r',
  });

  Object.assign(STR.en, { language: 'Language', settings: 'Settings', theme: 'Theme', unpair: 'Unpair this TV', unpair_desc: 'Signs out every user and removes this TV\u2019s pairing.', toast_unpaired: '\u2713 This TV has been unpaired', unpair_confirm: 'Unpair this TV?', unpair_yes: 'Yes, unpair' });
  Object.assign(STR.da, { language: 'Sprog', settings: 'Indstillinger', theme: 'Tema', unpair: 'Fjern parring', unpair_desc: 'Logger alle brugere ud og fjerner dette tv\u2019s parring.', toast_unpaired: '\u2713 Dette tv er blevet fjernet', unpair_confirm: 'Fjern parring?', unpair_yes: 'Ja, fjern parring' });
  Object.assign(STR.fo, { language: 'M\u00e1l', settings: 'Stillingar', theme: 'Tema', unpair: 'Avpara sj\u00f3nvarp', unpair_desc: 'Ritar allar br\u00fakarar \u00fat og strikar parringina \u00e1 hesum sj\u00f3nvarpi.', toast_unpaired: '\u2713 Hetta sj\u00f3nvarpi\u00f0 er avpara\u00f0', unpair_confirm: 'Avpara sj\u00f3nvarp?', unpair_yes: 'Ja, avpara' });

  // ---- Account: change your own password (all platforms) + profile photo (phone/web only).
  //      The TV renders a photo but never offers to change one, so it needs no photo copy
  //      beyond what the phone screens use — those strings live here so all three
  //      languages stay in one place, per R180's ship-fully-translated rule. ----
  Object.assign(STR.en, {
    account: 'Account', pm_profile: 'Your profile', profile_title: 'Your profile',
    pw_change: 'Change password', pw_title: 'Change your password',
    pw_sub: 'You\u2019ll need the new one the next time you sign in on any device.',
    pw_cur: 'Current password', pw_new: 'New password', pw_rep: 'Repeat new password',
    pw_save: 'Save password', pw_busy: 'Saving\u2026', pw_ok: 'Password changed.',
    pw_err_cur: 'Enter your current password.', pw_err_new: 'Use at least 6 characters.',
    pw_err_rep: 'The two new passwords don\u2019t match.', pw_err_wrong: 'That current password isn\u2019t right.',
    photo_title: 'Your photo', photo_sub: 'Shows on every device you watch on \u2014 including the TV.',
    photo_choose: 'Choose a photo', photo_camera: 'Take a photo', photo_drop: 'or drop an image here',
    photo_remove: 'Remove photo',
    photo_saved: 'Photo updated.', photo_removed: 'Photo removed \u2014 back to your initials.',
  });
  Object.assign(STR.da, {
    account: 'Konto', pm_profile: 'Din profil', profile_title: 'Din profil',
    pw_change: 'Skift adgangskode', pw_title: 'Skift din adgangskode',
    pw_sub: 'Du skal bruge den nye, n\u00e6ste gang du logger ind p\u00e5 en enhed.',
    pw_cur: 'Nuv\u00e6rende adgangskode', pw_new: 'Ny adgangskode', pw_rep: 'Gentag ny adgangskode',
    pw_save: 'Gem adgangskode', pw_busy: 'Gemmer\u2026', pw_ok: 'Adgangskoden er skiftet.',
    pw_err_cur: 'Indtast din nuv\u00e6rende adgangskode.', pw_err_new: 'Brug mindst 6 tegn.',
    pw_err_rep: 'De to nye adgangskoder er ikke ens.', pw_err_wrong: 'Den nuv\u00e6rende adgangskode er ikke rigtig.',
    photo_title: 'Dit billede', photo_sub: 'Vises p\u00e5 alle de enheder, du ser p\u00e5 \u2014 ogs\u00e5 tv\u2019et.',
    photo_choose: 'V\u00e6lg et billede', photo_camera: 'Tag et billede', photo_drop: 'eller tr\u00e6k et billede herind',
    photo_remove: 'Fjern billede',
    photo_saved: 'Billedet er opdateret.', photo_removed: 'Billedet er fjernet \u2014 tilbage til dine initialer.',
  });
  Object.assign(STR.fo, {
    account: 'Kontu', pm_profile: 'T\u00edn vangamynd', profile_title: 'T\u00edn vangamynd',
    pw_change: 'Skift loyniord', pw_title: 'Skift t\u00edtt loyniord',
    pw_sub: 'T\u00fa skalt br\u00faka ta\u00f0 n\u00fdggja n\u00e6stu fer\u00f0, t\u00fa ritar inn \u00e1 einum t\u00f3li.',
    pw_cur: 'Verandi loyniord', pw_new: 'N\u00fdtt loyniord', pw_rep: 'Endurtak n\u00fdtt loyniord',
    pw_save: 'Var\u00f0geym loyniord', pw_busy: 'Var\u00f0geymir\u2026', pw_ok: 'Loyniordi\u00f0 er skift.',
    pw_err_cur: 'Skriva t\u00edtt verandi loyniord.', pw_err_new: 'Br\u00faka minst 6 t\u00f8kn.',
    pw_err_rep: 'Tey tvey n\u00fdggju loyniord\u00f0 eru ikki eins.', pw_err_wrong: 'Ta\u00f0 verandi loyniordi\u00f0 er skeivt.',
    photo_title: 'T\u00edn mynd', photo_sub: 'S\u00fdnist \u00e1 \u00f8llum teimum t\u00f3lum, t\u00fa hyggur \u00e1 \u2014 eisini sj\u00f3nvarpinum.',
    photo_choose: 'Vel eina mynd', photo_camera: 'Tak eina mynd', photo_drop: 'ella drag eina mynd higar',
    photo_remove: 'Tak myndina av',
    photo_saved: 'Myndin er dagf\u00f8rd.', photo_removed: 'Myndin er tikin av \u2014 aftur til initialarnar.',
  });

  /* ---- R237: a start that failed for a reason we know, said in words the viewer can act on ----
     Copy rule (Ravilo constitution, and R234's rejected "Your Jellyfin password"): name the thing the
     viewer must do, never the component that failed. No product name, no protocol, no status code.
     `pl_still` is ONE line added to R218's existing cold-start treatment once a first attempt has
     failed (FR-R237-5) \u2014 not a new state, not a progress count, not an attempt number. */
  Object.assign(STR.en, {
    pl_loading: 'Loading\u2026', pl_seeking: 'Seeking\u2026', pl_still: 'Still trying\u2026',
    pl_err_reauth_h: 'This TV needs to be signed in again',
    pl_err_reauth_b: 'Sign in again on this TV to keep watching.',
    pl_err_forbidden_h: 'Not available on this profile',
    pl_err_forbidden_b: 'This title isn\u2019t part of what this profile can watch.',
    pl_err_gone_h: 'This title isn\u2019t available any more', pl_err_gone_b: '',
    pl_err_unreachable_h: 'Couldn\u2019t reach the server',
    pl_err_unreachable_b: 'Check the connection and try again.',
    pl_sign_in: 'Sign in', pl_retry: 'Try again', pl_back: 'Back',
  });
  Object.assign(STR.da, {
    pl_loading: 'Indl\u00e6ser\u2026', pl_seeking: 'S\u00f8ger\u2026', pl_still: 'Pr\u00f8ver stadig\u2026',
    pl_err_reauth_h: 'Dette tv skal logge ind igen',
    pl_err_reauth_b: 'Log ind igen p\u00e5 dette tv for at se videre.',
    pl_err_forbidden_h: 'Ikke tilg\u00e6ngelig p\u00e5 denne profil',
    pl_err_forbidden_b: 'Denne titel er ikke en del af det, denne profil kan se.',
    pl_err_gone_h: 'Denne titel er ikke tilg\u00e6ngelig l\u00e6ngere', pl_err_gone_b: '',
    pl_err_unreachable_h: 'Kunne ikke f\u00e5 forbindelse',
    pl_err_unreachable_b: 'Tjek forbindelsen og pr\u00f8v igen.',
    pl_sign_in: 'Log ind', pl_retry: 'Pr\u00f8v igen', pl_back: 'Tilbage',
  });
  Object.assign(STR.fo, {
    pl_loading: 'Ledur inn\u2026', pl_seeking: 'Leitar\u2026', pl_still: 'Royni framvegis\u2026',
    pl_err_reauth_h: 'Hetta sj\u00f3nvarpi\u00f0 m\u00e1 rita inn aftur',
    pl_err_reauth_b: 'Rita inn aftur \u00e1 hesum sj\u00f3nvarpinum fyri at hyggja v\u00ed\u00f0ari.',
    pl_err_forbidden_h: 'Ikki t\u00f8kt \u00e1 hesi vangamynd',
    pl_err_forbidden_b: 'Hesin t\u00edtil er ikki partur av t\u00ed, hendan vangamyndin kann hyggja \u00e1.',
    pl_err_gone_h: 'Hesin t\u00edtil er ikki t\u00f8kur longur', pl_err_gone_b: '',
    pl_err_unreachable_h: 'Fekk ikki samband',
    pl_err_unreachable_b: 'Kanna sambandi\u00f0 og royn aftur.',
    pl_sign_in: 'Rita inn', pl_retry: 'Royn aftur', pl_back: 'Aftur',
  });

  // ---- R175: username/password login (replaces the pairing code) ----
  Object.assign(STR.en, {
    login_title: 'Sign in', login_sub: 'Use your username and password. Each person signs in once \u2014 their profile stays on this TV.',
    login_user: 'Username', login_pass: 'Password', login_btn: 'Sign in', login_busy: 'Signing in\u2026',
    login_err_user: 'Enter your username.', login_err_pass: 'Enter your password.',
    login_err_cred: 'Wrong username or password \u2014 check them and try again.',
    key_shift: '\u21e7 Shift', key_space: 'Space', key_del: '\u232b Delete',
  });
  Object.assign(STR.da, {
    login_title: 'Log ind', login_sub: 'Brug dit brugernavn og din adgangskode. Hver person logger ind \u00e9n gang \u2014 profilen bliver p\u00e5 dette tv.',
    login_user: 'Brugernavn', login_pass: 'Adgangskode', login_btn: 'Log ind', login_busy: 'Logger ind\u2026',
    login_err_user: 'Indtast dit brugernavn.', login_err_pass: 'Indtast din adgangskode.',
    login_err_cred: 'Forkert brugernavn eller adgangskode \u2014 tjek dem og pr\u00f8v igen.',
    key_shift: '\u21e7 Skift', key_space: 'Mellemrum', key_del: '\u232b Slet',
  });
  Object.assign(STR.fo, {
    login_title: 'Rita inn', login_sub: 'Br\u00faka t\u00edtt br\u00fakaranavn og loyniord. Hv\u00f8r persónur ritar inn eina fer\u00f0 \u2014 vangamyndin ver\u00f0ur verandi \u00e1 hesum sj\u00f3nvarpi.',
    login_user: 'Br\u00fakaranavn', login_pass: 'Loyniord', login_btn: 'Rita inn', login_busy: 'Ritar inn\u2026',
    login_err_user: 'Skriva t\u00edtt br\u00fakaranavn.', login_err_pass: 'Skriva t\u00edtt loyniord.',
    login_err_cred: 'Skeivt br\u00fakaranavn ella loyniord \u2014 kanna tey og royn aftur.',
    key_shift: '\u21e7 Skift', key_space: 'Millumr\u00fam', key_del: '\u232b Strika',
  });

  // ---- Discover → library taxonomies (Studios / Networks / Genres) ----
  Object.assign(STR.en, {
    seg_studios: 'Studios', seg_networks: 'Networks', seg_genres: 'Genres',
    tx_sub_studios: 'Films in your library, by studio',
    tx_sub_networks: 'Series in your library, by network',
    tx_sub_genres: 'Everything in your library, by genre',
    tx_n_studios: '{n} studios', tx_n_networks: '{n} networks', tx_n_genres: '{n} genres',
    tx_titles: '{n} titles', tx_title_one: '1 title',
    tx_kid_note: 'counting only what this profile can watch',
    tx_empty: 'Nothing for this profile yet',
  });
  Object.assign(STR.da, {
    seg_studios: 'Studier', seg_networks: 'Stationer', seg_genres: 'Genrer',
    tx_sub_studios: 'Film i dit bibliotek, efter studie',
    tx_sub_networks: 'Serier i dit bibliotek, efter station',
    tx_sub_genres: 'Alt i dit bibliotek, efter genre',
    tx_n_studios: '{n} studier', tx_n_networks: '{n} stationer', tx_n_genres: '{n} genrer',
    tx_titles: '{n} titler', tx_title_one: '1 titel',
    tx_kid_note: 'tæller kun det, denne profil må se',
    tx_empty: 'Ingenting til denne profil endnu',
  });
  Object.assign(STR.fo, {
    seg_studios: 'Studio', seg_networks: 'Sjónvarpsrásir', seg_genres: 'Sjangrur',
    tx_sub_studios: 'Filmar \u00ed t\u00ednum savni, eftir studio',
    tx_sub_networks: 'Seriur í tínum savni, eftir sjónvarpsrás',
    tx_sub_genres: 'Alt \u00ed t\u00ednum savni, eftir sjanru',
    tx_n_studios: '{n} studio', tx_n_networks: '{n} sjónvarpsrásir', tx_n_genres: '{n} sjangrur',
    tx_titles: '{n} heiti', tx_title_one: '1 heiti',
    tx_kid_note: 'teljir bert ta\u00f0, hendan vangamyndin kann s\u00edggja',
    tx_empty: 'Einki til henda vanga enn',
  });

  // ---- Taken from the shipped i18n/*.json (audit 2026-09-27): R191 sign out, Settings ▸ Playback, R291 badges, sort ----
  Object.assign(STR.en, { pm_sign_out: 'Sign out', so_confirm: 'Sign out of {name}?', so_desc: 'You\u2019ll need your username and password to sign back in as {name} on this TV. Other signed-in profiles on this TV aren\u2019t affected.', so_yes: 'Yes, sign out',
    set_playback: 'Playback', set_show_progress: 'Show progress on Continue Watching', set_autoplay_next: 'Autoplay next episode',
    pl_now_showing: 'Now showing', pl_last_used: 'Last used', pl_switch_hint: 'Select one to switch instantly',
    sort_recommended: 'Recommended', sort_rec_sub: 'The order the server suggests',
    stale_line: 'Showing saved content — trying to reconnect',
    err_reauth_t: 'Sign in again', err_reauth_p: 'This device’s session has ended. Sign in again to carry on.', err_sign_in: 'Sign in',
    err_forbidden_t: 'Not available on this profile', err_forbidden_p: 'This profile can’t see this.',
    err_gone_t: 'This isn’t here any more', err_unreach_t: 'Couldn’t reach the server', err_unreach_p: 'Check the connection and try again.', err_retry: 'Retry',
    sort_title: 'Title', sort_size: 'Size', sort_largest: 'Largest first', sort_smallest: 'Smallest first', sort_newest: 'Newest first', sort_oldest: 'Oldest first', sort_az: 'A\u2013Z', sort_za: 'Z\u2013A', sort_high: 'Highest first', sort_low: 'Lowest first', sort_recommended: 'Recommended' });
  Object.assign(STR.da, { pm_sign_out: 'Log ud', so_confirm: 'Log {name} ud?', so_desc: 'Du skal bruge dit brugernavn og kodeord for at logge ind igen som {name} p\u00e5 dette TV. Andre tilmeldte profiler p\u00e5 dette TV p\u00e5virkes ikke.', so_yes: 'Ja, log ud',
    set_playback: 'Afspilning', set_show_progress: 'Vis fremgang p\u00e5 Forts\u00e6t med at se', set_autoplay_next: 'Afspil n\u00e6ste episode automatisk',
    pl_now_showing: 'Vises nu', pl_last_used: 'Sidst brugt',
    sort_title: 'Titel', sort_size: 'St\u00f8rrelse', sort_largest: 'St\u00f8rste f\u00f8rst', sort_smallest: 'Mindste f\u00f8rst', sort_newest: 'Nyeste f\u00f8rst', sort_oldest: '\u00c6ldste f\u00f8rst', sort_az: 'A\u2013\u00c5', sort_za: '\u00c5\u2013A', sort_high: 'H\u00f8jeste f\u00f8rst', sort_low: 'Laveste f\u00f8rst' });
  Object.assign(STR.fo, { pm_sign_out: 'Rita \u00fat', so_confirm: 'Rita {name} \u00fat?', so_desc: 'T\u00fa skalt br\u00faka t\u00edtt br\u00fakaranavn og loyniord\u00f0 fyri at rita inn aftur sum {name} \u00e1 hesum sj\u00f3nvarpinum. A\u00f0rir innrita\u00f0ir vangar \u00e1 hesum sj\u00f3nvarpinum ver\u00f0a ikki \u00e1virka\u00f0ir.', so_yes: 'Ja, rita \u00fat',
    set_playback: 'Sp\u00e6ling', set_show_progress: 'V\u00eds framgongd \u00e1 Halt fram at s\u00edggja', set_autoplay_next: 'Sp\u00e6l n\u00e6sta part sj\u00e1lvvirkandi',
    pl_now_showing: 'V\u00edsir n\u00fa', pl_last_used: 'Br\u00fakt seinast',
    sort_title: 'Heiti', sort_size: 'St\u00f8dd', sort_largest: 'St\u00f8rst fyrst', sort_smallest: 'Minst fyrst', sort_newest: 'N\u00fdggjast fyrst', sort_oldest: 'Elst fyrst', sort_az: 'A\u2013\u00c1', sort_za: '\u00c1\u2013A', sort_high: 'H\u00e6gst fyrst', sort_low: 'L\u00e6gst fyrst' });

  // design brief 2026-09-27: the Suggested-for-you feed's default title — the only new viewer string
  Object.assign(STR.en, { rq_suggested: 'Suggested for you' });
  Object.assign(STR.da, { rq_suggested: 'Forslag til dig' });
  Object.assign(STR.fo, { rq_suggested: 'Uppskot til tín' });

  // design brief 2026-09-27 (phone music mode) §I — drafts; the shipped table wins where a key exists.
  // Keys beyond §I (sub-captions, the (b)/(c) bar labels, a few page words) are marked in the brief's own shape.
  Object.assign(STR.en, {
    'mode.music': 'Music', 'mode.video': 'Films & series', 'mode.switch_music': 'Switch to music', 'mode.switch_video': 'Switch to films & series', 'mode.now_music': 'Music & audiobooks', 'mode.now_video': 'Films & series', 'music.less': 'Less',
    'mode.video_sub': 'Home · Library · Search · Discover', 'mode.music_sub': 'Home · Library · Search · Playlists', 'mode.label': 'This phone',
    'mnav.home': 'Home', 'mnav.library': 'Library', 'mnav.search': 'Search', 'mnav.playlists': 'Playlists',
    'mnav.albums': 'Albums', 'mnav.artists': 'Artists', 'mnav.listen': 'Listen', 'mnav.browse': 'Browse', 'mnav.queue': 'Queue',
    'mlib.albums': 'Albums', 'mlib.artists': 'Artists', 'mlib.songs': 'Songs', 'mlib.genres': 'Genres',
    'mhome.recent_albums': 'Recently added', 'mhome.recent_played': 'Recently played', 'mhome.artists': 'Artists', 'mhome.mix': 'A mix from your library', 'mhome.empty': 'Nothing filed as music yet',
    'music.play': 'Play', 'music.shuffle': 'Shuffle', 'music.play_all': 'Play all', 'music.songs_n': '{n} songs', 'music.songs_one': '1 song', 'music.albums_n': '{n} albums', 'music.albums_one': '1 album',
    'music.now_playing': 'Now playing', 'music.up_next': 'Up next', 'music.queue': 'Queue', 'music.queue_left': '{n} songs · {t} left', 'music.clear_queue': 'Clear queue',
    'music.play_next': 'Play next', 'music.add_queue': 'Add to queue', 'music.add_playlist': 'Add to playlist…', 'music.go_album': 'Go to album', 'music.go_artist': 'Go to artist',
    'music.lyrics': 'Lyrics', 'music.repeat_off': 'Repeat off', 'music.repeat_all': 'Repeat', 'music.repeat_one': 'Repeat one', 'music.more_from': 'More from {artist}',
    'music.no_playlists': 'No playlists yet', 'music.no_playlists_hint': 'Add a song to a playlist from its ⋯ menu', 'music.new_playlist': 'New playlist',
    'music.type.live': 'Live', 'music.type.compilation': 'Compilation', 'music.type.single': 'Single', 'music.type.ep': 'EP', 'music.type.soundtrack': 'Soundtrack', 'music.stop': 'Stop',
    'music.see_all': 'See all', 'music.more': 'More', 'music.videos': 'Videos', 'music.singles': 'Singles & EPs', 'music.compilations': 'Compilations', 'music.albums': 'Albums', 'music.top_songs': 'Songs',
    'music.search_ph': 'Search music', 'music.no_results': 'Nothing matches “{q}”', 'music.playing_on': 'Playing on {d}', 'music.from': 'Playing from {x}',
    'music.even_volume': 'Even out volume', 'music.even_volume_sub': 'Songs from different albums play at the same loudness',
    'music.fail_t': 'Couldn’t play this', 'music.fail_p': 'Try again, or skip to the next song.', 'music.try_again': 'Try again', 'music.skip': 'Skip',
    'music.sort': 'Sort', 'music.sort_added': 'Recently added', 'music.sort_az': 'A–Z', 'music.sort_year': 'Year', 'music.sort_played': 'Most played', 'music.name': 'Name', 'music.create': 'Create',
  });
  Object.assign(STR.da, {
    'mode.music': 'Musik', 'mode.video': 'Film og serier', 'mode.switch_music': 'Skift til musik', 'mode.switch_video': 'Skift til film og serier', 'mode.now_music': 'Musik og lydbøger', 'mode.now_video': 'Film og serier', 'music.less': 'Mindre',
    'mode.video_sub': 'Hjem · Bibliotek · Søg · Opdag', 'mode.music_sub': 'Hjem · Bibliotek · Søg · Playlister', 'mode.label': 'Denne telefon',
    'mnav.home': 'Hjem', 'mnav.library': 'Bibliotek', 'mnav.search': 'Søg', 'mnav.playlists': 'Playlister',
    'mnav.albums': 'Album', 'mnav.artists': 'Kunstnere', 'mnav.listen': 'Lyt', 'mnav.browse': 'Gennemse', 'mnav.queue': 'Kø',
    'mlib.albums': 'Album', 'mlib.artists': 'Kunstnere', 'mlib.songs': 'Sange', 'mlib.genres': 'Genrer',
    'mhome.recent_albums': 'Senest tilføjet', 'mhome.recent_played': 'Senest afspillet', 'mhome.artists': 'Kunstnere', 'mhome.mix': 'Et miks fra dit bibliotek', 'mhome.empty': 'Ingen musik endnu',
    'music.play': 'Afspil', 'music.shuffle': 'Bland', 'music.play_all': 'Afspil alle', 'music.songs_n': '{n} sange', 'music.songs_one': '1 sang', 'music.albums_n': '{n} album', 'music.albums_one': '1 album',
    'music.now_playing': 'Afspiller nu', 'music.up_next': 'Næste', 'music.queue': 'Kø', 'music.queue_left': '{n} sange · {t} tilbage', 'music.clear_queue': 'Ryd kø',
    'music.play_next': 'Afspil som næste', 'music.add_queue': 'Føj til kø', 'music.add_playlist': 'Føj til playliste…', 'music.go_album': 'Gå til album', 'music.go_artist': 'Gå til kunstner',
    'music.lyrics': 'Sangtekst', 'music.repeat_off': 'Gentag fra', 'music.repeat_all': 'Gentag', 'music.repeat_one': 'Gentag én', 'music.more_from': 'Mere fra {artist}',
    'music.no_playlists': 'Ingen playlister endnu', 'music.no_playlists_hint': 'Føj en sang til en playliste fra dens ⋯-menu', 'music.new_playlist': 'Ny playliste',
    'music.type.live': 'Live', 'music.type.compilation': 'Opsamling', 'music.type.single': 'Single', 'music.type.ep': 'EP', 'music.type.soundtrack': 'Soundtrack', 'music.stop': 'Stop',
    'music.see_all': 'Se alle', 'music.more': 'Mere', 'music.videos': 'Videoer', 'music.singles': 'Singler og EP’er', 'music.compilations': 'Opsamlinger', 'music.albums': 'Album', 'music.top_songs': 'Sange',
    'music.search_ph': 'Søg i musik', 'music.no_results': 'Intet matcher “{q}”', 'music.playing_on': 'Afspiller på {d}', 'music.from': 'Afspiller fra {x}',
    'music.even_volume': 'Udjævn lydstyrken', 'music.even_volume_sub': 'Sange fra forskellige album spiller lige højt',
    'music.fail_t': 'Kunne ikke afspille', 'music.fail_p': 'Prøv igen, eller spring til næste sang.', 'music.try_again': 'Prøv igen', 'music.skip': 'Spring over',
    'music.sort': 'Sortér', 'music.sort_added': 'Senest tilføjet', 'music.sort_az': 'A–Å', 'music.sort_year': 'År', 'music.sort_played': 'Mest afspillet', 'music.name': 'Navn', 'music.create': 'Opret',
  });
  Object.assign(STR.fo, {
    'mode.music': 'Tónleikur', 'mode.video': 'Filmar og seriur', 'mode.switch_music': 'Skift til tónleik', 'mode.switch_video': 'Skift til filmar og seriur', 'mode.now_music': 'Tónleikur og ljóðbøkur', 'mode.now_video': 'Filmar og seriur', 'music.less': 'Minni',
    'mode.video_sub': 'Heim · Savn · Leita · Uppdaga', 'mode.music_sub': 'Heim · Savn · Leita · Spælilistar', 'mode.label': 'Hendan telefonin',
    'mnav.home': 'Heim', 'mnav.library': 'Savn', 'mnav.search': 'Leita', 'mnav.playlists': 'Spælilistar',
    'mnav.albums': 'Fløgur', 'mnav.artists': 'Tónleikarar', 'mnav.listen': 'Lurta', 'mnav.browse': 'Kaga', 'mnav.queue': 'Bíðirøð',
    'mlib.albums': 'Fløgur', 'mlib.artists': 'Tónleikarar', 'mlib.songs': 'Løg', 'mlib.genres': 'Sjangrur',
    'mhome.recent_albums': 'Nýliga lagt afturat', 'mhome.recent_played': 'Nýliga spælt', 'mhome.artists': 'Tónleikarar', 'mhome.mix': 'Ein blanda úr tínum savni', 'mhome.empty': 'Eingin tónleikur enn',
    'music.play': 'Spæl', 'music.shuffle': 'Blanda', 'music.play_all': 'Spæl øll', 'music.songs_n': '{n} løg', 'music.songs_one': '1 lag', 'music.albums_n': '{n} fløgur', 'music.albums_one': '1 fløga',
    'music.now_playing': 'Spælir nú', 'music.up_next': 'Næst', 'music.queue': 'Bíðirøð', 'music.queue_left': '{n} løg · {t} eftir', 'music.clear_queue': 'Tøm bíðirøð',
    'music.play_next': 'Spæl sum næst', 'music.add_queue': 'Legg í bíðirøð', 'music.add_playlist': 'Legg í spælilista…', 'music.go_album': 'Far til fløgu', 'music.go_artist': 'Far til tónleikara',
    'music.lyrics': 'Tekstur', 'music.repeat_off': 'Endurtak av', 'music.repeat_all': 'Endurtak', 'music.repeat_one': 'Endurtak eitt', 'music.more_from': 'Meira frá {artist}',
    'music.no_playlists': 'Ongir spælilistar enn', 'music.no_playlists_hint': 'Legg eitt lag í ein spælilista úr ⋯-valmyndini', 'music.new_playlist': 'Nýggjur spælilisti',
    'music.type.live': 'Livandi', 'music.type.compilation': 'Savn', 'music.type.single': 'Single', 'music.type.ep': 'EP', 'music.type.soundtrack': 'Filmstónleikur', 'music.stop': 'Steðga',
    'music.see_all': 'Sí øll', 'music.more': 'Meira', 'music.videos': 'Sjónbond', 'music.singles': 'Singlar og EP', 'music.compilations': 'Savnsfløgur', 'music.albums': 'Fløgur', 'music.top_songs': 'Løg',
    'music.search_ph': 'Leita í tónleiki', 'music.no_results': 'Einki samsvarar “{q}”', 'music.playing_on': 'Spælir á {d}', 'music.from': 'Spælir úr {x}',
    'music.even_volume': 'Javna ljóðstyrkin', 'music.even_volume_sub': 'Løg úr ymsum fløgum spæla líka hart',
    'music.fail_t': 'Kundi ikki spæla hetta', 'music.fail_p': 'Royn aftur, ella leyp til næsta lag.', 'music.try_again': 'Royn aftur', 'music.skip': 'Leyp um',
    'music.sort': 'Rað', 'music.sort_added': 'Nýliga lagt afturat', 'music.sort_az': 'A–Ø', 'music.sort_year': 'Ár', 'music.sort_played': 'Mest spælt', 'music.name': 'Navn', 'music.create': 'Stovna',
  });

  // part 2 — audiobooks (§M6 drafts; a few page words beyond §M6 are added in the same shape)
  Object.assign(STR.en, { 'mnav.audiobooks': 'Audiobooks', 'mode.music_books': 'Music & audiobooks', 'mlib.playlists': 'Playlists',
    'ab.continue': 'Continue listening', 'ab.continue_from': 'Continue · {t}', 'ab.start': 'Start', 'ab.start_over': 'Start over', 'ab.left': '{t} left', 'ab.whole_book': 'Book', 'ab.read_by': 'Read by {narrator}',
    'ab.chapters_n': '{n} chapters', 'ab.chapter_n': 'Chapter {n}', 'ab.part_of': 'Part {n} of {m}', 'ab.book_of': 'Book {n} of {m}', 'ab.authors': 'Authors', 'ab.series': 'Series',
    'ab.finished': 'Finished', 'ab.mark_finished': 'Mark as finished', 'ab.mark_unfinished': 'Mark as not finished', 'ab.speed': 'Speed', 'ab.sleep': 'Sleep timer', 'ab.sleep_end_chapter': 'End of chapter', 'ab.sleep_min': '{n} min',
    'ab.bookmark_add': 'Add bookmark', 'ab.bookmarks': 'Bookmarks', 'ab.skip_back': '30 s back', 'ab.skip_fwd': '30 s forward', 'ab.skip_silence': 'Skip silences in audiobooks', 'ab.empty': 'Nothing filed as audiobooks yet',
    'ab.all_books': 'All books', 'ab.books_n': '{n} books', 'ab.books_one': '1 book', 'ab.chapters': 'Chapters', 'ab.go_author': 'Go to author', 'ab.off': 'Off', 'ab.note': 'Note (optional)', 'ab.note_ph': 'What happens here', 'ab.save': 'Save',
    'ab.bookmark_added': 'Bookmark added', 'ab.no_bookmarks': 'No bookmarks yet. Tap the bookmark on the player to add one.', 'ab.sort_title': 'Title', 'ab.sort_author': 'Author', 'ab.sort_series': 'Series',
    'ab.listening': 'Listening', 'ab.skip_silence_sub': 'Long pauses in a recording are shortened', 'ab.sleep_fade': 'Sleep timer fade', 'ab.sleep_fade_sub': 'The last 10 seconds get quieter before it stops',
    'ab.speed_note': 'Remembered for this book only.', 'ab.sleep_fade_note': 'The last 10 seconds fade out.', 'ab.fail_p': 'Try again. Your place in the book is kept.', 'ab.close': 'Close' });
  Object.assign(STR.da, { 'mnav.audiobooks': 'Lydbøger', 'mode.music_books': 'Musik og lydbøger', 'mlib.playlists': 'Playlister',
    'ab.continue': 'Fortsæt med at lytte', 'ab.continue_from': 'Fortsæt · {t}', 'ab.start': 'Start', 'ab.start_over': 'Start forfra', 'ab.left': '{t} tilbage', 'ab.whole_book': 'Bog', 'ab.read_by': 'Indlæst af {narrator}',
    'ab.chapters_n': '{n} kapitler', 'ab.chapter_n': 'Kapitel {n}', 'ab.part_of': 'Del {n} af {m}', 'ab.book_of': 'Bog {n} af {m}', 'ab.authors': 'Forfattere', 'ab.series': 'Serier',
    'ab.finished': 'Færdig', 'ab.mark_finished': 'Markér som færdig', 'ab.mark_unfinished': 'Markér som ikke færdig', 'ab.speed': 'Hastighed', 'ab.sleep': 'Sleep-timer', 'ab.sleep_end_chapter': 'Kapitlets slutning', 'ab.sleep_min': '{n} min',
    'ab.bookmark_add': 'Tilføj bogmærke', 'ab.bookmarks': 'Bogmærker', 'ab.skip_back': '30 sek. tilbage', 'ab.skip_fwd': '30 sek. frem', 'ab.skip_silence': 'Spring over pauser i lydbøger', 'ab.empty': 'Ingen lydbøger endnu',
    'ab.all_books': 'Alle bøger', 'ab.books_n': '{n} bøger', 'ab.books_one': '1 bog', 'ab.chapters': 'Kapitler', 'ab.go_author': 'Gå til forfatter', 'ab.off': 'Fra', 'ab.note': 'Note (valgfri)', 'ab.note_ph': 'Hvad der sker her', 'ab.save': 'Gem',
    'ab.bookmark_added': 'Bogmærke tilføjet', 'ab.no_bookmarks': 'Ingen bogmærker endnu. Tryk på bogmærket i afspilleren for at tilføje et.', 'ab.sort_title': 'Titel', 'ab.sort_author': 'Forfatter', 'ab.sort_series': 'Serie',
    'ab.listening': 'Lytning', 'ab.skip_silence_sub': 'Lange pauser i en indspilning forkortes', 'ab.sleep_fade': 'Sleep-timer toner ud', 'ab.sleep_fade_sub': 'De sidste 10 sekunder bliver stille før stop',
    'ab.speed_note': 'Huskes kun for denne bog.', 'ab.sleep_fade_note': 'De sidste 10 sekunder toner ud.', 'ab.fail_p': 'Prøv igen. Dit sted i bogen gemmes.', 'ab.close': 'Luk' });
  Object.assign(STR.fo, { 'mnav.audiobooks': 'Ljóðbøkur', 'mode.music_books': 'Tónleikur og ljóðbøkur', 'mlib.playlists': 'Spælilistar',
    'ab.continue': 'Hald fram at lurta', 'ab.continue_from': 'Hald fram · {t}', 'ab.start': 'Byrja', 'ab.start_over': 'Byrja av nýggjum', 'ab.left': '{t} eftir', 'ab.whole_book': 'Bók', 'ab.read_by': 'Lisin av {narrator}',
    'ab.chapters_n': '{n} kapitlar', 'ab.chapter_n': 'Kapittul {n}', 'ab.part_of': 'Partur {n} av {m}', 'ab.book_of': 'Bók {n} av {m}', 'ab.authors': 'Høvundar', 'ab.series': 'Røðir',
    'ab.finished': 'Liðugt', 'ab.mark_finished': 'Merk sum liðugt', 'ab.mark_unfinished': 'Merk sum ikki liðugt', 'ab.speed': 'Ferð', 'ab.sleep': 'Svøvnur', 'ab.sleep_end_chapter': 'Enda á kapitli', 'ab.sleep_min': '{n} min',
    'ab.bookmark_add': 'Legg bókamerki afturat', 'ab.bookmarks': 'Bókamerki', 'ab.skip_back': '30 sek. aftur', 'ab.skip_fwd': '30 sek. fram', 'ab.skip_silence': 'Leyp um tøgn í ljóðbókum', 'ab.empty': 'Ongar ljóðbøkur enn',
    'ab.all_books': 'Allar bøkur', 'ab.books_n': '{n} bøkur', 'ab.books_one': '1 bók', 'ab.chapters': 'Kapitlar', 'ab.go_author': 'Far til høvund', 'ab.off': 'Av', 'ab.note': 'Viðmerking (valfrí)', 'ab.note_ph': 'Hvat hendir her', 'ab.save': 'Goym',
    'ab.bookmark_added': 'Bókamerki lagt afturat', 'ab.no_bookmarks': 'Eingi bókamerki enn. Trýst á bókamerkið í spælaranum.', 'ab.sort_title': 'Heiti', 'ab.sort_author': 'Høvundur', 'ab.sort_series': 'Røð',
    'ab.listening': 'Lurting', 'ab.skip_silence_sub': 'Long steðg í eini upptøku verða stytt', 'ab.sleep_fade': 'Svøvnur tonar út', 'ab.sleep_fade_sub': 'Tær seinastu 10 sekundirnar verða lágari',
    'ab.speed_note': 'Minst bert fyri hesa bókina.', 'ab.sleep_fade_note': 'Tær seinastu 10 sekundirnar tona út.', 'ab.fail_p': 'Royn aftur. Staðið í bókini verður goymt.', 'ab.close': 'Lat aftur' });

  // owner, 2026-09-27 — the Now playing tab (Search merged into Library)
  Object.assign(STR.en, { 'mnav.now': 'Now playing', 'mnav.now_short': 'Playing', 'music.nothing_played': 'Nothing played yet' });
  Object.assign(STR.da, { 'mnav.now': 'Afspiller nu', 'mnav.now_short': 'Afspiller', 'music.nothing_played': 'Intet afspillet endnu' });
  Object.assign(STR.fo, { 'mnav.now': 'Spælir nú', 'mnav.now_short': 'Spælir', 'music.nothing_played': 'Einki spælt enn' });

  let lang = 'en';
  window.RAVILO_I18N = STR;
  window.RAVILO_LANGS_UI = [
    { code: 'en', name: 'English', endo: 'English' },
    { code: 'da', name: 'Danish', endo: 'Dansk' },
    { code: 'fo', name: 'Faroese', endo: 'F\u00f8royskt' },
  ];
  window.setRaviloLang = function (code) { lang = STR[code] ? code : 'en'; window.__raviloLang = lang; };
  window.getRaviloLang = function () { return lang; };
  window.t = function (key, vars) {
    let s = (STR[lang] && STR[lang][key]) != null ? STR[lang][key] : (STR.en[key] != null ? STR.en[key] : key);
    if (vars) Object.keys(vars).forEach(k => { s = s.replace('{' + k + '}', vars[k]); });
    return s;
  };
  window.__raviloLang = 'en';

  // ---- R340 (2026-09-30): one Sign out with two scopes (Unpair folded in); Add user only on Switch's grid. da/fo drafts ----
  Object.assign(STR.en, { so_title: 'Sign out', so_one: 'Only {name}', so_one_sub: 'Everyone else stays signed in on this TV.', so_one_sub_last: 'You are the only one signed in, so Ravilo will ask who is watching next time.', so_all: 'Everyone on this TV', so_all_sub: 'Signs out all {n} profiles and forgets the server. Next time Ravilo starts from the beginning.', so_yes_all: 'Sign out everyone', toast_signed_out_all: 'Everyone is signed out' });
  Object.assign(STR.da, { so_title: 'Log ud', so_one: 'Kun {name}', so_one_sub: 'Alle andre forbliver logget ind på dette tv.', so_one_sub_last: 'Du er den eneste, der er logget ind, så Ravilo spørger, hvem der ser med, næste gang.', so_all: 'Alle på dette tv', so_all_sub: 'Logger alle {n} profiler ud og glemmer serveren. Næste gang starter Ravilo forfra.', so_yes_all: 'Log alle ud', toast_signed_out_all: 'Alle er logget ud' });
  Object.assign(STR.fo, { so_title: 'Rita út', so_one: 'Bara {name}', so_one_sub: 'Øll hini verða verandi innritað á hesum sjónvarpinum.', so_one_sub_last: 'Tú ert tann einasti innritaði, so Ravilo spyr næstu ferð, hvør sær.', so_all: 'Øll á hesum sjónvarpinum', so_all_sub: 'Ritar øll {n} út og gloymir ambætaran. Næstu ferð byrjar Ravilo av nýggjum.', so_yes_all: 'Rita øll út', toast_signed_out_all: 'Øll eru ritað út' });
})();