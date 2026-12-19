// Diagnostic : comment le serveur répond pour une chaîne, selon l'adresse et l'identité du lecteur.
// N'affiche jamais les identifiants : seulement hôte:port, statut et octets reçus.
const S = process.env.PRESET_SERVER.trim().replace(/\/+$/, ''), U = process.env.PRESET_USER, P = process.env.PRESET_PASS;
const base = /^https?:\/\//i.test(S) ? S : 'http://' + S, cred = `${encodeURIComponent(U)}/${encodeURIComponent(P)}`;
const names = (process.env.NAMES || 'SPORT TV 2,SPORT TV 4 4K').split(',').map(s => s.trim().toLowerCase());
const UAS = {
  webos: 'Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 WebAppManager',
  ott: 'OTT Navigator/1.7.2.2 (Linux;Android 11) ExoPlayerLib/2.15.1',
  mytv: 'MyTV/1.0 (Linux; Android)',
};
const hide = u => { try { const x = new URL(u); return x.protocol + '//' + x.host + ' ' + (x.pathname.includes(U) ? '(chemin avec identifiants)' : x.pathname.replace(/\d{3,}/g, 'N')); } catch (e) { return '?'; } };
async function hit(url, ua) {
  const hops = []; let u = url, first = 0; const t00 = Date.now();
  for (let i = 0; i < 6; i++) {
    const c = new AbortController(), t = setTimeout(() => c.abort(), 45000);
    try {
      const r = await fetch(u, { redirect: 'manual', headers: { 'User-Agent': ua, Accept: '*/*' }, signal: c.signal });
      if (r.status >= 300 && r.status < 400 && r.headers.get('location')) { hops.push(r.status + ' → ' + hide(new URL(r.headers.get('location'), u).href)); u = new URL(r.headers.get('location'), u).href; clearTimeout(t); try { await r.body?.cancel(); } catch (e) {} continue; }
      const th = ((Date.now() - t00) / 1000).toFixed(1); let got = 0; const rd = r.body?.getReader();
      if (rd) { const t0 = Date.now(); while (got < 64000 && Date.now() - t0 < 20000) { const { value, done } = await rd.read(); if (done) break; got += value.length; if (!first) first = Date.now() - t00; } try { await rd.cancel(); } catch (e) {} }
      clearTimeout(t); hops.push(r.status + ' ' + (r.headers.get('content-type') || '') + ' ' + got + ' o, en-têtes après ' + th + ' s' + (first ? ', 1er octet après ' + (first / 1000).toFixed(1) + ' s' : '')); return hops.join(' | ');
    } catch (e) { clearTimeout(t); hops.push(e.name === 'AbortError' ? 'DÉLAI (aucune réponse en 45 s)' : 'ERREUR ' + (e.cause?.code || e.message)); return hops.join(' | '); }
  }
  return hops.join(' | ') + ' | trop de redirections';
}
const api = async a => (await fetch(`${base}/player_api.php?username=${encodeURIComponent(U)}&password=${encodeURIComponent(P)}${a ? '&action=' + a : ''}`)).json();
const info = await api('');
console.log('compte :', info.user_info?.status, 'connexions', info.user_info?.active_cons + '/' + info.user_info?.max_connections, 'formats', JSON.stringify(info.user_info?.allowed_output_formats));
console.log('server_info :', JSON.stringify({ url: info.server_info?.url, port: info.server_info?.port, https_port: info.server_info?.https_port, protocol: info.server_info?.server_protocol }));
const list = await api('get_live_streams');
for (const n of names) {
  const ch = list.filter(o => String(o.name).toLowerCase().includes(n)).slice(0, 2);
  for (const o of ch) {
    console.log(`\n=== ${o.name} (id ${o.stream_id}) direct_source=${o.direct_source ? hide(o.direct_source) : '-'} ===`);
    const forms = { 'live .ts': `${base}/live/${cred}/${o.stream_id}.ts`, 'live .m3u8': `${base}/live/${cred}/${o.stream_id}.m3u8`, 'courte': `${base}/${cred}/${o.stream_id}` };
    for (const [f, u] of Object.entries(forms)) for (const [k, ua] of Object.entries(UAS)) { console.log(`${f.padEnd(10)} ${k.padEnd(8)} ${await hit(u, ua)}`); await new Promise(r => setTimeout(r, 500)); }
  }
}
