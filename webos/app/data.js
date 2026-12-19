'use strict';
// ---------- petites données (listes, favoris, réglages) ----------
const S = {
  get(k, d) { try { const v = localStorage.getItem('mytv.' + k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem('mytv.' + k, JSON.stringify(v)); } catch (e) { /* stockage plein */ } },
  del(k) { try { localStorage.removeItem('mytv.' + k); } catch (e) { /* rien */ } },
};
// ---------- gros catalogues : IndexedDB, sinon simple mémoire ----------
const Cache = {
  mem: {}, db: null,
  open() {
    if (!this.db) this.db = new Promise(ok => {
      try {
        const r = indexedDB.open('mytv', 1);
        r.onupgradeneeded = () => r.result.createObjectStore('c');
        r.onsuccess = () => ok(r.result); r.onerror = () => ok(null); r.onblocked = () => ok(null);
      } catch (e) { ok(null); }
      setTimeout(() => ok(null), 4000);
    });
    return this.db;
  },
  async run(mode, fn) {
    const db = await this.open(); if (!db) return undefined;
    return new Promise(ok => {
      try {
        const t = db.transaction('c', mode), r = fn(t.objectStore('c'));
        t.oncomplete = () => ok(r.result); t.onerror = t.onabort = () => ok(undefined);
      } catch (e) { ok(undefined); }
    });
  },
  async get(k) { return this.mem[k] || (this.mem[k] = await this.run('readonly', s => s.get(k))); },
  async set(k, v) { this.mem[k] = v; await this.run('readwrite', s => s.put(v, k)); },
  async del(k) { delete this.mem[k]; await this.run('readwrite', s => s.delete(k)); },
};

let LANG = S.get('lang', null);
if (!LANG) { const l = (navigator.language || 'fr').slice(0, 2); LANG = ['fr', 'en', 'es', 'pt'].includes(l) ? l : 'fr'; }
function tr(s, ...a) {
  const i = ['en', 'es', 'pt'].indexOf(LANG), t = i >= 0 && I18N[s] ? I18N[s][i] : s;
  return t.replace(/%%|%[sd]/g, m => m === '%%' ? '%' : String(a.shift()));
}

// XMLHttpRequest : une appli webOS installée peut interroger n'importe quel serveur.
function http(url, timeout = 90000) {
  return new Promise((ok, ko) => {
    const x = new XMLHttpRequest();
    try { x.open('GET', url); } catch (e) { ko(new Error(tr("serveur introuvable ou qui ne répond pas, vérifie l'adresse"))); return; }
    x.timeout = timeout;
    x.onload = () => x.status >= 200 && x.status < 300 ? ok(x.responseText)
      : ko(new Error(x.status === 401 || x.status === 403 ? tr('identifiants refusés par le serveur') : tr('le serveur a répondu %s', x.status)));
    x.onerror = x.ontimeout = () => { const e = new Error(tr("serveur introuvable ou qui ne répond pas, vérifie l'adresse")); e.net = true; ko(e); };
    x.send();
  });
}

const NO_GROUP = 'Sans catégorie';
const txt = v => v == null || v === '' ? null : String(v);
const arr = v => Array.isArray(v) ? v : [];

const Xtream = {
  base(p) { const s = p.server.trim().replace(/\/+$/, ''); return /^https?:\/\//i.test(s) ? s : 'http://' + s; },
  cred(p) { return encodeURIComponent(p.username) + '/' + encodeURIComponent(p.password); },
  async api(p, action, extra = '', timeout) {
    const t = await http(`${this.base(p)}/player_api.php?username=${encodeURIComponent(p.username)}&password=${encodeURIComponent(p.password)}` +
      (action ? '&action=' + action : '') + extra, timeout);
    try { return JSON.parse(t); } catch (e) { throw new Error(tr('identifiants refusés par le serveur')); }
  },
  async cats(p, action) {
    const m = new Map();
    for (const c of arr(await this.api(p, action))) if (c.category_id != null) m.set(String(c.category_id), txt(c.category_name) || String(c.category_id));
    return m;
  },
  order(cats, items) {
    const used = new Set(items.map(i => i.group)), out = [...new Set(cats.values())].filter(g => used.has(g));
    if (used.has(NO_GROUP) && !out.includes(NO_GROUP)) out.push(NO_GROUP);
    return out;
  },
  async live(p) {
    const info = await this.api(p, null), a = info.user_info, si = info.server_info || {};
    // Adresse de diffusion annoncée par le serveur : parfois différente de celle de connexion.
    const proto = /^https$/i.test(si.server_protocol) ? 'https' : 'http', port = proto === 'https' ? si.https_port : si.port;
    const alt = txt(si.url) ? `${proto}://${String(si.url).replace(/^https?:\/\//i, '').replace(/\/+$/, '')}${port && !/:\d+$/.test(si.url) && !['80', '443'].includes(String(port)) ? ':' + port : ''}` : null;
    if (!a || String(a.auth) === '0') throw new Error(tr('identifiants refusés par le serveur'));
    const cats = await this.cats(p, 'get_live_categories'), list = arr(await this.api(p, 'get_live_streams'));
    const channels = list.filter(o => o.stream_id != null).map((o, i) => ({
      key: 'x:' + o.stream_id, name: txt(o.name) || '#' + o.stream_id, logo: txt(o.stream_icon), epg: (txt(o.epg_channel_id) || '').trim().toLowerCase() || null,
      group: cats.get(String(o.category_id)) || NO_GROUP, number: +o.num || i + 1, sid: o.stream_id,
      ...(/^https?:\/\//i.test(txt(o.direct_source) || '') ? { ds: txt(o.direct_source).trim() } : {}),
    }));
    return {
      channels, groups: this.order(cats, channels), at: Date.now(), v: 3, alt,
      account: { active: /^active$/i.test(a.status || ''), status: txt(a.status) || '?', exp: +a.exp_date ? +a.exp_date * 1000 : null, formats: arr(a.allowed_output_formats) },
    };
  },
  async vod(p) {
    const mc = await this.cats(p, 'get_vod_categories'), ml = arr(await this.api(p, 'get_vod_streams'));
    const sc = await this.cats(p, 'get_series_categories'), sl = arr(await this.api(p, 'get_series'));
    const rate = r => txt(r) && String(r) !== '0' ? String(r) : null;
    const movies = ml.filter(o => o.stream_id != null).map(o => ({
      key: 'xm:' + o.stream_id, id: o.stream_id, name: txt(o.name) || '#' + o.stream_id, poster: txt(o.stream_icon), ext: txt(o.container_extension) || 'mp4',
      group: mc.get(String(o.category_id)) || NO_GROUP, rating: rate(o.rating), added: +o.added || 0,
    }));
    const series = sl.filter(o => o.series_id != null).map(o => ({
      key: 'xs:' + o.series_id, id: o.series_id, name: txt(o.name) || '#' + o.series_id, poster: txt(o.cover), plot: txt(o.plot),
      group: sc.get(String(o.category_id)) || NO_GROUP, rating: rate(o.rating), year: (txt(o.releaseDate || o.release_date) || '').slice(0, 4) || null, added: +o.last_modified || 0,
    }));
    return { movies, series, movieGroups: this.order(mc, movies), seriesGroups: this.order(sc, series), at: Date.now() };
  },
  details(o) {
    o = o && !Array.isArray(o) ? o : {};
    const b = Array.isArray(o.backdrop_path) ? o.backdrop_path[0] : o.backdrop_path;
    return {
      plot: txt(o.plot || o.description), genre: txt(o.genre), cast: txt(o.cast || o.actors), director: txt(o.director), duration: txt(o.duration),
      rating: txt(o.rating) && String(o.rating) !== '0' ? String(o.rating) : null,
      year: (txt(o.releasedate || o.releaseDate || o.release_date) || '').slice(0, 4) || null, backdrop: txt(b || o.movie_image || o.cover),
    };
  },
  async movieInfo(p, id) { return this.details((await this.api(p, 'get_vod_info', '&vod_id=' + id)).info); },
  async seriesInfo(p, id) {
    const r = await this.api(p, 'get_series_info', '&series_id=' + id), eps = [];
    // « episodes » est en général {"1":[…]}, parfois un simple tableau de saisons.
    const e = r.episodes || {}, groups = Array.isArray(e) ? e.map((v, i) => [i + 1, v]) : Object.entries(e);
    for (const [s, list] of groups) arr(list).forEach((o, i) => {
      if (o.id == null) return;
      eps.push({
        key: 'xe:' + o.id, title: txt(o.title) || '', season: +o.season || +s || 1, number: +o.episode_num || i + 1,
        url: `${this.base(p)}/series/${this.cred(p)}/${o.id}.${txt(o.container_extension) || 'mp4'}`, duration: txt(o.info && o.info.duration), image: txt(o.info && o.info.movie_image), plot: txt(o.info && o.info.plot),
      });
    });
    eps.sort((a, b) => a.season - b.season || a.number - b.number);
    return { info: this.details(r.info), episodes: eps };
  },
  async epg(p, sid) {
    const r = await this.api(p, 'get_short_epg', `&stream_id=${sid}&limit=4`, 15000);
    return arr(r.epg_listings).map(o => ({ title: b64(o.title), desc: b64(o.description), start: o.start_timestamp * 1000, end: o.stop_timestamp * 1000 }))
      .filter(o => o.end > Date.now());
  },
};
function b64(s) {
  if (!s) return '';
  try { return new TextDecoder().decode(Uint8Array.from(atob(s), c => c.charCodeAt(0))); } catch (e) { return String(s); }
}
function hash(s) { let h = 0; for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0; return (h >>> 0).toString(16); }

function parseM3u(text) {
  const channels = [], movies = [], sm = new Map(), episodes = {}, seen = new Set();
  let name = null, logo = null, group = NO_GROUP, epg = null, epgUrl = null, ref = null;
  const attr = (l, k) => { const m = l.match(new RegExp(k + '="([^"]*)"', 'i')); return m && m[1].trim() || null; };
  for (const raw of text.split('\n')) {
    const l = raw.trim();
    if (!l) continue;
    if (/^#EXTM3U/i.test(l)) epgUrl = (attr(l, 'url-tvg') || attr(l, 'x-tvg-url') || '').split(',')[0].trim() || null;
    else if (/^#EXTINF/i.test(l)) {
      epg = (attr(l, 'tvg-id') || '').toLowerCase() || null;
      logo = attr(l, 'tvg-logo'); group = attr(l, 'group-title') || NO_GROUP;
      name = l.slice(l.lastIndexOf('"') + 1).replace(/^[^,]*,/, '').trim() || attr(l, 'tvg-name');
    } else if (/^#EXTGRP:/i.test(l)) group = l.slice(8).trim() || group;
    else if (/^#EXTVLCOPT:http-referrer=/i.test(l)) ref = l.replace(/^#EXTVLCOPT:http-referrer=/i, '').trim() || null;   // chaîne qui exige la page d'origine
    else if (l[0] !== '#') {
      const n = name || l.split('/').pop().split('?')[0];
      let key = 'u:' + hash(l); if (seen.has(key)) key += '#' + seen.size; seen.add(key);
      if (/\/movie\//i.test(l)) movies.push({ key, name: n, poster: logo, group, url: l, added: 0 });
      else if (/\/series\//i.test(l)) {
        const m = n.match(/^(.*?)[\s._-]*S(\d{1,2})[\s._-]*E(\d{1,3})/i), show = m && m[1].trim() || n, sk = 'ms:' + hash(group + '|' + show);
        if (!sm.has(sk)) { sm.set(sk, { key: sk, name: show, poster: logo, group, added: 0 }); episodes[sk] = []; }
        episodes[sk].push({ key, title: n, season: m ? +m[2] : 1, number: m ? +m[3] : episodes[sk].length + 1, url: l });
      } else channels.push({ key, name: n, logo, group, epg, url: l, number: channels.length + 1, ...(ref ? { ref } : {}) });
      name = logo = epg = ref = null; group = NO_GROUP;
    }
  }
  const series = [...sm.values()], uniq = a => [...new Set(a.map(i => i.group))];
  for (const k in episodes) episodes[k].sort((a, b) => a.season - b.season || a.number - b.number);
  return {
    live: { channels, groups: uniq(channels), account: null, at: Date.now(), v: 3, epgUrl },
    vod: { movies, series, episodes, movieGroups: uniq(movies), seriesGroups: uniq(series), at: Date.now() },
  };
}

const DAY = 864e5;
const Repo = {
  seen: new Set(),
  async both(p, force) {                       // M3U : un seul téléchargement donne tout
    const r = parseM3u(await http(p.url.trim(), 180000));
    if (!r.live.channels.length && !r.vod.movies.length && !r.vod.series.length) throw new Error(tr('aucune chaîne trouvée dans cette liste'));
    await Cache.set('live_' + p.id, r.live); await Cache.set('vod_' + p.id, r.vod);
    return r;
  },
  async load(p, kind, force) {
    const c = await Cache.get(kind + '_' + p.id);
    const mode = S.get('refresh', 'daily'), sk = kind + p.id, old = kind === 'live' && c && c.v !== 3;
    const stale = mode === 'manual' ? false : mode === 'start' ? !this.seen.has(sk) : c && Date.now() - c.at > DAY;
    if (c && !force && !stale && !old) return c;
    try {
      if (p.type === 'm3u') { const r = await this.both(p); this.seen.add('live' + p.id).add('vod' + p.id); return r[kind]; }
      const v = await this.tryHttp(p, q => Xtream[kind](q));
      await Cache.set(kind + '_' + p.id, v); this.seen.add(sk);
      return v;
    } catch (e) { if (c) return Object.assign({}, c, { offline: true }); throw e; }
  },
  async tryHttp(p, fn) {                       // beaucoup de serveurs ne parlent que http://
    try { return await fn(p); } catch (e) {
      if (!e.net || !/^https:/i.test(p.server)) throw e;
      const q = Object.assign({}, p, { server: p.server.trim().replace(/^https:/i, 'http:') }), r = await fn(q);
      p.server = q.server; S.set('playlists', S.get('playlists', []).map(x => x.id === p.id ? q : x));
      return r;
    }
  },
  drop(id) {
    Cache.del('live_' + id); Cache.del('vod_' + id); Guide.drop(id);
    for (const k of ['fav', 'hidech', 'hidegr', 'hidem', 'hides', 'favvod', 'last', 'ord', 'ordm', 'ords', 'extraepg', 'ptguide']) S.del(k + '_' + id);
  },
};
