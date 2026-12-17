'use strict';
// ---------- guide TV complet (XMLTV) ----------
const ENT = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" };
const unxml = s => s.replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').replace(/&(#x?[0-9a-f]+|\w+);/gi, (m, e) => {
  if (e[0] !== '#') return ENT[e] || m;
  const n = e[1] === 'x' || e[1] === 'X' ? parseInt(e.slice(2), 16) : +e.slice(1); return n > 0 && n < 0x110000 ? String.fromCodePoint(n) : '';
}).trim();
/** "FR| TF1 HD" → "tf1", pour rapprocher deux listes qui n'ont pas les mêmes identifiants. */
const normName = n => n.toLowerCase().normalize('NFD').replace(/\p{M}+/gu, '').replace(/^\s*[a-z]{2,4}\s*[|:-]\s*/, '').replace(/\b(fhd|uhd|hd|sd|4k|hevc|h265|backup|vip|raw)\b/g, '').replace(/[^a-z0-9]/g, '');
function xmlTime(s) {
  const m = s && s.trim().match(/^(\d{4})(\d\d)(\d\d)(\d\d)?(\d\d)?(\d\d)?\s*([+-])?(\d\d)?:?(\d\d)?/); if (!m) return 0;
  const a = [+m[1], m[2] - 1, +m[3], +(m[4] || 0), +(m[5] || 0), +(m[6] || 0)];
  return m[7] ? Date.UTC(...a) - (m[7] === '-' ? -1 : 1) * (m[8] * 60 + +(m[9] || 0)) * 60000 : /Z|UTC/i.test(s) ? Date.UTC(...a) : new Date(...a).getTime();
}
class XmltvParser {
  constructor(wanted, names, from, to) { Object.assign(this, { wanted, names, from, to, buf: '', out: {}, nk: new Map() }); }
  feed(t) {
    const b = this.buf + t; let p = 0;
    for (;;) {
      const i = b.indexOf('<programme', p), c = b.indexOf('<channel', p);
      if (i < 0 && c < 0) { p = Math.max(p, b.length - 12); break; }
      const ch = c >= 0 && (i < 0 || c < i), a = ch ? c : i, end = ch ? '</channel>' : '</programme>', e = b.indexOf(end, a);
      if (e < 0) { p = a; break; }
      const x = b.slice(a, e); p = e + end.length; ch ? this.channel(x) : this.prog(x);
    }
    this.buf = b.slice(p);
  }
  channel(x) {
    if (!this.names.size) return;
    const id = (x.match(/\bid="([^"]*)"/) || [])[1]; if (!id) return;
    for (const m of x.matchAll(/<display-name[^>]*>([\s\S]*?)<\/display-name>/g)) { const n = normName(unxml(m[1])); if (n && this.names.has(n)) { this.nk.set(unxml(id).toLowerCase(), 'n:' + n); return; } }
  }
  prog(x) {
    const h = x.slice(0, x.indexOf('>')), at = k => (h.match(new RegExp('\\b' + k + '="([^"]*)"')) || [])[1] || '';
    const c = unxml(at('channel')).toLowerCase(), w = this.wanted.has(c), n = this.nk.get(c); if (!w && !n) return;
    const s = xmlTime(at('start')), e = xmlTime(at('stop')); if (!(e > this.from && s < this.to && e > s)) return;
    const g = t => { const m = x.match(new RegExp('<' + t + '[^>]*>([\\s\\S]*?)</' + t + '>')); return m ? unxml(m[1]) : ''; };
    const o = { title: g('title'), desc: g('desc').slice(0, 400), start: s, end: e };
    if (w) (this.out[c] = this.out[c] || []).push(o); if (n) (this.out[n] = this.out[n] || []).push(o);
  }
}
const Guide = {
  data: null, pid: null, error: null, loading: false,
  blob(url) {
    return new Promise((ok, ko) => {
      const x = new XMLHttpRequest(); try { x.open('GET', url); } catch (e) { ko(e); return; } x.responseType = 'blob'; x.timeout = 240000;
      x.onload = () => x.status >= 200 && x.status < 300 ? ok(x.response) : ko(new Error(tr('le serveur a répondu %s', x.status)));
      x.onerror = x.ontimeout = () => ko(new Error(tr("serveur introuvable ou qui ne répond pas, vérifie l'adresse"))); x.send();
    });
  },
  async read(url, wanted, names) {
    const b = await this.blob(url), now = Date.now(), p = new XmltvParser(wanted, names, now - 6 * 36e5, now + 36 * 36e5), h = new Uint8Array(await b.slice(0, 2).arrayBuffer());
    let st = b.stream(); if (h[0] === 0x1f && h[1] === 0x8b) st = st.pipeThrough(new DecompressionStream('gzip'));
    const r = st.getReader(); let d = null, tick = performance.now();
    for (;;) {
      const { done, value } = await r.read(); if (done) break;
      if (!d) { const enc = (new TextDecoder('latin1').decode(value.slice(0, 200)).match(/encoding=["']([\w-]+)/) || [])[1]; try { d = new TextDecoder(enc || 'utf-8'); } catch (e) { d = new TextDecoder(); } }
      p.feed(d.decode(value, { stream: true }));
      if (performance.now() - tick > 30) { await sleep(0); tick = performance.now(); }   // la télécommande reste fluide
    }
    for (const k in p.out) p.out[k].sort((a, b) => a.start - b.start);
    return p.out;
  },
  /** Reprend le guide déjà enregistré, sans rien télécharger. */
  async cached(pl) { const g = await Cache.get('guide_' + pl.id); if (A.pl === pl && g && !this.data) { this.data = g; this.pid = pl.id; } },
  async load(pl, live, force) {
    if (this.pid !== pl.id) { this.data = null; this.pid = pl.id; }
    if (this.loading === pl.id) return;
    const c = await Cache.get('guide_' + pl.id); if (c && this.pid === pl.id) this.data = c;
    if (c && !force && Date.now() - c.at < 12 * 36e5) return;
    this.loading = pl.id; this.error = null;
    try {
      const main = pl.type === 'xtream' ? `${Xtream.base(pl)}/xmltv.php?username=${encodeURIComponent(pl.username)}&password=${encodeURIComponent(pl.password)}` : live.epgUrl, extra = S.get('extraepg_' + pl.id, '');
      if (!main && !extra) throw new Error(tr("cette liste n'indique pas de guide TV : ajoute un guide supplémentaire dans les réglages"));
      const ids = new Set(live.channels.map(c => c.epg).filter(Boolean)), names = new Set(live.channels.map(c => normName(c.name)).filter(Boolean)); let all = {}, err = null;
      if (main) try { all = await this.read(main, ids, pl.type === 'xtream' ? new Set() : names); } catch (e) { err = e; }
      if (extra) try { const x = await this.read(extra, ids, names); for (const k in x) if (!all[k]) all[k] = x[k]; } catch (e) { err = e; }
      if (!Object.keys(all).length) throw err || new Error(tr('guide vide'));
      const g = { at: Date.now(), p: all }; await Cache.set('guide_' + pl.id, g); if (this.pid === pl.id) this.data = g;
    } catch (e) { if (this.pid === pl.id) this.error = e.message; }
    this.loading = false;
  },
  of(ch) { const p = this.data && this.pid === (A.pl && A.pl.id) && this.data.p; return p && (ch.epg && p[ch.epg] || p['n:' + normName(ch.name)]) || []; },
  drop(id) { if (this.pid === id) this.data = null; Cache.del('guide_' + id); },
};
