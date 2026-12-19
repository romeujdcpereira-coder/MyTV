'use strict';
/*
 * MyTV, service de la TV LG : convertit à la volée le son des films que la TV ne sait pas lire
 * (DTS, TrueHD…) en Dolby Digital. L'image est recopiée telle quelle.
 *   luna://com.romeu.mytv.service/start  -> { port }   (abonnement : garde le service en vie)
 *   http://127.0.0.1:<port>/probe?u=URL    -> { dur, audios: [{ codec, ch, lang, def }] }
 *   http://127.0.0.1:<port>/t?u=URL&ss=SEC&a=PISTE&c=CODEC&ch=CANAUX  -> flux MPEG-TS
 * Écrit pour un Node ancien (webOS) : pas de syntaxe récente.
 */
var http = require('http');
var cp = require('child_process');
var fs = require('fs');
var path = require('path');
var urlm = require('url');
var https = require('https');

var UA = 'Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/108.0 Safari/537.36 MyTV';
var COPY = { aac: 1, ac3: 1, eac3: 1, mp3: 1, mp2: 1 };
var server = null, port = 0, bin = null, binErr = '', job = null, log = [], hls = null, stat = newStat();
function newStat() { return { hls: { reqs: 0, bytes: 0, segs: 0 }, ts: { reqs: 0, bytes: 0 }, err: '' }; }

function note(s) { log.push(new Date().toISOString().slice(11, 19) + ' ' + s); if (log.length > 60) log.shift(); }

/** Trouve un ffmpeg qui fonctionne sur cette TV (32 ou 64 bits), le rend exécutable si besoin. */
function findBin() {
  if (bin) return bin;
  var arches = process.arch === 'arm64' ? ['arm64', 'armhf'] : ['armhf', 'arm64'];
  var dirs = ['/media/developer/temp/mytv', path.join(require('os').tmpdir(), 'mytv')];
  var errs = [];
  for (var i = 0; i < arches.length; i++) {
    var src = path.join(__dirname, 'bin', arches[i], 'ffmpeg');
    if (!fs.existsSync(src)) continue;
    var tries = [src].concat(dirs.map(function (d) { return path.join(d, 'ffmpeg-' + arches[i]); }));
    for (var j = 0; j < tries.length; j++) {
      var p = tries[j];
      try {
        if (p !== src) {
          var st = fs.existsSync(p) && fs.statSync(p);
          if (!st || st.size !== fs.statSync(src).size) {
            try { fs.mkdirSync(path.dirname(p)); } catch (e) { /* existe déjà */ }
            fs.writeFileSync(p, fs.readFileSync(src));
          }
        }
        try { fs.chmodSync(p, 493); } catch (e) { /* lecture seule : essai suivant */ }
        var r = cp.spawnSync(p, ['-hide_banner', '-version'], { timeout: 15000 });
        if (r.status === 0) { bin = p; note('ffmpeg ' + p); return bin; }
        errs.push(arches[i] + ': ' + (r.error ? r.error.code || r.error.message : 'code ' + r.status));
      } catch (e) { errs.push(arches[i] + ': ' + e.message); }
    }
  }
  binErr = errs.join(' ; ') || 'ffmpeg absent';
  note('ffmpeg introuvable : ' + binErr);
  return null;
}

function json(res, code, o) {
  res.writeHead(code, { 'Content-Type': 'application/json', 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(o));
}

function stopJob() { if (job) { try { job.kill('SIGKILL'); } catch (e) { /* déjà fini */ } job = null; } }

/** Dossier où ranger les morceaux HLS (il faut pouvoir y écrire). */
function workDir() {
  var c = ['/media/developer/temp/mytv-hls', path.join(require('os').tmpdir(), 'mytv-hls'), path.join(__dirname, 'hls')];
  for (var i = 0; i < c.length; i++) {
    try { try { fs.mkdirSync(c[i]); } catch (e) { /* existe */ } fs.writeFileSync(path.join(c[i], '.w'), '1'); return c[i]; } catch (e) { /* suivant */ }
  }
  return null;
}
function clean(d) { try { fs.readdirSync(d).forEach(function (f) { try { fs.unlinkSync(path.join(d, f)); } catch (e) { /* rien */ } }); } catch (e) { /* rien */ } }

function audioArgs(q) {
  // Le son est toujours converti en Dolby Digital 5.1 au plus : pas besoin de connaître la piste d'avance.
  var a = Math.max(0, parseInt(q.a, 10) || 0), o = ['-map', '0:v:0', '-map', '0:a:' + a + '?', '-c:v', 'copy'];
  if (COPY[q.c] && q.c !== 'aac') o.push('-c:a', 'copy'); else o.push('-c:a', 'ac3', '-b:a', '640k', '-ac', q.ch && +q.ch <= 2 ? '2' : '6');
  return o.concat(['-sn', '-dn', '-max_muxing_queue_size', '4096']);
}
function inputArgs(q) {
  var ss = Math.max(0, +q.ss || 0), o = ['-hide_banner', '-loglevel', 'info', '-nostdin', '-user_agent', UA, '-reconnect', '1', '-reconnect_streamed', '1', '-reconnect_delay_max', '5'];
  if (ss > 0) o.push('-ss', String(ss));
  return o;
}

/** Lance une conversion en HLS (le format que la TV lit le mieux) ; répond quand les premiers morceaux sont prêts. */
function hlsStart(q, res) {
  stopJob();
  var d = workDir(); if (!d) { json(res, 500, { error: 'aucun dossier inscriptible' }); return; }
  clean(d);
  var id = String(Date.now()), args = inputArgs(q).concat(['-readrate', '1', '-readrate_initial_burst', '30', '-i', q.u]).concat(audioArgs(q))
    .concat(['-f', 'hls', '-hls_time', '4', '-hls_list_size', '0', '-hls_playlist_type', 'event', '-hls_flags', 'independent_segments+temp_file',
      '-hls_segment_filename', path.join(d, 's%05d.ts'), path.join(d, 'p.m3u8')]);
  var p = job = cp.spawn(bin, args), err = '', done = false, t0 = Date.now();
  hls = { id: id, dir: d, last: -1 }; if (q.r === '1') stat = newStat();
  note('hls ss=' + (q.ss || 0) + ' a=' + q.a + ' c=' + q.c + ' dans ' + d);
  p.stderr.on('data', function (x) { if (err.length < 60000) err += x; });
  p.on('error', function (e) { finish(500, { error: 'ffmpeg : ' + e.message }); });
  p.on('close', function (code) { if (job === p) job = null; if (code && code !== 255) { stat.err = lastErr(err) || 'code ' + code; note('fin ' + code + ' ' + stat.err); } finish(502, { error: stat.err || 'ffmpeg arrêté' }); });
  function finish(c, o) { if (done) return; done = true; json(res, c, o); }
  (function wait() {
    if (done) return;
    var n = 0; try { n = (fs.readFileSync(path.join(d, 'p.m3u8'), 'utf8').match(/#EXTINF/g) || []).length; } catch (e) { /* pas encore */ }
    stat.hls.segs = n;
    if (n >= 2) { note('prêt en ' + (Date.now() - t0) + ' ms'); var i = info(err); finish(200, { id: id, dur: i.dur, audios: i.audios }); return; }
    if (Date.now() - t0 > 45000) { finish(504, { error: n ? 'conversion trop lente' : 'le fournisseur n\'envoie rien (connexion déjà prise ?)' }); return; }
    setTimeout(wait, 300);
  })();
}
function hlsFile(name, res) {
  if (!hls || !/^(p\.m3u8|s\d{5}\.ts)$/.test(name)) { json(res, 404, { error: 'absent' }); return; }
  stat.hls.reqs++;
  var f = path.join(hls.dir, name);
  fs.readFile(f, function (e, b) {
    if (e) { json(res, 404, { error: 'absent' }); return; }
    if (name === 'p.m3u8') {
      b = Buffer.from(String(b).replace('#EXTM3U', '#EXTM3U\n#EXT-X-START:TIME-OFFSET=0,PRECISE=YES'));   // commencer au début, pas au bout
      res.writeHead(200, { 'Content-Type': 'application/vnd.apple.mpegurl', 'Content-Length': b.length, 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store' });
      res.end(b); return;
    }
    stat.hls.bytes += b.length;
    var i = +name.slice(1, 6);
    if (i > hls.last) { hls.last = i; for (var k = i - 8; k >= 0 && k > i - 40; k--) try { fs.unlinkSync(path.join(hls.dir, 's' + ('0000' + k).slice(-5) + '.ts')); } catch (x) { /* déjà parti */ } }
    res.writeHead(200, { 'Content-Type': 'video/mp2t', 'Content-Length': b.length, 'Access-Control-Allow-Origin': '*' });
    res.end(b);
  });
}

/** Durée et pistes son, lues dans ce qu'écrit ffmpeg en ouvrant le film. */
function info(out) {
  out = out.split(/\nOutput #/)[0];                   // seulement le film d'origine, pas la piste convertie
  var m = out.match(/Duration: (\d+):(\d+):(\d+(?:\.\d+)?)/), audios = [], re = /Stream #0:\d+(?:\[[^\]]*\])?(?:\((\w+)\))?: Audio: (\w+)[^\n]*/g, a;
  while ((a = re.exec(out))) {
    var l = a[0], ch = /7\.1/.test(l) ? 8 : /6\.1/.test(l) ? 7 : /5\.1/.test(l) ? 6 : /stereo/.test(l) ? 2 : /mono/.test(l) ? 1 : (+((l.match(/(\d+) channels/) || [])[1]) || 2);
    audios.push({ lang: a[1] || '', codec: a[2], ch: ch, def: /\(default\)/.test(l) });
  }
  return { dur: m ? +m[1] * 3600 + +m[2] * 60 + +m[3] : 0, audios: audios };
}
function lastErr(e) { return (e.split('\n').filter(function (x) { return /error|fail|denied|refused|forbidden|invalid|not found|timed out|\b[45]\d\d\b/i.test(x); }).pop() || e.trim().split('\n').pop() || '').trim().slice(0, 160); }

function probe(u, res) {
  stopJob();                                   // une seule connexion au fournisseur à la fois
  var out = '', p = cp.spawn(bin, ['-hide_banner', '-nostdin', '-user_agent', UA, '-i', u]);
  var t = setTimeout(function () { p.kill('SIGKILL'); }, 45000);
  p.stderr.on('data', function (d) { if (out.length < 200000) out += d; });
  p.on('error', function (e) { clearTimeout(t); json(res, 500, { error: e.message }); });
  p.on('close', function () {
    clearTimeout(t);
    var m = out.match(/Duration: (\d+):(\d+):(\d+(?:\.\d+)?)/), audios = [], re = /Stream #\d+:\d+(?:\[[^\]]*\])?(?:\((\w+)\))?: Audio: (\w+)[^\n]*/g, a;
    while ((a = re.exec(out))) {
      var l = a[0], ch = /7\.1/.test(l) ? 8 : /6\.1/.test(l) ? 7 : /5\.1/.test(l) ? 6 : /stereo/.test(l) ? 2 : /mono/.test(l) ? 1 : (+((l.match(/(\d+) channels/) || [])[1]) || 2);
      audios.push({ lang: a[1] || '', codec: a[2], ch: ch, def: /\(default\)/.test(l), title: '' });
    }
    if (!audios.length && !m) { json(res, 502, { error: (out.split('\n').filter(function (x) { return /error|denied|refused|forbidden|not found|404|403|401/i.test(x); }).pop() || 'lecture impossible').trim() }); return; }
    json(res, 200, { dur: m ? +m[1] * 3600 + +m[2] * 60 + +m[3] : 0, audios: audios, video: ((out.match(/Video: (\w+)/) || [])[1] || '') });
  });
}

function stream(q, req, res) {
  stopJob(); if (q.r === '1') stat = newStat(); stat.ts.reqs++;
  var a = Math.max(0, parseInt(q.a, 10) || 0), ss = Math.max(0, +q.ss || 0), ch = +q.ch || 2;
  var args = ['-hide_banner', '-loglevel', 'error', '-nostdin', '-user_agent', UA,
    '-reconnect', '1', '-reconnect_streamed', '1', '-reconnect_delay_max', '5'];
  if (ss > 0) args.push('-ss', String(ss));
  args.push('-i', q.u, '-map', '0:v:0', '-map', '0:a:' + a + '?', '-c:v', 'copy');
  if (COPY[q.c]) args.push('-c:a', 'copy');
  else { args.push('-c:a', 'ac3', '-b:a', ch > 2 ? '640k' : '256k'); if (ch > 6) args.push('-ac', '6'); }
  args.push('-sn', '-dn', '-max_muxing_queue_size', '4096', '-muxdelay', '0', '-f', 'mpegts', 'pipe:1');
  var p = job = cp.spawn(bin, args), err = '', sent = false;
  note('lecture ss=' + ss + ' a=' + a + ' c=' + q.c);
  p.stderr.on('data', function (d) { if (err.length < 4000) err += d; });
  p.stdout.on('data', function (d) { sent = true; stat.ts.bytes += d.length; });
  res.writeHead(200, { 'Content-Type': 'video/mp2t', 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store', Connection: 'close' });
  p.stdout.pipe(res);
  p.on('error', function (e) { note('ffmpeg : ' + e.message); res.end(); });
  p.on('close', function (code) { if (job === p) job = null; if (code && code !== 255 && err) { stat.err = lastErr(err); note('fin ' + code + ' ' + stat.err); } res.end(); });
  req.on('close', function () { if (job === p) stopJob(); else try { p.kill('SIGKILL'); } catch (e) { /* fini */ } });
}

// ---------- direct à travers la TV, avec l'identité d'un autre lecteur ----------
// Certains fournisseurs ne servent leurs chaînes protégées (sport…) qu'aux lecteurs IPTV connus.
var UAS = {
  ott: 'OTT Navigator/1.7.2.2 (Linux;Android 11) ExoPlayerLib/2.15.1',
  vlc: 'VLC/3.0.21 LibVLC/3.0.21',
  tivimate: 'TiviMate/5.1.6 (Android 11)',
  smarters: 'IPTVSmartersPlayer',
  okhttp: 'okhttp/4.12.0',
  none: '',
  mytv: 'MyTV/1.0 (Linux; Android)',
  tv: UA
};

/** GET qui suit les redirections ; cb(err, res) avec la réponse finale (corps non lu). */
function getUp(u, ua, cb, n, ref) {
  var o; try { o = urlm.parse(u); } catch (e) { cb(e); return; }
  var mod = o.protocol === 'https:' ? https : http, h = { Accept: '*/*', Connection: 'close' };
  if (ua) h['User-Agent'] = ua;
  if (ref) h.Referer = ref;
  var rq = mod.get({ protocol: o.protocol, hostname: o.hostname, port: o.port, path: o.path, headers: h, rejectUnauthorized: false }, function (r) {
    if (r.statusCode >= 300 && r.statusCode < 400 && r.headers.location && (n || 0) < 6) { r.resume(); getUp(urlm.resolve(u, r.headers.location), ua, cb, (n || 0) + 1, ref); return; }
    r.finalUrl = u; cb(null, r);
  });
  rq.on('error', function (e) { cb(e); });
  return rq;
}

/** Essaie chaque identité l'une après l'autre (une seule connexion à la fois) : statut et premiers octets. */
function uaTest(u, list, res) {
  var out = [], names = (list || 'tv,ott,vlc,tivimate,smarters,okhttp,none,mytv').split(','), i = 0;
  (function next() {
    if (i >= names.length) { json(res, 200, { results: out }); return; }
    var name = names[i++], t0 = Date.now(), done = false, rq;
    var end = function (r) { if (done) return; done = true; r.ms = Date.now() - t0; r.ua = name; out.push(r); try { rq && rq.abort(); } catch (e) { /* fini */ } setTimeout(next, 300); };
    var to = setTimeout(function () { end({ status: 0, bytes: 0, err: 'délai' }); }, 6000);
    rq = getUp(u, UAS[name], function (e, r) {
      if (e) { clearTimeout(to); end({ status: 0, bytes: 0, err: e.code || e.message }); return; }
      var got = 0;
      r.on('data', function (d) { got += d.length; if (got >= 1880) { clearTimeout(to); end({ status: r.statusCode, bytes: got }); } });
      r.on('end', function () { clearTimeout(to); end({ status: r.statusCode, bytes: got }); });
      r.on('error', function () { clearTimeout(to); end({ status: r.statusCode, bytes: got, err: 'coupé' }); });
    });
  })();
}

/** Relais : la TV lit 127.0.0.1, le service va chercher le flux avec l'identité choisie. Les listes HLS sont réécrites. */
function proxy(q, req, res) {
  var ua = UAS[q.ua] != null ? UAS[q.ua] : UA, ref = q.ref && /^https?:\/\//.test(q.ref) ? q.ref : '', rq = getUp(q.u, ua, function (e, r) {
    if (e) { json(res, 502, { error: e.code || e.message }); return; }
    var ct = String(r.headers['content-type'] || ''), m3u = /mpegurl/i.test(ct) || /\.m3u8(\?|$)/i.test(r.finalUrl);
    if (!m3u) {
      res.writeHead(r.statusCode, { 'Content-Type': ct || 'video/mp2t', 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store' });
      r.pipe(res); req.on('close', function () { try { rq.abort(); } catch (x) { /* fini */ } }); return;
    }
    var body = ''; r.setEncoding('utf8'); r.on('data', function (d) { body += d; });
    r.on('end', function () {
      var me = 'http://127.0.0.1:' + port + '/p?ua=' + encodeURIComponent(q.ua || '') + (ref ? '&ref=' + encodeURIComponent(ref) : '') + '&u=';
      var fix = function (x) { return me + encodeURIComponent(urlm.resolve(r.finalUrl, x.trim())); };
      var txt = body.split(/\r?\n/).map(function (l) {
        if (!l.trim()) return l;
        if (l.charAt(0) === '#') return l.replace(/URI="([^"]+)"/g, function (a, x) { return 'URI="' + fix(x) + '"'; });
        return fix(l);
      }).join('\n');
      res.writeHead(r.statusCode, { 'Content-Type': 'application/vnd.apple.mpegurl', 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store' });
      res.end(txt);
    });
  }, 0, ref);
}

function startServer(cb) {
  if (server && port) { cb(null, port); return; }
  server = http.createServer(function (req, res) {
    var r = urlm.parse(req.url, true), q = r.query, hm = r.pathname.match(/^\/h\/(\d+)\/([\w.]+)$/);
    if (r.pathname !== '/log') note(req.method + ' ' + r.pathname + ' ' + String(req.headers['user-agent'] || '').slice(0, 40));
    if (r.pathname === '/log') { json(res, 200, { bin: bin, binErr: binErr, arch: process.arch, node: process.version, stat: stat, log: log }); return; }
    if (hm) { if (hls && hls.id === hm[1]) hlsFile(hm[2], res); else json(res, 404, { error: 'ancienne lecture' }); return; }
    if ((r.pathname === '/ua' || r.pathname === '/p') && q.u && /^https?:\/\//i.test(q.u)) { if (r.pathname === '/ua') uaTest(q.u, q.l, res); else proxy(q, req, res); return; }
    if (!findBin()) { json(res, 500, { error: 'ffmpeg : ' + binErr }); return; }
    if (!q.u || !/^https?:\/\//i.test(q.u)) { json(res, 400, { error: 'adresse manquante' }); return; }
    if (r.pathname === '/probe') probe(q.u, res);
    else if (r.pathname === '/t') stream(q, req, res);
    else if (r.pathname === '/h/start') hlsStart(q, res);
    else json(res, 404, { error: '?' });
  });
  server.on('error', function (e) { note('serveur : ' + e.message); server = null; port = 0; cb(e); });
  server.listen(0, '127.0.0.1', function () { port = server.address().port; note('port ' + port); cb(null, port); });
}

// ---------- service Luna ----------
var Service = require('webos-service');
var service = new Service('com.romeu.mytv.service');
var subs = {}, keep = null;

service.register('start', function (msg) {
  startServer(function (e, p) {
    var b = findBin();
    msg.respond({ returnValue: !e && !!b, subscribed: !!msg.isSubscription, port: p || 0, bin: !!b, errorText: e ? e.message : b ? '' : 'ffmpeg : ' + binErr, arch: process.arch, node: process.version });
    if (msg.isSubscription) {
      subs[msg.uniqueToken] = msg;
      if (!keep) try { service.activityManager.create('mytv-converter', function (act) { keep = act; }); } catch (x) { /* facultatif */ }
    }
  });
}, function (msg) {
  delete subs[msg.uniqueToken];
  if (!Object.keys(subs).length) {
    stopJob();
    if (keep) try { service.activityManager.complete(keep); } catch (x) { /* facultatif */ }
    keep = null;
  }
});
