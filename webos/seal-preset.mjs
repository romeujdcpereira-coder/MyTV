// Ajoute au bundle public la liste perso chiffrée (AES-256-GCM).
// Seule l'appli perso connaît la clé (dérivée de PERSO_TOKEN, jamais publiée) : les TV déjà installées
// reprennent ainsi un nouveau serveur sans réinstallation. Usage : node webos/seal-preset.mjs bundle.json
import fs from 'node:fs';
import crypto from 'node:crypto';
export const presetKey = token => crypto.createHash('sha256').update('mytv-preset:' + token).digest();
const file = /seal-preset\.mjs$/.test(process.argv[1] || '') && process.argv[2];
if (file) {
  const { PRESET_SERVER: server, PRESET_USER: user, PRESET_PASS: pass, PERSO_TOKEN: token } = process.env;
  if (!server || !token) throw new Error('PRESET_SERVER et PERSO_TOKEN requis');
  const iv = crypto.randomBytes(12), c = crypto.createCipheriv('aes-256-gcm', presetKey(token), iv);
  const d = Buffer.concat([c.update(JSON.stringify({ server, user, pass })), c.final(), c.getAuthTag()]);
  const b = JSON.parse(fs.readFileSync(file, 'utf8')); b.pk = { iv: iv.toString('base64'), d: d.toString('base64') };
  fs.writeFileSync(file, JSON.stringify(b));
  console.log('liste perso chiffrée ajoutée');
}
