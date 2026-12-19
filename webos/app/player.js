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
    else if (ch.ref && Svc.ok() && Svc.port) return [ch.url, Svc.base() + '/p?ref=' + encodeURIComponent(ch.ref) + '&u=' + encodeURIComponent(ch.url)];   // la TV ne peut pas envoyer la page d'origine : le relais le fait
    else return [ch.url];
    const js = window.Hls && Hls.isSupported() && pref !== 'native' && !this.nojs().includes(this.key(ch));
    let out = pref === 'ts' ? [ts, hls] : js ? [{ u: hls, js: true }, hls, ts] : [hls, ts];
    // Forme courte des listes M3U (sans /live/ ni extension) : certains serveurs ne servent certaines chaînes que comme ça.
    const plain = { u: ts.replace('/live/', '/').replace(/\.ts$/, ''), mime: 'video/mp2t' };
    if (S.get('form', '') === 'plain') out.unshift(plain); else out.push(plain);
    // Autres adresses de la même chaîne : source directe et adresse de diffusion annoncée par le serveur.
    const extra = [], alt = A.live && A.live.alt, mine = ch.sid != null && Xtream.base(A.pl);
    if (ch.ds) extra.push(ch.ds);
    if (alt && mine && alt.toLowerCase() !== mine.toLowerCase()) { const b = `${alt}/live/${Xtream.cred(A.pl)}/${ch.sid}`; extra.push(b + '.ts', b + '.m3u8'); }
    out = out.concat(extra.filter(u => !out.includes(u)));
    const ua = S.get('ua', '');
    if (ua && Svc.ok() && Svc.port) {   // le fournisseur ne sert que certains lecteurs : on passe par le relais de la TV
      const p = u => Svc.base() + '/p?ua=' + ua + '&u=' + encodeURIComponent(u);
      out = [...out.map(c => c.u ? { ...c, u: p(c.u) } : p(c)), hls, ts];
    }
    if (ch.url && !out.includes(ch.url)) out.push(ch.url);
    return out;
  },
  key(ch) { return String(ch.sid != null ? ch.sid : ch.url); },
  nojs() { return S.get('nojs', []); },
  /** Chaîne que hls.js ne sait pas lire (son MP2, AC-3…) : la prochaine fois, lecteur de la TV directement. */
  markNoJs() { const k = this.item && this.key(this.item), l = this.nojs().filter(x => x !== k); if (!k) return; l.unshift(k); S.set('nojs', l.slice(0, 300)); },
  playLive(ch) {
    this.want = ch;
    if ((S.get('ua', '') || ch.ref) && Svc.ok() && !Svc.port) {   // relais pas encore démarré
      this.stop(); V.style.display = 'block'; this.msg(tr('Connexion…'));
      Svc.ensure().catch(() => {}).then(() => { if (this.want === ch) this.start(ch, this.liveUrls(ch), true, 0); });
      return;
    }
    this.start(ch, this.liveUrls(ch), true, 0);
  },
  playVod(item, url, at) {
    this.want = null;
    if (Svc.ok() && /\.(mkv|avi|mp4|m4v)(\?|$)/i.test(url)) {           // son DTS, TrueHD… : la TV ne le lit pas, on convertit d'emblée
      this.start(item, [{ u: url }], false, at || 0, true); this.msg(tr('Connexion…'));
      probe(url, 8000).then(d => { if (this.item !== item) return; if (d.tenbit) { this.failed = true; this.msg(tr('Ce film ne peut pas être lu sur cette TV') + '\n' + d.text + '\n' + tr('Il se lit sur la Shield ou le téléphone.')); return; } if (d.bad) this.playConv(); else { this.playVod2(item, url, at); } });
      return;
    }
    this.playVod2(item, url, at);
  },
  playVod2(item, url, at) {
    const x = (url.split('?')[0].match(/\.(\w+)$/) || [])[1] || '', c = [{ u: url }, { u: url, typed: true }];
    if (x && !/^mp4$/i.test(x) && /\/(movie|series)\//.test(url)) c.push({ u: url.replace(/\.\w+(\?|$)/, '.mp4$1') });   // certains serveurs convertissent à la demande
    this.start(item, c, false, at || 0);
  },
  start(item, cands, live, at, hold) { this.log = []; this.conv = null; this.triedConv = false; this.convErr = ''; this.err = 0; this.why = ''; if (hold) { Object.assign(this, { item, cands, live, at, n: 0, tries: 0, started: false, failed: false }); this.unload(); V.style.display = 'block'; return; } this.item = item; this.cands = cands; this.live = live; this.at = at; this.n = 0; this.tries = 0; this.started = false; this.failed = false; this.go(); },
  go() {
    clearTimeout(this.timer); clearInterval(this.watch); Shift.stop(); this.frozen = 0;
    this.unload();                             // beaucoup d'abonnements n'autorisent qu'une connexion : on libère avant
    const c = this.cands[this.n], u = c.u || c, typed = c.u ? !!c.typed : true;
    if (c.js) { this.goJs(u); return; }
    const s = document.createElement('source'); s.src = u;
    const x = (u.split('?')[0].match(/\.(\w+)$/) || [])[1];
    const t = { m3u8: 'application/vnd.apple.mpegurl', ts: 'video/mp2t', mp4: 'video/mp4', mkv: 'video/x-matroska' }[(x || '').toLowerCase()];
    if (t && typed && window.PalmSystem) s.type = t;
    if (c.mime && window.PalmSystem) s.type = c.mime;
    s.onerror = () => { this.why = 'src'; this.fail(s); };
    this.src = s; this.started = false;
    V.append(s); V.style.display = 'block'; V.load();
    this.msg(this.tries ? tr('Nouvel essai…') : tr('Connexion…'));
    const p = V.play(); if (p) p.catch(() => {});
    this.timer = setTimeout(() => { this.why = 'timeout'; this.fail(s); }, this.live ? 15000 : 40000);
  },
  /** Direct lu par hls.js : réserve de 30 s et reprise sur place des coupures réseau, au lieu du lecteur de la TV. */
  goJs(u) {
    const s = { js: true }; this.src = s; this.started = false;
    const h = this.hlsjs = new Hls({ enableWorker: false, liveSyncDurationCount: 3, liveMaxLatencyDurationCount: 12, maxBufferLength: 30, maxMaxBufferLength: 60, backBufferLength: 10,
      manifestLoadingMaxRetry: 8, levelLoadingMaxRetry: 8, fragLoadingMaxRetry: 8, manifestLoadingRetryDelay: 1000, levelLoadingRetryDelay: 1000, fragLoadingRetryDelay: 1000 });
    let net = 0, med = 0;
    h.on(Hls.Events.FRAG_BUFFERED, () => { net = 0; });
    const bad = (why, keep) => { if (this.src !== s) return; this.why = 'hlsjs ' + why; if (!keep) this.markNoJs(); this.fail(s); };
    h.on(Hls.Events.BUFFER_CODECS, (e, d) => {      // format que la TV refuse par ce chemin : on passe tout de suite à son lecteur
      for (const k in d) { const t = d[k], ty = t && t.container && (t.codec ? `${t.container};codecs="${t.codec}"` : t.container); if (ty && window.MediaSource && !MediaSource.isTypeSupported(ty)) { bad(k + ' ' + (t.codec || t.container)); return; } }
    });
    h.on(Hls.Events.ERROR, (e, d) => {
      if (!d.fatal || this.src !== s) return;
      if (d.type === Hls.ErrorTypes.NETWORK_ERROR && net++ < 5 && this.started) { setTimeout(() => { if (this.src === s) h.startLoad(); }, 1500); return; }
      if (d.type === Hls.ErrorTypes.MEDIA_ERROR && !this.started) { bad(d.details); return; }
      if (d.type === Hls.ErrorTypes.MEDIA_ERROR && med++ < 3) { h.recoverMediaError(); return; }
      this.why = 'hlsjs ' + d.details; this.fail(s);
    });
    h.on(Hls.Events.MANIFEST_PARSED, () => { const p = V.play(); if (p) p.catch(() => {}); });
    h.loadSource(u); h.attachMedia(V); V.style.display = 'block';
    this.msg(this.tries ? tr('Nouvel essai…') : tr('Connexion…'));
    this.timer = setTimeout(() => bad('timeout', true), 9000);
  },
  /** Le direct ne démarre pas : on dit ce que chaque essai a donné et ce que répond le serveur. */
  liveFail() {
    const it = this.item, d = this.diag = { log: [...new Set(this.log || [])].slice(-6).join(' · '), srv: '…', ua: Svc.ok() ? tr('identités : test en cours…') : '', acc: '', hosts: '' };
    const raw = this.cands.map(c => c.u || c).filter(u => !u.startsWith('http://127.0.0.1'));
    d.hosts = tr('adresses') + ' : ' + [...new Set(raw.map(u => { try { return new URL(u).host; } catch (e) { return '?'; } }))].join(', ');
    this.render();
    const u = raw.find(u => /\.m3u8(\?|$)/i.test(u)) || raw[0];
    const x = new XMLHttpRequest(); x.open('GET', u); x.timeout = 10000;
    x.onloadend = () => {
      if (this.item !== it || !this.failed) return;
      const body = String(x.responseText || ''), segs = (body.match(/#EXTINF/g) || []).length;
      d.srv = x.status ? tr('serveur %s', x.status) + (x.status === 200 ? (/#EXTM3U/.test(body) ? ' · ' + segs + ' ' + tr('morceaux') : ' · ' + tr('réponse vide ou inattendue')) : '') : tr('serveur injoignable');
      this.render(); this.uaTry(it);   // après cette requête : une seule connexion autorisée
    };
    x.send();
    if (A.pl && A.pl.type === 'xtream') Xtream.api(A.pl, null, '', 10000).then(r => {    // connexions utilisées par le compte
      const ui = r && r.user_info; if (!ui || this.item !== it || !this.failed) return;
      d.acc = tr('connexions') + ' ' + (ui.active_cons != null ? ui.active_cons : '?') + '/' + (ui.max_connections != null ? ui.max_connections : '?'); this.render();
    }, () => {});
  },
  render() {
    const d = this.diag; if (!d) return;
    this.msg([tr('Ce flux ne peut pas être lu sur cette télé'), d.log, [d.srv, d.acc].filter(Boolean).join(' · '), d.hosts, d.ua].filter(Boolean).join('\n'));
  },
  /** Teste quelles identités de lecteur le serveur accepte ; si une marche, on la garde et on relance la chaîne. */
  async uaTry(it) {
    const d = this.diag;
    if (!Svc.ok() || !d) return;
    const raw = this.cands.map(c => c.u || c).filter(u => !u.startsWith('http://127.0.0.1')), ts = raw.find(u => /\/live\/.*\.ts(\?|$)/i.test(u));
    const forms = ts ? [['live', ts, ''], ['plain', ts.replace('/live/', '/').replace(/\.ts$/, ''), 'tv,ott,vlc,tivimate']] : [['live', raw[0], '']];
    const okk = x => x.status === 200 && x.bytes >= 1880, lines = [];
    try {
      await Svc.ensure();
      for (const [form, u, l] of forms) {
        const r = JSON.parse(await Svc.get('/ua?u=' + encodeURIComponent(u) + (l ? '&l=' + l : '')));
        if (this.item !== it) return;
        if (!r.results) { d.ua = tr('identités : service de la TV trop ancien, réinstalle la version perso'); this.render(); return; }
        lines.push((form === 'plain' ? 'M3U' : 'LIVE') + ' : ' + r.results.map(x => x.ua + ' ' + (okk(x) ? 'OK' : x.status || x.err)).join(' · '));
        d.ua = tr('identités') + '\n' + lines.join('\n'); this.render();
        const good = r.results.find(okk);
        if (good) {
          const same = (S.get('ua', '') || 'tv') === good.ua && (S.get('form', '') || 'live') === form;
          if (same || this.uaTried === this.key(it)) return;
          this.uaTried = this.key(it); S.set('ua', good.ua === 'tv' ? '' : good.ua); S.set('form', form === 'plain' ? 'plain' : '');
          this.msg(tr('Nouvel essai…') + '\n' + d.ua);
          setTimeout(() => { if (this.item === it) this.playLive(it); }, 1500);
          return;
        }
      }
    } catch (e) { d.ua = tr('identités') + ' : ' + e.message; this.render(); }
  },
  fail(s) {
    if (!s || s !== this.src || !this.item) return;
    if (this.conv) { this.convFail(s); return; }
    if (V.error) { this.err = V.error.code; this.why = 'media'; }  // erreur d'une chaîne déjà quittée
    clearTimeout(this.timer); clearInterval(this.watch);
    if (this.live && this.log) { const c = this.cands[this.n] || '', u = c.u || c; this.log.push((c.js ? 'HLS.JS' : c.mime ? 'TS2' : /\.ts(\?|$)/i.test(u) ? 'TS' : 'HLS') + ' : ' + (this.why || '?') + (this.err ? ' ' + this.err : '')); this.err = 0; this.why = ''; }
    if (this.n < this.cands.length - 1) {
      this.n++;
      if (this.live) this.go(); else { this.unload(); this.src = null; const it = this.item; this.timer = setTimeout(() => { if (this.item === it) this.go(); }, 1500); }   // l'abonnement libère sa connexion
      return;
    }
    if (this.tries < (this.live ? 2 : 1)) {
      this.tries++; this.n = 0; if (!this.live && V.currentTime > 5) this.at = V.currentTime;
      this.msg(tr('Nouvel essai…')); this.src = null; this.timer = setTimeout(() => this.go(), 2000); return;
    }
    this.src = null; this.unload(); this.failed = true;
    if (this.live) { this.liveFail(); return; }
    const u = this.cands[0].u || this.cands[0], it = this.item;
    if (!this.triedConv && Svc.ok()) { this.failed = false; this.playConv(); return; }
    this.msg(tr('Analyse du fichier…'));
    probe(u).then(d => { if (this.item === it && this.failed) this.msg(tr('La télé refuse ce fichier') + '\n' + [d.text, this.convErr ? tr('convertisseur : %s', this.convErr) : '', tr('raison : %s', { media: tr('format refusé') + ' (' + this.err + ')', src: tr('fichier non ouvert'), timeout: tr('pas de réponse') }[this.why] || '?')].filter(Boolean).join('  ·  ')); });
  },
  // ----- films convertis par le service de la TV -----
  /** Film converti : une seule connexion au fournisseur, la durée et les pistes viennent du convertisseur. */
  async playConv() {
    const it = this.item, u = this.cands[0].u || this.cands[0], at = this.at || 0; this.triedConv = true;
    clearTimeout(this.timer); this.src = null; this.unload(); V.style.display = 'block'; this.msg(tr('Conversion du son…'));
    try { await Svc.ensure(); } catch (e) { if (this.item !== it) return; this.convErr = e.message; this.failed = true; this.fail2(); return; }
    if (this.item !== it) return;
    this.conv = { u, dur: 0, audios: [], a: 0, off: 0, modes: ['hls', 'hlsjs', 'ts'], m: 0, why: [] };
    await sleep(1500); if (this.item !== it) return;            // laisse le fournisseur fermer la lecture d'essai
    this.convGo(at);
  },
  /** Essaie le HLS lu par la TV, puis le même HLS lu par l'appli, puis un flux MPEG-TS continu. */
  async convGo(ss) {
    const c = this.conv, x = c.audios[c.a] || {}, it = this.item, run = c.run = (c.run || 0) + 1, mode = c.modes[c.m]; c.off = Math.max(0, Math.floor(ss)); this.at = 0;
    clearTimeout(this.timer); this.src = null; this.unload(); this.started = false; V.style.display = 'block'; this.msg(tr('Conversion du son…'));
    const q = `u=${encodeURIComponent(c.u)}&ss=${c.off}&a=${c.a}&c=${encodeURIComponent(x.codec || '')}&ch=${x.ch || 6}&r=${c.m ? 0 : 1}`;
    const gone = () => this.item !== it || c.run !== run;
    let url = Svc.base() + '/t?' + q, type = 'video/mp2t';
    if (mode !== 'ts') {
      if (!(mode === 'hlsjs' && c.hls && c.hls.off === c.off)) {
        try {
          const r = JSON.parse(await Svc.get('/h/start?' + q)); if (gone()) return;
          if (!r.id) throw new Error(r.error || '?');
          if (r.dur) c.dur = r.dur; if (r.audios && r.audios.length) c.audios = r.audios;
          c.hls = { url: Svc.base() + `/h/${r.id}/p.m3u8`, off: c.off };
        } catch (e) { if (gone()) return; c.why.push(mode.toUpperCase() + ' : ' + e.message); this.convNext(); return; }
      }
      url = c.hls.url; type = 'application/vnd.apple.mpegurl';
    }
    const s = { conv: true }; this.src = s;
    if (mode === 'hlsjs') {
      if (!window.Hls || !Hls.isSupported()) { c.why.push('HLS.JS : ' + tr('non disponible')); this.convNext(); return; }
      const h = this.hlsjs = new Hls({ startPosition: 0, enableWorker: false, maxBufferLength: 30 });
      h.on(Hls.Events.ERROR, (e, d) => { if (d.fatal && this.src === s) { c.detail = d.details + (d.reason ? ' ' + d.reason : ''); this.convFail(s); } });
      h.on(Hls.Events.MANIFEST_PARSED, () => { const p = V.play(); if (p) p.catch(() => {}); });
      h.loadSource(url); h.attachMedia(V);
    } else {
      const e = document.createElement('source'); e.src = url; if (window.PalmSystem) e.type = type;
      e.onerror = () => this.convFail(s); V.append(e); V.load(); const p = V.play(); if (p) p.catch(() => {});
    }
    this.timer = setTimeout(() => this.convFail(s), 45000);
  },
  convNext() {
    const c = this.conv, it = this.item, run = c.run;
    if (c.m < c.modes.length - 1) { c.m++; const t = c.modes[c.m] === 'hlsjs' && c.hls ? 0 : 4000; setTimeout(() => { if (this.item === it && c.run === run) this.convGo(c.off); }, t); return; }
    clearTimeout(this.timer); this.src = null; this.unload(); this.failed = true;
    Svc.get('/log').then(t => {
      try {
        const st = JSON.parse(t).stat || {}, k = v => Math.round((v || 0) / 1024);
        if (st.hls) c.why.push(tr('la TV a demandé : HLS %d fois (%d Ko, %d morceaux prêts), TS %d fois (%d Ko)', st.hls.reqs, k(st.hls.bytes), st.hls.segs, st.ts.reqs, k(st.ts.bytes)) + (st.err ? ' · ' + st.err : ''));
        else c.why.push(tr('la TV a demandé %d fois (%d Ko)', st.reqs || 0, k(st.bytes)) + (st.err ? ' · ' + st.err : ''));
      } catch (e) { /* rien */ }
    }, () => {}).then(() => { this.convErr = c.why.join(' · ') || tr('la télé refuse aussi le flux converti'); this.fail2(); });
  },
  convFail(s) {
    if (!s || s !== this.src || !this.item || !this.conv) return;
    clearTimeout(this.timer); const c = this.conv;
    c.why.push(c.modes[c.m].toUpperCase() + ' : ' + (c.detail || (V.error ? tr('format refusé') + ' (' + V.error.code + ')' : tr('pas de réponse')))); c.detail = '';
    this.src = null; this.unload(); this.convNext();
  },
  /** Message final quand rien n'a marché. */
  fail2() {
    const u = this.cands[0].u || this.cands[0], it = this.item; this.msg(tr('Analyse du fichier…'));
    probe(u).then(d => { if (this.item === it && this.failed) this.msg(tr('La télé refuse ce fichier') + '\n' + [d.text, this.convErr ? tr('convertisseur : %s', this.convErr) : ''].filter(Boolean).join('  ·  ')); });
  },
  convAudio(i) { const c = this.conv; if (!c) return; c.a = i; c.why = []; c.hls = null; c.m = c.modes[c.m] === 'ts' ? c.m : 0; this.convGo(this.pos()); },
  /** Position et durée, aussi pour un film converti (qui repart de zéro à chaque saut). */
  pos() { return this.conv ? this.conv.off + V.currentTime : V.currentTime; },
  len() { return this.conv ? this.conv.dur || NaN : V.duration; },
  seekTo(t) { const c = this.conv; if (c) { c.why = []; c.hls = null; if (c.modes[c.m] === 'hlsjs') c.m = 0; this.convGo(t); } else V.currentTime = t; },

  // ----- pause du direct -----
  get paused() { return this.live && !!this.item && (this.frozen > 0 || Shift.on && Shift.pausedAt > 0); },
  async pauseLive() {
    if (!this.live || !this.item || this.failed || this.paused) return;
    if (Shift.hls) { V.pause(); Shift.pausedAt = Date.now(); return; }
    V.pause(); this.frozen = Date.now(); clearTimeout(this.timer); clearInterval(this.watch); this.src = null; this.msg('');
    const it = this.item, url = this.cands.map(c => c.u || c).find(u => /\.m3u8(\?|$)/i.test(u)), still = () => this.item === it && this.frozen > 0;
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
  unload() { Shift.detach(); if (this.hlsjs) { try { this.hlsjs.destroy(); } catch (e) { /* rien */ } this.hlsjs = null; } V.pause(); V.removeAttribute('src'); V.replaceChildren(); V.load(); },
  stop() { clearTimeout(this.timer); clearInterval(this.watch); this.src = null; this.item = null; this.conv = null; this.frozen = 0; this.unload(); Shift.stop(); V.style.display = 'none'; this.msg(''); },
  tracks(kind) { const t = kind === 'audio' ? V.audioTracks : V.textTracks; return t ? Array.from(t) : []; },
};
V.onloadedmetadata = () => { if (!Player.live && !Player.conv && Player.at > 0) { V.currentTime = Player.at; Player.at = 0; } };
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
V.onerror = () => { if (Player.hlsjs && !Player.conv) return; if (Player.conv) { if (!Player.hlsjs) Player.convFail(Player.src); } else Player.fail(Player.src); };
V.onended = () => { if (Player.live) Player.fail(Player.src); else if (Player.onEnd) Player.onEnd(); };

/** Lit le début d'un film pour dire ce qu'il contient (serveur, format, codecs). */
function probe(url, timeout) {
  return new Promise(ok => {
    const x = new XMLHttpRequest(), host = h => { try { return new URL(h).host; } catch (e) { return '?'; } };
    x.open('GET', url); x.responseType = 'arraybuffer'; x.timeout = timeout || 20000;
    try { x.setRequestHeader('Range', 'bytes=0-524287'); } catch (e) { /* rien */ }
    x.onload = () => {
      const b = new Uint8Array(x.response || new ArrayBuffer(0)), t = new TextDecoder('latin1').decode(b), out = [tr('serveur %s', x.status)];
      if (x.responseURL && host(x.responseURL) !== host(url)) out.push(tr('redirigé'));
      if (x.status >= 400 || !b.length) { out.push(x.status === 401 || x.status === 403 || x.status === 458 ? tr('connexion refusée (une seule connexion autorisée ?)') : tr('fichier vide')); ok({ text: out.join('  ·  '), bad: false }); return; }
      const k = new Set();
      if (b[0] === 0x1a && b[1] === 0x45) { k.add('MKV'); for (const m of t.matchAll(/[VA]_(MPEG4\/ISO\/AVC|MPEGH\/ISO\/HEVC|AV1|VP9|MPEG2|MS\/VFW\/FOURCC|AAC|AC3|EAC3|DTS|TRUEHD|MLP|OPUS|VORBIS|FLAC|MPEG\/L3|MPEG\/L2|PCM\/INT\/LIT)/g)) k.add(m[0]); }
      else if (t.slice(4, 8) === 'ftyp') { k.add('MP4'); for (const m of t.matchAll(/(avc1|hvc1|hev1|dvh1|av01|mp4a|ac-3|ec-3|dtsc|dtsh|dtsl|Opus)/g)) k.add(m[0]); }
      else if (t.startsWith('RIFF')) k.add('AVI'); else if (b[0] === 0x47) k.add('TS'); else k.add(tr('format inconnu'));
      const nice = { V_MPEG4_ISO_AVC: 'H.264', V_MPEGH_ISO_HEVC: 'HEVC', avc1: 'H.264', hvc1: 'HEVC', hev1: 'HEVC', dvh1: 'Dolby Vision', A_AC3: 'AC3', A_EAC3: 'E-AC3', 'ac-3': 'AC3', 'ec-3': 'E-AC3', A_AAC: 'AAC', mp4a: 'AAC', A_DTS: 'DTS', dtsc: 'DTS', dtsh: 'DTS-HD', dtsl: 'DTS-HD', A_TRUEHD: 'TrueHD' };
      out.push([...k].map(c => nice[c.replace(/\//g, '_')] || c.replace(/^[VA]_/, '')).join(' '));
      // Profil H.264 : le 10 bits (High 10) et le 4:2:2 / 4:4:4 ne sont pas décodés par les TV LG.
      let prof = 0;
      const at = Math.max(t.indexOf('V_MPEG4/ISO/AVC'), t.indexOf('avcC'));
      if (at >= 0) {
        if (t.startsWith('avcC', at)) prof = b[at + 5];
        else for (let i = at; i < Math.min(b.length - 12, at + 400); i++) if (b[i] === 0x63 && b[i + 1] === 0xA2) {
          let n = 1; while (n < 8 && !(b[i + 2] & (0x80 >> (n - 1)))) n++;
          if (b[i + 2 + n] === 1) { prof = b[i + 3 + n]; break; }
        }
      }
      const tenbit = [110, 122, 244].includes(prof);
      if (tenbit) out.push(tr('image H.264 10 bits : la TV LG ne sait pas la décoder'));
      const bad = ['A_DTS', 'dtsc', 'dtsh', 'dtsl', 'A_TRUEHD', 'A_MLP', 'A_PCM/INT/LIT', 'A_FLAC', 'A_OPUS', 'A_VORBIS'].some(c => k.has(c));
      if (bad) out.push(tr('son DTS/TrueHD : cause probable'));
      ok({ text: out.join('  ·  '), bad, tenbit });
    };
    x.onerror = x.ontimeout = () => ok({ text: tr('serveur injoignable'), bad: false });
    x.send();
  });
}

/** Service de la TV qui convertit le son des films (installé avec l'appli). */
const Svc = {
  port: 0, p: null, down: false,
  ok() { return !!window.PalmServiceBridge && !this.down; },
  base() { return 'http://127.0.0.1:' + this.port; },
  ensure() {
    if (this.port) return Promise.resolve(this.port);
    if (!this.p) this.p = new Promise((ok, ko) => {
      let done = false; const b = this.b = new PalmServiceBridge();
      const end = (e, port) => { if (done) return; done = true; clearTimeout(t); if (e) { this.p = null; ko(e); } else { this.port = port; ok(port); } };
      const t = setTimeout(() => end(new Error(tr('le convertisseur ne démarre pas'))), 20000);
      b.onservicecallback = m => { let r; try { r = JSON.parse(m); } catch (e) { return; } if (r.port && r.bin) end(null, r.port); else if (!done) { if (/ffmpeg/.test(r.errorText || '')) this.down = true; end(new Error(r.errorText || tr('le convertisseur ne démarre pas'))); } };
      b.call('luna://com.romeu.mytv.service/start', JSON.stringify({ subscribe: true }));   // l'abonnement garde le service actif
    });
    return this.p;
  },
  get(path) {
    return new Promise((ok, ko) => {
      const x = new XMLHttpRequest(); x.open('GET', this.base() + path); x.timeout = 60000;
      x.onload = () => ok(x.responseText);
      x.onerror = x.ontimeout = () => { this.port = 0; this.p = null; ko(new Error(tr('le convertisseur ne répond pas'))); };
      x.send();
    });
  },
};
