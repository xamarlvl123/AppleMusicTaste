// ─────────────────────────────────────────────────────────────────────────────────────────────
//  apple.js: ALLE Zugriffe auf Apples Webplayer (music.apple.com) stehen in DIESER Datei.
//
//  Welches Problem löst das? Apple kann seine Seite jederzeit umbauen. Dann geht hier etwas kaputt, aber nur hier.
//  Die App (Kotlin) kennt nur die Funktionen in `methods` und die Meldungen aus `send(...)`.
//
//  Wenn etwas nicht mehr geht:
//    Listen leer            → Abschnitt 1 (Adressen) oder 3 (Umwandeln)
//    Seite scheint durch    → Abschnitt 2 (Verstecken)
//    Spielt nicht ab        → Abschnitt 4 (Abspielen)
//    Songtext fehlt         → Abschnitt 5 (Songtexte)
//  Ausprobieren am PC: chrome://inspect → MusicTaste TV → in der Konsole `await __mt.methods.playlists({offset:0})`
//
//  Regeln: keine Anmelde-Tokens auslesen, nichts mitschneiden, kein Kopierschutz. Wir bitten nur Apples eigenen
//  Player („MusicKit“ auf der Seite), Listen zu laden und Musik zu spielen, wie es die Seite selbst tut.
//
//  Das Vorgehen (MusicKit der Seite benutzen, Seite verstecken, Speicherort des Kontos, Songtext-Format) ist gelernt
//  von AMTV, © 2026 megarohas, MIT-Lizenz: https://github.com/megarohas/apple-music-android-tv
// ─────────────────────────────────────────────────────────────────────────────────────────────
(function () {
  'use strict';
  if (window.__mt) return;

  // ── 1. Adressen von Apples Schnittstelle ({sf} = Land deines Kontos, z. B. „de“) ───────────
  const PATHS = {
    recent: '/v1/me/recent/played',
    added: '/v1/me/library/recently-added',
    playlists: '/v1/me/library/playlists',
    albums: '/v1/me/library/albums',
    songs: '/v1/me/library/songs',
    storefront: '/v1/me/storefront',
    libraryAlbum: '/v1/me/library/albums/',
    libraryPlaylist: '/v1/me/library/playlists/',
    album: '/v1/catalog/{sf}/albums/',
    playlist: '/v1/catalog/{sf}/playlists/',
    song: '/v1/catalog/{sf}/songs/',
  };
  const PAGE = 100;                 // so viele Einträge liefert Apple höchstens auf einmal
  const MAX_TRACKS = 2000;          // Schutz vor endlosen Playlists

  const kit = () => window.MusicKit && MusicKit.getInstance && MusicKit.getInstance();
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const send = (name, data) => window.MTNative.event(name, JSON.stringify(data));

  /** Eine Liste oder einen Eintrag laden. Apples Server stolpert manchmal (Fehler 50x), dann nochmal. */
  async function get(path, params) {
    const mk = kit();
    const url = path.replace('{sf}', mk.storefrontId || 'de');
    for (let i = 0; ; i++) {
      try {
        return (await mk.api.music(url, params || {})).data || {};
      } catch (e) {
        const code = String((e && (e.errorCode || e.status || e.message)) || e);
        if (/404|NOT_FOUND/i.test(code)) return { data: [] };          // Apple meldet leere Playlists als „nicht gefunden“
        if (i >= 2 || !/50\d|upstream|network|fetch/i.test(code)) throw e;
        await sleep(500 * (i + 1));
      }
    }
  }

  // ── 2. Apples Oberfläche verstecken (sie bleibt geladen, denn ihr gehört der Player) ───────
  const css = document.createElement('style');
  css.textContent = 'body>*{display:none!important}html,body{background:#0c0a18!important;overflow:hidden!important}';
  css.media = 'not all';
  document.head.append(css);

  // Bewegte Cover sind Videos und kosten auf dem Stick viel Leistung. Musik kommt nie von dieser Adresse.
  const MOTION = /^https:\/\/mvod\.itunes\.apple\.com\//;
  const xhrOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (method, url, ...rest) {
    return xhrOpen.call(this, method, MOTION.test(String(url)) ? 'data:,' : url, ...rest);
  };

  // ── 3. Apples Daten → einfache Einträge für die App ────────────────────────────────────────
  const attrs = (x) => (x && x.attributes) || {};
  const related = (x, name) => (x && x.relationships && x.relationships[name] && x.relationships[name].data) || [];
  const isVideo = (x) => /video/.test(x.type || '');

  function art(a, size) {
    if (!a || !a.url) return '';
    return a.url.replace('{w}', size).replace('{h}', size).replace('{c}', 'bb').replace('{f}', 'jpg');
  }
  const kindOf = (type) => /album/.test(type) ? 'album' : /playlist/.test(type) ? 'playlist' : /station/.test(type) ? 'station' : /song/.test(type) ? 'song' : '';

  function toItem(x) {
    const a = attrs(x), c = attrs(related(x, 'catalog')[0]);
    const artwork = a.artwork || c.artwork;
    return {
      id: x.id, type: x.type, kind: kindOf(x.type || ''),
      title: a.name || '', subtitle: a.artistName || a.curatorName || c.curatorName || '',
      art: art(artwork, 600), color: (artwork && artwork.bgColor) || '',
      year: String(a.releaseDate || '').slice(0, 4), count: a.trackCount || 0,
    };
  }

  function toTrack(x, index) {
    const a = attrs(x), p = a.playParams || {};
    return {
      id: x.id, type: x.type, index,
      catalogId: p.catalogId || (related(x, 'catalog')[0] || {}).id || (/^\d+$/.test(x.id) ? x.id : ''),
      title: a.name || '', artist: a.artistName || '', album: a.albumName || '',
      art: art(a.artwork, 600), color: (a.artwork && a.artwork.bgColor) || '',
      duration: a.durationInMillis || 0, number: a.trackNumber || 0,
      playable: !!a.playParams,
    };
  }

  async function page(path, params, offset, map) {
    const r = await get(path, Object.assign({}, params, offset ? { offset } : {}));
    const list = r.data || [];
    return { items: list.filter((x) => !isVideo(x)).map(map), next: r.next && list.length ? offset + list.length : 0 };
  }

  async function allTracks(path, params) {
    const out = [];
    while (out.length < MAX_TRACKS) {
      const r = await get(path, Object.assign({ limit: PAGE }, params, out.length ? { offset: out.length } : {}));
      const list = r.data || [];
      out.push(...list);
      if (!r.next || !list.length) break;
    }
    // Die Nummer in Apples Liste merken, BEVOR Videos wegfallen: „ab hier abspielen“ zählt sie mit.
    return out.map((x, i) => ({ x, i })).filter((e) => !isVideo(e.x)).map((e) => toTrack(e.x, e.i));
  }

  // ── 4. Abspielen ───────────────────────────────────────────────────────────────────────────
  // Zustände von MusicKit: 0 nichts, 1 lädt, 2 spielt, 3 Pause, 4 gestoppt, 5 Ende, 6 spult, 8 wartet, 9 hängt, 10 fertig
  const LOADING = [1, 6, 8, 9];

  function nowPlaying() {
    const mk = kit(), item = mk && mk.nowPlayingItem;
    if (!item) return { id: '' };
    const queue = (mk.queue && mk.queue.items) || [], i = mk.nowPlayingItemIndex;
    const side = (q) => { const a = attrs(q); return q ? { title: a.name || q.title || '', artist: a.artistName || q.artistName || '', art: art(a.artwork, 600) } : null; };
    const a = attrs(item), p = a.playParams || item.playParams || {};
    return {
      id: item.id, catalogId: String(p.catalogId || item.songId || (/^\d+$/.test(item.id) ? item.id : '') || ''),
      title: a.name || item.title || '', artist: a.artistName || item.artistName || '', album: a.albumName || item.albumName || '',
      art: art(a.artwork || item.artwork, 600), color: (a.artwork && a.artwork.bgColor) || '',
      duration: a.durationInMillis || item.playbackDuration || 0,
      index: i, prev: i > 0 ? side(queue[i - 1]) : null, next: i >= 0 ? side(queue[i + 1]) : null,
    };
  }

  function playback() {
    const mk = kit();
    if (!mk) return { state: 0 };
    // MusicKit rundet auf ganze Sekunden, der Audio-Baustein der Seite weiß es genau.
    let time = mk.currentPlaybackTime || 0;
    const audio = document.querySelector('audio');
    if (audio && Math.abs(audio.currentTime - time) < 1.5) time = audio.currentTime;
    const length = (mk.currentPlaybackDuration || 0) * 1000, full = attrs(mk.nowPlayingItem).durationInMillis || 0;
    return {
      playing: mk.playbackState === 2, loading: LOADING.includes(mk.playbackState), state: mk.playbackState,
      position: Math.round(time * 1000), duration: Math.round(length),
      shuffle: mk.shuffleMode === 1, repeat: mk.repeatMode || 0,
      // Hörprobe statt ganzem Song: Apple sagt es selbst, oder das Stück ist viel kürzer als der Song.
      preview: !!mk.previewOnly || (length > 0 && length < 95000 && full > length + 30000),
    };
  }

  const ERRORS = [
    [/MEDIA_KEY|WIDEVINE|DRM|KEY_SYSTEM/i, 'Der Kopierschutz (Widevine) dieses Geräts wurde abgelehnt.'],
    [/MEDIA_LICENSE|LICENSE/i, 'Apple hat keine Abspiel-Erlaubnis geschickt. Prüfe dein Abo.'],
    [/DEVICE_LIMIT|STREAM_UPSELL|CONCURRENT/i, 'Dein Apple Music läuft gerade auf einem anderen Gerät.'],
    [/SUBSCRIPTION/i, 'Dafür brauchst du ein aktives Apple-Music-Abo.'],
    [/CONTENT_EQUIVALENT|CONTENT_UNAVAILABLE|CONTENT_RESTRICTED|NOT_FOUND/i, 'Dieser Song ist in deinem Land gerade nicht verfügbar.'],
    [/AUTHORIZATION|ACCESS_DENIED|TOKEN|401|403/i, 'Deine Anmeldung ist abgelaufen. Melde dich in den Einstellungen neu an.'],
    [/NETWORK|fetch|50\d|unable to complete/i, 'Apple ist gerade nicht erreichbar. Prüfe das WLAN.'],
  ];
  function explain(e) {
    const raw = String((e && (e.errorCode || e.name || e.status)) || '') + ' ' + String((e && (e.description || e.message)) || e || '');
    const hit = ERRORS.find(([re]) => re.test(raw));
    return hit ? hit[1] : 'Apples Webplayer meldet: ' + raw.trim().slice(0, 120);
  }

  async function start(queue, shuffle) {
    const mk = kit();
    if (!mk.isAuthorized) throw new Error('AUTHORIZATION');
    try { await mk._whenConfigured; } catch (e) { /* ältere Fassung ohne dieses Versprechen */ }
    mk.shuffleMode = shuffle ? 1 : 0;
    await mk.setQueue(Object.assign({ startPlaying: true }, queue));
    if (mk.playbackState !== 2) await mk.play();
  }

  // ── 5. Songtexte: Apples Format (TTML) → Zeilen mit Startzeit ──────────────────────────────
  const toMs = (v) => Math.round(1000 * String(v || '0').replace(/s$/, '').split(':').reduce((sum, x) => sum * 60 + Number(x), 0));
  function parseLyrics(ttml) {
    const doc = new DOMParser().parseFromString(ttml, 'application/xml');
    return [...doc.getElementsByTagName('p')]
      .map((p) => ({ start: p.getAttribute('begin') ? toMs(p.getAttribute('begin')) : -1, end: toMs(p.getAttribute('end')), text: p.textContent.replace(/\s+/g, ' ').trim() }))
      .filter((l) => l.text);
  }

  // ── 6. Was die App aufrufen darf ───────────────────────────────────────────────────────────
  const methods = {
    show: ({ site }) => { css.media = site ? 'not all' : 'all'; },
    status: () => ({ signedIn: !!(kit() && kit().isAuthorized), storefront: (kit() && kit().storefrontId) || '' }),
    signIn: () => { kit().authorize().catch(() => {}); },
    signOut: () => kit().unauthorize(),

    recent: ({ offset }) => page(PATHS.recent, { limit: 10 }, offset, toItem),
    added: ({ offset }) => page(PATHS.added, { limit: 25 }, offset, toItem),
    playlists: ({ offset }) => page(PATHS.playlists, { limit: PAGE, include: 'catalog' }, offset, toItem),
    albums: ({ offset }) => page(PATHS.albums, { limit: PAGE }, offset, toItem),
    songs: ({ offset }) => page(PATHS.songs, { limit: PAGE, include: 'catalog' }, offset, (x) => toTrack(x, 0)),

    tracks: async ({ kind, id }) => {
      const own = kind === 'album' ? /^l\./.test(id) : /^p\./.test(id);
      const base = kind === 'album' ? (own ? PATHS.libraryAlbum : PATHS.album) : (own ? PATHS.libraryPlaylist : PATHS.playlist);
      return { items: await allTracks(base + id + '/tracks', own ? { include: 'catalog' } : {}) };
    },

    play: ({ kind, id, index, shuffle }) => start(Object.assign({ [kind]: id }, index >= 0 ? { startWith: index } : {}), shuffle),
    playSongs: ({ ids, index }) => start({ songs: ids, startWith: index }, false),
    toggle: () => { const mk = kit(); return mk.playbackState === 2 ? mk.pause() : mk.play(); },
    resume: () => kit().play(),
    pause: () => kit().pause(),
    next: () => kit().skipToNextItem(),
    // wie bei Apple: erst an den Anfang, nochmal drücken = voriger Song
    prev: () => { const mk = kit(); return mk.currentPlaybackTime > 5 ? mk.seekToTime(0) : mk.skipToPreviousItem(); },
    seek: ({ position }) => kit().seekToTime(position / 1000),
    shuffle: () => { const mk = kit(); mk.shuffleMode = mk.shuffleMode === 1 ? 0 : 1; send('playback', playback()); },
    repeat: () => { const mk = kit(); mk.repeatMode = ((mk.repeatMode || 0) + 2) % 3; send('playback', playback()); },   // aus → alle → einer

    lyrics: async ({ id }) => {
      const r = await get(PATHS.song + id + '/lyrics');
      const ttml = attrs((r.data || [])[0]).ttml;
      return { lines: ttml ? parseLyrics(ttml) : [] };
    },

    widevine: async () => {
      if (!navigator.requestMediaKeySystemAccess) return { ok: false };
      try {
        await navigator.requestMediaKeySystemAccess('com.widevine.alpha', [{ initDataTypes: ['cenc'], audioCapabilities: [{ contentType: 'audio/mp4; codecs="mp4a.40.2"' }] }]);
        return { ok: true };
      } catch (e) { return { ok: false }; }
    },
  };

  /** Die App ruft hier an und bekommt die Antwort über MTNative.result zurück. */
  function call(id, name, args) {
    Promise.resolve().then(() => methods[name](args || {}))
      .then((r) => window.MTNative.result(id, true, JSON.stringify(r === undefined || r === null || typeof r !== 'object' ? {} : r)),
        (e) => { console.log('MusicTaste: ' + name + ' ' + ((e && (e.errorCode || e.message)) || e)); window.MTNative.result(id, false, explain(e)); });
  }
  window.__mt = { call, methods };

  // ── 7. Meldungen an die App ────────────────────────────────────────────────────────────────
  /** Die Seite öffnet sich in einem geratenen Land. Spielen darf man aber nur im Land des eigenen Kontos. */
  async function fixStorefront() {
    const mk = kit();
    try {
      const sf = String((((await get(PATHS.storefront)).data || [])[0] || {}).id || '').toLowerCase();
      if (!/^[a-z]{2}$/.test(sf)) return;
      if (String(mk.storefrontId).toLowerCase() !== sf) { try { mk.storefrontId = sf; } catch (e) { /* dann lädt die App neu */ } }
      send('storefront', { account: sf, page: String(mk.storefrontId || '').toLowerCase() });
    } catch (e) { console.log('MusicTaste: Land unbekannt'); }
  }

  async function boot() {
    for (let i = 0; !kit(); i++) {
      if (i > 120) return send('auth', { signedIn: false, error: 'Apples Webplayer hat sich verändert (MusicKit fehlt).' });
      await sleep(250);
    }
    const mk = kit();
    try { await mk._whenConfigured; } catch (e) { /* egal */ }
    // Die gespeicherte Anmeldung kommt erst einen Moment nach dem Laden zurück.
    if (!mk.isAuthorized) {
      await Promise.race([sleep(5000), new Promise((done) => {
        mk.addEventListener('authReflectionDidComplete', done);
        mk.addEventListener('authorizationStatusDidChange', done);
      })]);
    }
    const auth = async () => { if (mk.isAuthorized) await fixStorefront(); send('auth', { signedIn: !!mk.isAuthorized }); };
    mk.addEventListener('authorizationStatusDidChange', auth);
    mk.addEventListener('nowPlayingItemDidChange', () => { send('now', nowPlaying()); send('playback', playback()); });
    mk.addEventListener('queueItemsDidChange', () => send('now', nowPlaying()));
    mk.addEventListener('playbackStateDidChange', () => send('playback', playback()));
    mk.addEventListener('mediaPlaybackError', (e) => send('error', { text: explain(e) }));
    setInterval(() => { if (mk.playbackState === 2) send('playback', playback()); }, 1000);
    await auth();
    send('now', nowPlaying());
    send('playback', playback());
  }
  boot();
})();
