// Prépare l'appli LG : node webos/build.mjs <version> <dossier de sortie>
// Avec PRESET_SERVER/USER/PASS dans l'environnement, la liste perso est intégrée (dépôt privé uniquement).
import fs from 'node:fs';
import path from 'node:path';
const [version, out] = process.argv.slice(2), src = path.join(import.meta.dirname, 'app'), dst = path.join(out, 'app');
if (!/^\d+\.\d+\.\d+$/.test(version || '') || !out) throw new Error('usage : build.mjs <x.y.z> <sortie>');
const read = f => fs.readFileSync(path.join(src, f), 'utf8'), write = (f, s) => fs.writeFileSync(path.join(dst, f), s);
fs.cpSync(src, dst, { recursive: true });
fs.cpSync(path.join(import.meta.dirname, 'service'), path.join(out, 'service'), { recursive: true });   // convertisseur du son (ffmpeg ajouté par la fabrication)
const ver = read('version.js'), shell = +ver.match(/SHELL = (\d+)/)[1];
write('version.js', ver.replace(/BUILD = '[^']*'/, `BUILD = '${version}'`));
write('appinfo.json', JSON.stringify({ ...JSON.parse(read('appinfo.json')), version }, null, 2) + '\n');
const { PRESET_SERVER: server, PRESET_USER: user, PRESET_PASS: pass, PERSO_TOKEN: token } = process.env;
const { presetKey } = await import('./seal-preset.mjs');
if (server) write('preset.js', `window.PRESET = ${JSON.stringify({ server, user, pass })};\n` + (token ? `window.PRESET_KEY = '${presetKey(token).toString('hex')}';\n` : ''));
const files = {}; for (const f of ['i18n.js', 'data.js', 'shift.js', 'guide.js', 'ui.js', 'player.js', 'app.js', 'style.css']) files[f] = read(f);
fs.writeFileSync(path.join(out, 'bundle.json'), JSON.stringify({ version, shell, files }));   // jamais d'identifiants ici
console.log(`MyTV webOS ${version} (base ${shell})${server ? ' · version perso' : ''}`);
