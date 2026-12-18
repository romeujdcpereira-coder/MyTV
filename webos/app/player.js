'use strict';
/** Un seul lecteur vidéo, celui de la télé, déplacé entre l'aperçu et le plein écran. */
const V = $('#video');
const Player = {
  item: null, cands: [], n: 0, tries: 0, timer: 0, live: false, started: false, fit: 0,
  place(r) {                                   // null = plein écran
    const b = r ? { left: r.left + 'px', top: r.top + 'px', width: r.width + 'px', height: r.height + 'px' } : { left: 0, top: 0, width: '1920px', height: '1080px' };
    Object.assign(V.style, b); Object.assign($('#vmsg').style, b);
    V.style.objectFit = r ? 'contain' : ['contain', 'cover', 'fill'][this.fit];
  },
  msg(t) { const m = $('#vmsg'); m.textContent = t || ''; m.style.display = t ? 'flex' : 'none'; },
  liveUrls(ch) {
    const pref = S.get('format', 'auto');
    let m, hls, ts;
    if (ch.sid != null) { const b = `${Xtream.base(A.pl)}/live/${Xtream.cred(A.pl)}/${ch.sid}`; hls = b + '.m3u8'; ts = b + '.ts'; }
    else if ((m = ch.url.match(/^(https?:\/\/[^/]+)\/(?:live\/)?([^/]+)\/([^/]+)\/(\d+)(?:\.(ts|m3u8))?$/i))) { const b = `${m[1]}/live/${m[2]}/${m[3]}/${m[4]}`; hls = b + '.m3u8'; ts = b + '.ts'; }
    else return [ch.url];
    const out = pref === 'ts' ? [ts, hls] : [hls, ts];
    if (ch.url && !out.includes(ch.url)) out.push(ch.url);
    return out;
  },
  playLive(ch) { this.start(ch, this.liveUrls(ch), true, 0); },
  playVod(item, url, at) {
    const x = (url.split('?')[0].match(/\.(\w+)$/) || [])[1] || '', c = [{ u: url }, { u: url, typed: true }];
    if (x && !/^mp4$/i.test(x) && /\/(movie|series)\//.test(url)) c.push({ u: url.replace(/\.\w+(\?|$)/, '.mp4$1') });   // certains serveurs convertissent à la demande
    this.start(item, c, false, at || 0);
  },
  start(item, cands, live, at) { this.err = 0; this.item = item; this.cands = cands; this.live = live; this.at = at; this.n = 0; this.tries = 0; this.started = false; this.failed = false; this.go(); },
  go() {
    clearTimeout(this.timer); clearInterval(this.watch); Shift.stop(); this.frozen = 0;
    this.unload();                             // beaucoup d'abonnements n'autorisent qu'une connexion : on libère avant
    const c = this.cands[this.n], u = c.u || c, typed = c.u ? !!c.typed : true;
    const s = document.createElement('source'); s.src = u;
    const x = (u.split('?')[0].match(/\.(\w+)$/) || [])[1];
    const t = { m3u8: 'application/vnd.apple.mpegurl', ts: 'video/mp2t', mp4: 'video/mp4', mkv: 'video/x-matroska' }[(x || '').toLowerCase()];
    if (t && typed && window.PalmSystem) s.type = t;
    s.onerror = () => this.fail(s);
    this.src = s; this.started = false;
    V.append(s); V.style.display = 'block'; V.load();
    this.msg(this.tries ? tr('Nouvel essai…') : tr('Connexion…'));
    const p = V.play(); if (p) p.catch(() => {});
    this.timer = setTimeout(() => this.fail(s), this.live ? 15000 : 40000);
  },
  fail(s) {
    if (!s || s !== this.src || !this.item) return;
    if (V.error) this.err = V.error.code;  // erreur d'une chaîne déjà quittée
    clearTimeout(this.timer); clearInterval(this.watch);
    if (this.n < this.cands.length - 1) { this.n++; this.go(); return; }
    if (this.tries < (this.live ? 2 : 1)) {
      this.tries++; this.n = 0; if (!this.live && V.currentTime > 5) this.at = V.currentTime;
      this.msg(tr('Nouvel essai…')); this.src = null; this.timer = setTimeout(() => this.go(), 2000); return;
    }
    this.src = null; this.unload(); this.failed = true;
    const u = this.cands[0].u || this.cands[0], x = ((u.split('?')[0].match(/\.(\w+)$/) || [])[1] || '?').toUpperCase();
    this.msg(this.live ? tr('Ce flux ne peut pas être lu sur cette télé') : this.err === 2 ? tr('Le serveur a coupé la connexion (fichier %s). Réessaie dans un moment.', x) : tr('La télé refuse ce fichier (format %s, code %s)', x, this.err || 0));
  },
  // ----- pause du direct -----
  get paused() { return this.live && !!this.item && (this.frozen > 0 || Shift.on && Shift.pausedAt > 0); },
  async pauseLive() {
    if (!this.live || !this.item || this.failed || this.paused) return;
    if (Shift.hls) { V.pause(); Shift.pausedAt = Date.now(); return; }
    V.pause(); this.frozen = Date.now(); clearTimeout(this.timer); clearInterval(this.watch); this.src = null; this.msg('');
    const it = this.item, url = this.cands.find(u => /\.m3u8(\?|$)/i.test(u)), still = () => this.item === it && this.frozen > 0;
    if (!url || !window.Hls || !Hls.isSupported()) return;
    let ok = await Shift.start(url);           // l'image reste figée à l'écran
    if (!ok && still()) { this.unload(); ok = await Shift.start(url); }   // une seule connexion autorisée : on libère l'autre
    if (ok && !still()) { if (this.item !== it) Shift.stop(); return; }
    if (ok) Shift.pausedAt = this.frozen;
  },
  resumeLive() {
    if (!this.paused) return;
    if (Shift.hls) { Shift.pausedAt = 0; V.play(); return; }
    this.frozen = 0;
    if (!Shift.on || !Shift.segs.length) { this.tries = 0; this.go(); return; }   // rien d'enregistré : retour au direct
    this.unload(); this.started = false; this.msg(tr('Connexion…')); V.style.display = 'block';
    const ko = () => { toast(tr('Relecture impossible pour cette chaîne : retour au direct')); this.goLive(); };
    try { Shift.play(V, ko); } catch (e) { ko(); }
  },
  goLive() { this.n = 0; this.tries = 0; this.go(); },
  delay() { return this.frozen && !Shift.on ? Date.now() - this.frozen : Shift.delay(V); },
  unload() { Shift.detach(); V.pause(); V.removeAttribute('src'); V.replaceChildren(); V.load(); },
  stop() { clearTimeout(this.timer); clearInterval(this.watch); this.src = null; this.item = null; this.frozen = 0; this.unload(); Shift.stop(); V.style.display = 'none'; this.msg(''); },
  tracks(kind) { const t = kind === 'audio' ? V.audioTracks : V.textTracks; return t ? Array.from(t) : []; },
};
V.onloadedmetadata = () => { if (!Player.live && Player.at > 0) { V.currentTime = Player.at; Player.at = 0; } };
V.onplaying = () => {
  if (!Player.item) return;
  clearTimeout(Player.timer); clearInterval(Player.watch); Player.started = true; Player.msg('');
  // Le direct peut se figer sans erreur : au bout de 12 s sans avancer, on se reconnecte.
  const s = Player.src; let last = V.currentTime, t = Date.now();
  if (Player.live) Player.watch = setInterval(() => {
    if (V.currentTime !== last) { if (Date.now() - t > 0) Player.tries = 0; last = V.currentTime; t = Date.now(); Player.msg(''); }
    else if (Shift.hls) { if (V.paused) t = Date.now(); else if (Date.now() - t > 25000) Player.goLive(); }
    else if (!V.paused && Date.now() - t > 12000) { Player.n = Math.max(0, Player.n - 1); Player.fail(s); }
  }, 1000);
};
V.onwaiting = () => { if (Player.started) Player.msg('…'); };
V.ontimeupdate = () => { if (Player.started && $('#vmsg').textContent === '…') Player.msg(''); };
V.onerror = () => Player.fail(Player.src);
V.onended = () => { if (Player.live) Player.fail(Player.src); else if (Player.onEnd) Player.onEnd(); };
