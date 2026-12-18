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

var UA = 'Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/108.0 Safari/537.36 MyTV';
var COPY = { aac: 1, ac3: 1, eac3: 1, mp3: 1, mp2: 1 };
var server = null, port = 0, bin = null, binErr = '', job = null, log = [];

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
  stopJob();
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
  p.stdout.once('data', function () { sent = true; });
  res.writeHead(200, { 'Content-Type': 'video/mp2t', 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store', Connection: 'close' });
  p.stdout.pipe(res);
  p.on('error', function (e) { note('ffmpeg : ' + e.message); res.end(); });
  p.on('close', function (code) { if (job === p) job = null; if (code && err) note('fin ' + code + ' ' + err.trim().split('\n').pop()); res.end(); });
  req.on('close', function () { if (job === p) stopJob(); else try { p.kill('SIGKILL'); } catch (e) { /* fini */ } });
}

function startServer(cb) {
  if (server && port) { cb(null, port); return; }
  server = http.createServer(function (req, res) {
    var r = urlm.parse(req.url, true), q = r.query;
    if (r.pathname === '/log') { json(res, 200, { bin: bin, binErr: binErr, arch: process.arch, node: process.version, log: log }); return; }
    if (!findBin()) { json(res, 500, { error: 'ffmpeg : ' + binErr }); return; }
    if (!q.u || !/^https?:\/\//i.test(q.u)) { json(res, 400, { error: 'adresse manquante' }); return; }
    if (r.pathname === '/probe') probe(q.u, res);
    else if (r.pathname === '/t') stream(q, req, res);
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
