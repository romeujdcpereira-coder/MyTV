'use strict';
/**
 * Pause du direct. Pendant la pause, les morceaux du flux HLS sont enregistrés sur la télé ;
 * à la reprise, ils sont relus dans l'ordre pendant que l'enregistrement continue.
 */
const Shift = {
  MAX: 1800,                                   // 30 min de retard au plus
  on: false, segs: [], end: 0, pausedAt: 0, hls: null, run: 0, mem: null, db: null,
  open() {
    return this.db || (this.db = new Promise(ok => {
      try {
        const r = indexedDB.open('mytv-shift', 1);
        r.onupgradeneeded = () => r.result.createObjectStore('s');
        r.onsuccess = () => ok(r.result); r.onerror = r.onblocked = () => ok(null);
      } catch (e) { ok(null); }
      setTimeout(() => ok(null), 4000);
    }));
  },
  async io(mode, fn) {
    const db = await this.open(); if (!db) throw new Error('db');
    return new Promise((ok, ko) => { const t = db.transaction('s', mode), r = fn(t.objectStore('s')); t.oncomplete = () => ok(r && r.result); t.onerror = t.onabort = () => ko(t.error || new Error('db')); });
  },
  async put(k, buf) {
    if (!this.mem) try { await this.io('readwrite', s => s.put(buf, k)); return; } catch (e) { this.mem = new Map(); }
    this.mem.set(k, buf);
    let n = 0; for (const b of this.mem.values()) n += b.byteLength;
    while (n > 150e6 && this.segs.length > 1) { const x = this.segs.shift(), b = this.mem.get(x.k); n -= b ? b.byteLength : 0; this.mem.delete(x.k); }
  },
  async get(k) { return this.mem && this.mem.get(k) || this.io('readonly', s => s.get(k)); },
  del(k) { if (this.mem) this.mem.delete(k); this.io('readwrite', s => s.delete(k)).catch(() => {}); },
  wipe() { this.mem = null; return this.io('readwrite', s => s.clear()).catch(() => {}); },
  fetch(url, type) {
    return new Promise((ok, ko) => {
      const x = new XMLHttpRequest(); x.open('GET', url); x.timeout = 20000; x.responseType = type || 'text';
      x.onload = () => x.status >= 200 && x.status < 300 ? ok({ data: x.response, url: x.responseURL || url }) : ko(new Error('http ' + x.status));
      x.onerror = x.ontimeout = () => ko(new Error('net')); x.send();
    });
  },
  /** Commence l'enregistrement. Rend faux si le flux ne s'y prête pas. */
  async start(url) {
    const me = ++this.run; await this.wipe(); if (me !== this.run) return false;
    Object.assign(this, { on: true, segs: [], end: 0, pausedAt: Date.now(), last: -1, target: 6, head: 0 });
    try {
      let r = await this.fetch(url);
      if (/#EXT-X-STREAM-INF/.test(r.data)) {
        if (/#EXT-X-MEDIA:[^\n]*TYPE=AUDIO[^\n]*URI=/.test(r.data)) throw new Error('audio séparé');
        const L = r.data.split(/\r?\n/); let best = null, bw = -1;
        L.forEach((l, i) => { const m = l.match(/^#EXT-X-STREAM-INF.*?[:,]BANDWIDTH=(\d+)/); if (m && +m[1] > bw) { bw = +m[1]; best = L.slice(i + 1).find(x => x && x[0] !== '#'); } });
        url = new URL(best, r.url).href; r = await this.fetch(url);
      }
      if (!/#EXTINF/.test(r.data)) throw new Error('pas de HLS');
      if (me !== this.run) return false;
      this.loop(me, url, r);
      return true;
    } catch (e) { if (me === this.run) this.on = false; return false; }
  },
  async loop(me, url, r) {
    let bad = 0;
    while (me === this.run) {
      try {
        if (!r) r = await this.fetch(url);
        let list = this.parse(r); bad = 0; r = null;
        if (this.last < 0) list = list.slice(-3);
        else if (list.length && list[list.length - 1].sn < this.last - 5) this.last = list[0].sn - 1;   // le serveur a redémarré sa numérotation
        for (const s of list) {
          if (s.sn <= this.last || me !== this.run) continue;
          let d = null;
          for (let i = 0; i < 3 && !d && me === this.run; i++) try { d = (await this.fetch(s.url, 'arraybuffer')).data; } catch (e) { await sleep(500); }
          if (me !== this.run) return;
          const gap = this.last >= 0 && s.sn !== this.last + 1; this.last = s.sn;
          if (!d) { this.lost = true; continue; }
          s.k = ++this.head; s.gap = gap || this.lost; this.lost = false;
          await this.put(s.k, d); if (me !== this.run) return;
          this.segs.push(s); this.end += s.dur;
          let tot = this.segs.reduce((a, x) => a + x.dur, 0);
          while (tot > this.MAX + 60) { const x = this.segs.shift(); tot -= x.dur; this.del(x.k); }
        }
      } catch (e) { r = null; if (++bad > 10) return; }
      await sleep(Math.max(1000, this.target * 500));
    }
  },
  parse(r) {
    const out = []; let sn = 0, dur = 0, disc = false, key = '', map = '';
    const abs = l => l.replace(/URI="([^"]+)"/, (m, u) => `URI="${new URL(u, r.url).href}"`);
    for (const raw of r.data.split('\n')) {
      const l = raw.trim(); let m;
      if ((m = l.match(/^#EXT-X-MEDIA-SEQUENCE:(\d+)/))) sn = +m[1];
      else if ((m = l.match(/^#EXT-X-TARGETDURATION:([\d.]+)/))) this.target = +m[1] || 6;
      else if ((m = l.match(/^#EXTINF:([\d.]+)/))) dur = +m[1];
      else if (l.startsWith('#EXT-X-DISCONTINUITY') && !l.includes('SEQUENCE')) disc = true;
      else if (l.startsWith('#EXT-X-KEY')) key = abs(l); else if (l.startsWith('#EXT-X-MAP')) map = abs(l);
      else if (l && l[0] !== '#') {
        let k = key; if (key.includes('AES-128') && !/IV=/.test(key)) k += ',IV=0x' + sn.toString(16).padStart(32, '0');
        out.push({ sn, dur, disc, key: k, map, url: new URL(l, r.url).href }); sn++; disc = false;
      }
    }
    return out;
  },
  playlist() {
    const s = this.segs, t = Math.ceil(Math.max(1, ...s.map(x => x.dur))); let key = '', map = '', o = `#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-TARGETDURATION:${t}\n#EXT-X-MEDIA-SEQUENCE:${s[0].k}\n`;
    s.forEach((x, i) => {
      if (i && (x.disc || x.gap)) o += '#EXT-X-DISCONTINUITY\n';
      if (x.key !== key) o += (key = x.key) + '\n'; if (x.map !== map) o += (map = x.map) + '\n';
      o += `#EXTINF:${x.dur},\nhttp://shift.local/${x.k}.ts\n`;
    });
    return o;
  },
  /** Relit l'enregistrement depuis le moment de la pause. */
  play(video, onFail) {
    const total = this.segs.reduce((a, x) => a + x.dur, 0); this.base = this.end - total; this.pausedAt = 0;
    const Base = Hls.DefaultConfig.loader;
    class L extends Base {
      load(c, cfg, cb) {
        if (!c.url.startsWith('http://shift.local/')) { super.load(c, cfg, cb); return; }
        const st = this.stats, t0 = performance.now(); this.dead = false; st.loading.start = t0;
        const done = d => { if (this.dead) return; const n = d.byteLength || d.length; st.loading.first = st.loading.end = Math.max(performance.now(), t0 + 1); st.loaded = st.total = n; cb.onSuccess({ url: c.url, data: d, code: 200 }, st, c, null); };
        const n = +c.url.match(/(\d*)\.\w+$/)[1];
        if (c.url.endsWith('m3u8')) setTimeout(() => done(Shift.playlist()), 0);
        else Shift.get(n).then(d => { if (d) done(d.slice(0)); else throw 0; }).catch(() => { if (!this.dead) cb.onError({ code: 404, text: 'absent' }, c, null, st); });
      }
      abort() { this.dead = true; super.abort(); }
      destroy() { this.dead = true; super.destroy(); }
    }
    const h = this.hls = new Hls({ loader: L, startPosition: 0, maxBufferLength: 20, maxMaxBufferLength: 30, backBufferLength: 10, maxBufferSize: 30e6, liveDurationInfinity: true, enableWorker: false });
    let rec = 0;
    h.on(Hls.Events.ERROR, (e, d) => { if (!d.fatal || h !== this.hls) return; if (d.type === Hls.ErrorTypes.MEDIA_ERROR && rec++ < 2 && !/codec/i.test(d.details)) h.recoverMediaError(); else onFail(d.details); });
    h.on(Hls.Events.MANIFEST_PARSED, () => { const p = video.play(); if (p) p.catch(() => {}); });
    h.loadSource('http://shift.local/0.m3u8'); h.attachMedia(video);
  },
  delay(video) {
    if (!this.on) return 0;
    if (!this.hls) return Date.now() - this.pausedAt;
    return Math.max(0, this.end - this.base - video.currentTime) * 1000;
  },
  detach() { const h = this.hls; this.hls = null; if (h) h.destroy(); },
  stop() { if (!this.on && !this.hls) return; this.run++; this.on = false; this.detach(); this.segs = []; this.wipe(); },
};
const sleep = ms => new Promise(r => setTimeout(r, ms));
