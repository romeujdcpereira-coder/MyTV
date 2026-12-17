// Teste les guides portugais intégrés avec le vrai code de l'appli : node webos/check-epg.mjs
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
const code = fs.readFileSync(path.join(import.meta.dirname, 'app/guide.js'), 'utf8') + '\n;({ Guide, PT_SOURCES, ptName })';
const { Guide, PT_SOURCES, ptName } = vm.runInNewContext(code, { Uint8Array, TextDecoder, DecompressionStream, performance, setTimeout, Date, sleep: ms => new Promise(r => setTimeout(r, ms)), tr: s => s });
const names = ['PT| RTP 1 HD', 'PT| RTP 2', 'PT| RTP 3', 'PT| RTP Memória', 'PT| RTP Notícias', 'PT| RTP África', 'PT| SIC FHD', 'PT| SIC Notícias', 'PT| SIC Radical', 'PT| SIC Mulher', 'PT| SIC Caras', 'PT| SIC K', 'PT| TVI HD', 'PT| V+ TVI', 'PT| TVI Reality', 'PT| CNN Portugal', 'PT| CMTV', 'PT| News Now', 'PT| Porto Canal', 'PT| Canal 11', 'PT| Benfica TV', 'PT| Sporting TV', 'PT| A Bola TV',
  'PT| Sport TV +', 'PT| Sport TV 1', 'PT| Sport TV 2', 'PT| Sport TV 3', 'PT| Sport TV 4', 'PT| Sport TV 5', 'PT| Sport TV 6', 'PT| DAZN 1', 'PT| DAZN 2', 'PT| DAZN 3', 'PT| Eurosport 1', 'PT| Eurosport 2', 'PT| Canal Hollywood', 'PT| Star Channel', 'PT| Star Life', 'PT| Star Crime', 'PT| Star Comedy', 'PT| Star Movies', 'PT| AXN', 'PT| AXN White', 'PT| AXN Movies', 'PT| AMC', 'PT| Syfy', 'PT| TVCine Top', 'PT| TVCine Edition', 'PT| TVCine Emotion', 'PT| TVCine Action', 'PT| Cinemundo',
  'PT| National Geographic', 'PT| Nat Geo Wild', 'PT| Discovery Channel', 'PT| Canal História', 'PT| Odisseia', 'PT| TLC', 'PT| 24 Kitchen', 'PT| Disney Channel', 'PT| Disney Junior', 'PT| Canal Panda', 'PT| Panda Kids', 'PT| Nickelodeon', 'PT| Cartoon Network', 'PT| Cartoonito', 'PT| Globo', 'PT| MTV Portugal', 'PT| Euronews'];
const keys = new Map(names.map(n => [ptName(n), n])), ok = new Set(), now = Date.now();
for (const u of PT_SOURCES) {
  try {
    Guide.blob = async x => { const r = await fetch(x, { headers: { 'User-Agent': 'MyTV webOS' } }); if (!r.ok) throw new Error('http ' + r.status); return r.blob(); };
    const all = new Map(), any = { size: 1, has: k => (all.set(k, 1), true) }, x = await Guide.read(u, new Set(), any, ptName, 'pt:', 60), live = Object.entries(x).filter(([, l]) => l.some(e => e.start <= now && e.end > now));
    console.log(`\n${u}\n  ${all.size} chaînes, ${live.length} avec un programme en ce moment, jusqu'au ${new Date(Math.max(0, ...live.flatMap(([, l]) => l.map(e => e.end)))).toISOString()}`);
    for (const [k] of live) if (keys.has(k.slice(3))) ok.add(k.slice(3));
    for (const k of ['sic', 'tvi', 'rtp1']) { const e = (x['pt:' + k] || []).find(e => e.start <= now && e.end > now); console.log(`  ${k} : ${e ? new Date(e.start).toISOString().slice(11, 16) + ' UTC ' + e.title : 'rien'}`); }
    console.log('  noms : ' + [...all.keys()].sort().join(' '));
  } catch (e) { console.log(`\n${u}\n  ÉCHEC ${e.message}`); }
}
console.log(`\nChaînes courantes couvertes : ${ok.size}/${keys.size}\nManquantes : ${[...keys].filter(([k]) => !ok.has(k)).map(([k, n]) => n + ' (' + k + ')').join(', ')}`);
