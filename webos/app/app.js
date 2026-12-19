'use strict';
const VERSION = window.CODE_VERSION, COPYRIGHT = '© 2026 Romeu · MyTV';
const LIVE = 'https://raw.githubusercontent.com/romeujdcpereira-coder/MyTV/webos-live/bundle.json', STARTER = 'https://iptv-org.github.io/iptv/countries/fr.m3u', STARTER_PT = 'https://raw.githubusercontent.com/romeujdcpereira-coder/MyTV/main/lists/portugal.m3u';
const THEMES = {
  night: ['Bleu nuit', '#0B1220', '#131D2E', '#1B2840', '#22D3B6', '#93A4BD'], black: ['Noir intense', '#000000', '#121212', '#1F1F1F', '#22D3B6', '#9CA3AF'],
  purple: ['Violet', '#120B20', '#1D1430', '#2B1F47', '#C084FC', '#A79BC2'], fire: ['Orange feu', '#140D08', '#231710', '#35241A', '#FB923C', '#B8A496'],
  ocean: ['Bleu océan', '#07111F', '#0E1C33', '#16294A', '#60A5FA', '#94A9C9'], red: ['Rouge', '#14080A', '#221013', '#33181D', '#F43F5E', '#B79AA0'],
};
function theme(id) { const t = THEMES[id] || THEMES.night; ['bg', 'panel', 'panel2', 'accent', 'muted'].forEach((k, i) => document.documentElement.style.setProperty('--' + k, t[i + 1])); }

const FAV = '\0fav', ALL = '\0all', OTHER = '\0other';
const COUNTRIES = { FR: 'France', BE: 'Belgique', CH: 'Suisse', CA: 'Canada', QC: 'Québec', UK: 'Royaume-Uni', GB: 'Royaume-Uni', US: 'États-Unis', USA: 'États-Unis', ES: 'Espagne', IT: 'Italie', DE: 'Allemagne', PT: 'Portugal', BR: 'Brésil', NL: 'Pays-Bas', TR: 'Turquie', MA: 'Maroc', DZ: 'Algérie', TN: 'Tunisie', AR: 'Arabe', AF: 'Afrique', AFR: 'Afrique', PL: 'Pologne', RO: 'Roumanie', RU: 'Russie', IN: 'Inde', PK: 'Pakistan', GR: 'Grèce', AL: 'Albanie', EX: 'Ex-Yougoslavie', KU: 'Kurde', IR: 'Iran', IL: 'Israël', SE: 'Suède', NO: 'Norvège', DK: 'Danemark', FI: 'Finlande', AT: 'Autriche', LU: 'Luxembourg', MX: 'Mexique', LAT: 'Amérique latine' };
const countryOf = g => { const m = g.match(/^\s*[|[(]?\s*([A-Za-z]{2,4})\s*[|\]):-]/); return m ? m[1].toUpperCase() : OTHER; };
const countryName = c => c === FAV ? tr('Favoris') : c === ALL ? tr('Tout') : c === OTHER ? tr('Autres') : COUNTRIES[c] ? tr(COUNTRIES[c]) : c;

const A = {
  pls: S.get('playlists', []), pl: null, live: null, vod: null, error: null, loading: false, group: ALL, ch: null, level: 0, country: null, search: '', showHidden: false, epg: [], stack: [], mem: {},
  g(k, d = []) { return S.get(k + '_' + this.pl.id, d); }, s(k, v) { S.set(k + '_' + this.pl.id, v); },
  toggle(k, key) { const a = this.g(k), i = a.indexOf(key); i < 0 ? a.push(key) : a.splice(i, 1); this.s(k, a); return i < 0; },
};

// ---------- navigation entre écrans ----------
function show() {
  const [name, arg] = A.stack[A.stack.length - 1];
  if (A.view && A.view.leave) A.view.leave();
  document.body.classList.remove('full'); $('#over').style.display = 'none'; cur = null;
  if (!['live', 'full', 'player'].includes(name)) Player.stop();
  const root = $('#screen'); root.replaceChildren(); A.view = { name };
  Object.assign(A.view, Screens[name](root, arg) || {});
  if (!cur) focusFirst();
}
function go(name, arg) { A.stack.push([name, arg]); show(); }
function back() {
  if (dialogOpen()) { closeDialog(); return; }
  if (A.view.back && A.view.back()) return;
  if (A.stack.length > 1) { A.stack.pop(); show(); return; }
  menu(tr('Quitter MyTV ?'), [[tr('Quitter'), () => { Player.stop(); window.close(); }]]);
}
function home() { A.stack = []; go(A.pls.length ? 'home' : 'edit'); }

async function openList(p, force) {
  if (A.pl !== p) { Player.stop(); A.ch = null; A.live = A.vod = null; A.group = ALL; A.level = 0; A.mem = {}; A.search = ''; Guide.data = null; Guide.error = null; }
  A.pl = p; S.set('current', p.id); A.loading = true; A.error = null;
  if (A.view && A.view.name === 'home') show();
  try { const v = await Repo.load(p, 'live', force); if (A.pl !== p) return; A.live = v; if (force) A.vod = null; }
  catch (e) { if (A.pl !== p) return; A.error = e.message; }
  A.loading = false; A.byGroup = null;
  if (A.live) { const k = A.g('last', null); A.ch = A.ch || A.live.channels.find(c => c.key === k) || null; }
  if (A.live) { const l = A.live; Guide.cached(p); setTimeout(() => { if (A.pl === p) Guide.background(p, l); }, 6000); }
  if (A.view.name === 'home') show();
}

function channelsOf(g) {
  if (!A.live) return [];
  const hc = new Set(A.g('hidech')), hg = new Set(A.g('hidegr'));
  let l;
  if (g === FAV) { const m = new Map(A.live.channels.map(c => [c.key, c])); return A.g('fav').map(k => m.get(k)).filter(Boolean); }
  if (g === ALL) l = A.live.channels.filter(c => A.showHidden || !hg.has(c.group));
  else {
    if (!A.byGroup) { A.byGroup = new Map(); for (const c of A.live.channels) { if (!A.byGroup.has(c.group)) A.byGroup.set(c.group, []); A.byGroup.get(c.group).push(c); } }
    l = A.byGroup.get(g) || [];
  }
  l = A.showHidden ? l.slice() : l.filter(c => !hc.has(c.key));
  const s = S.get('sort', 'p');
  if (s === 'a') l.sort((a, b) => a.name.localeCompare(b.name)); else if (s === 'n') l.sort((a, b) => a.number - b.number);
  return l;
}
/** Catégories dans l'ordre choisi, masquées comprises. kind : '' (direct), 'm' (films), 's' (séries). */
const gsort = k => S.get('gsort' + k, 'p');
function ordered(k) {
  const b = k === '' ? A.live && A.live.groups : A.vod && (k === 's' ? A.vod.seriesGroups : A.vod.movieGroups); if (!b) return [];
  if (gsort(k) === 'a') return b.slice().sort((x, y) => x.localeCompare(y));
  if (gsort(k) === 'c') { const p = new Map(A.g('ord' + k).map((g, i) => [g, i])), n = new Map(b.map((g, i) => [g, i])), v = g => p.has(g) ? p.get(g) : 1e5 + n.get(g); return b.slice().sort((x, y) => v(x) - v(y)); }
  return b;
}
const hideKey = k => k ? 'hide' + k : 'hidegr';
const currentList = () => A.search ? A.live.channels.filter(c => c.name.toLowerCase().includes(A.search.toLowerCase())) : channelsOf(A.group);

function play(ch) {
  A.ch = ch; A.s('last', ch.key); Player.playLive(ch); A.epg = [];
  clearTimeout(A.epgT);
  const put = e => { if (A.ch !== ch) return; A.epg = e.length ? e : Guide.next(ch); if (A.epg.length && A.view.onEpg) A.view.onEpg(); };
  if (A.pl.type === 'xtream') A.epgT = setTimeout(() => Xtream.epg(A.pl, ch.sid).then(put, () => put([])), 400); else A.epgT = setTimeout(() => put([]), 50);
}
function zap(d) {
  let l = currentList(); if (!l.length) l = A.live.channels; if (!l.length) return;
  const i = l.findIndex(c => c.key === (A.ch && A.ch.key));
  play(l[i < 0 ? 0 : (i + d + l.length) % l.length]);
}
function ask(title, value, done) {             // saisie d'un texte dans une fenêtre
  menu(title, []);
  const f = field('', value, 'text'); $('label', f).remove();
  const ok = btn('OK', () => { const v = f.input.value.trim(); closeDialog(); done(v); });
  $('.dlg').append(div('', f), html('', '<br>'), div('btns', ok, btn(tr('Annuler'), closeDialog)));
  f.input.onenter = () => ok._ok(); setFocus(f); f.input.focus();
}
function trackMenu(kind) {
  if (kind === 'audio' && Player.conv) {
    const c = Player.conv, L = { por: 'Português', fre: 'Français', fra: 'Français', eng: 'English', spa: 'Español', ita: 'Italiano', ger: 'Deutsch', deu: 'Deutsch' };
    menu(tr('Langue audio'), c.audios.map((x, i) => [[L[x.lang] || (x.lang || tr('Audio') + ' ' + (i + 1)).toUpperCase(), x.codec.toUpperCase(), x.ch > 2 ? x.ch === 6 ? '5.1' : x.ch === 8 ? '7.1' : x.ch + ' ch' : ''].filter(Boolean).join('  ·  '), () => Player.convAudio(i), i === c.a]), A.view.wake); return;
  }
  const audio = kind === 'audio', t = Player.tracks(kind), on = x => audio ? x.enabled : x.mode === 'showing';
  const name = (x, i) => x.label || (x.language ? x.language.toUpperCase() : (audio ? tr('Audio') : tr('Sous-titres')) + ' ' + (i + 1));
  const pick = y => t.forEach(x => { if (audio) x.enabled = x === y; else x.mode = x === y ? 'showing' : 'disabled'; });
  const items = t.map((x, i) => [name(x, i), () => pick(x), on(x)]);
  if (!items.length) items.push([audio ? tr('Aucune piste audio détectée') : tr('Aucun sous-titre dans ce flux')]);
  else if (!audio) items.unshift([tr('Désactivés'), () => pick(null), !t.some(on)]);
  menu(audio ? tr('Langue audio') : tr('Sous-titres'), items, A.view.wake);
}
const FITS = ['Adapter', 'Zoom', 'Étirer'];
function fitMenu() { menu(tr("Format de l'image"), FITS.map((f, i) => [tr(f), () => { Player.fit = i; Player.place(null); }, Player.fit === i]), A.view.wake); }

const logo = z => `<div class="logo" style="--z:${z}"><i>▶</i><span>My</span><b>TV</b></div>`;
function listMenu(p) {
  menu(p.name, [[tr('Ouvrir'), () => { openList(p); home(); }], [tr('Modifier'), () => go('edit', p)], [tr('Supprimer'), () => menu(tr('Supprimer cette liste ?'), [[tr('Supprimer'), () => {
    A.pls = A.pls.filter(x => x !== p); S.set('playlists', A.pls); Repo.drop(p.id);
    if (A.pl === p) { Player.stop(); A.pl = A.live = A.vod = A.ch = null; if (A.pls[0]) openList(A.pls[0]); home(); } else show();
  }]])]]);
}

// ---------- écrans ----------
const Screens = {
  home(root) {
    Player.stop();
    const a = A.live && A.live.account, b = [], add = (t, c) => b.push(`<span class="badge ${c || ''}">${esc(t)}</span>`);
    if (A.loading) add(tr('Chargement…'));
    else if (A.live) {
      if (A.live.offline) add(tr('Hors ligne · liste du %s', new Date(A.live.at).toLocaleDateString('fr-FR')), 'w');
      else if (a) a.active ? add(tr('Actif'), 'a') : add(tr('Compte : %s', a.status), 'd'); else add(tr('%d chaînes', A.live.channels.length), 'a');
      if (a && a.exp) add(tr('Expire le %s', new Date(a.exp).toLocaleDateString('fr-FR')));
    }
    if (A.update) add(tr('Mise à jour disponible'), 'w');
    const tile = (i, t, on, fn) => el('tile' + (on ? '' : ' dim'), `<i>${i}</i><span>${esc(tr(t))}</span>`, fn);
    const ready = () => { if (!A.live) toast(A.loading ? tr('Chargement…') : A.error || ''); return !!A.live; };
    const h = html('home', logo(34) + `<div style="font-size:34px;margin-top:16px">${esc(tr('Liste : %s', A.pl ? A.pl.name : '-'))}</div><div class="badges">${b.join('')}</div>${A.error ? `<div class="bad" style="margin-top:16px">${esc(tr('Impossible de charger la liste : %s', A.error))}</div>` : ''}`);
    h.append(div('tiles', tile('📺', 'Direct', A.live, () => ready() && go('live')), tile('🎬', 'Films', A.pl, () => go('vod', 'm')), tile('🎞', 'Séries', A.pl, () => go('vod', 's')), tile('📅', 'Guide TV', A.live, () => ready() && go('guide'))),
      div('btns', btn(tr('Actualiser'), () => openList(A.pl, true)), btn(tr('Changer de liste'), () => go('lists')), btn('☰ ' + tr('Menu'), () => go('settings'))),
      html('muted', `<div style="font-size:26px;margin-top:20px">${esc(tr("MyTV est un lecteur : aucune chaîne n'est fournie avec l'appli."))}</div><div style="font-size:24px;margin-top:4px">${COPYRIGHT}</div>`));
    const m = btn('☰', () => go('settings')); m.classList.add('tr');
    root.append(h, html('ver muted', 'v' + VERSION), m); setFocus($('.tile', root));
  },

  lists(root) {
    const c = div('cards');
    for (const p of A.pls) c.append(el('plc' + (p === A.pl ? ' sel' : ''), `<div>${esc(p.name)}</div><div class="s">${p.type === 'm3u' ? 'M3U' : 'Xtream'}</div>`, () => { openList(p); home(); }, () => listMenu(p)));
    c.append(el('plc', `<div class="acc" style="font-size:40px">${esc(tr('+ Ajouter une liste'))}</div>`, () => go('edit')));
    root.append(div('pls', html('', logo(44)), html('title', `<div style="font-size:60px;margin-top:48px">${esc(tr('Choisis ta liste'))}</div>`), c, html('muted', `<div style="font-size:30px;margin-top:260px">${esc(tr('Appui long sur une liste pour la modifier ou la supprimer'))}</div>`)));
  },

  edit(root, p) {
    let type = p ? p.type : 'xtream'; const v = Object.assign({ name: '', server: '', username: '', password: '', url: '' }, p);
    const draw = () => {
      const x = type === 'xtream', save = t => k => { v[t] = k.trim(); }, err = html('bad', '');
      const tx = btn(tr('Xtream (serveur + identifiants)'), () => { type = 'xtream'; draw(); }), tm = btn(tr('Lien M3U'), () => { type = 'm3u'; draw(); }); (x ? tx : tm).classList.add('sel');
      const f = div('form', html('title', esc(p ? tr('Modifier la liste') : tr('Nouvelle liste'))), div('btns', tx, tm), field(tr('Nom de la liste'), v.name, 'text', save('name')),
        ...(x ? [field(tr('Serveur (http://exemple.com:8080)'), v.server, 'url', save('server')), field(tr("Nom d'utilisateur"), v.username, 'text', save('username')), field(tr('Mot de passe'), v.password, 'password', save('password'))]
          : [field(tr('Lien M3U (http://…)'), v.url, 'url', save('url'))]), err,
        div('btns', btn(tr('Enregistrer'), () => {
          if (x && !(v.server && v.username && v.password)) { err.textContent = tr("Remplis le serveur, l'utilisateur et le mot de passe"); return; }
          if (!x && !/^https?:\/\//i.test(v.url)) { err.textContent = tr('Le lien doit commencer par http:// ou https://'); return; }
          const q = Object.assign({}, v, { id: p ? p.id : 'l' + Date.now(), type, name: v.name || tr('Liste') });
          if (p) { A.pls = A.pls.map(i => i.id === p.id ? q : i); Cache.del('live_' + p.id); Cache.del('vod_' + p.id); Guide.drop(p.id); if (A.pl && A.pl.id === p.id) A.pl = null; } else A.pls.push(q);
          S.set('playlists', A.pls); openList(q); home();
        }), A.pls.length ? btn(tr('Annuler'), back) : null));
      root.replaceChildren(f); setFocus(x ? tx : tm);
    };
    draw();
  },

  settings(root) {
    const f = div('form set', html('title', esc(tr('Réglages')))), sect = t => f.append(html('sect', esc(t))), yn = b => b ? tr('Oui') : tr('Non');
    const row = (l, val, fn) => f.append(el('row', `<div class="t cut">${esc(l)}</div><div class="s cut">${esc(val)}</div>`, fn || (() => {})));
    const redo = () => { const i = focusables().indexOf(cur); show(); setFocus(focusables()[i]); };
    const pick = (t, key, opts, def, then) => menu(t, opts.map(([k, l]) => [l, () => { S.set(key, k); if (then) then(k); redo(); }, S.get(key, def) === k]));
    const lab = (o, k) => (o.find(x => x[0] === k) || o[0])[1], opt = (t, key, opts, def, then) => row(t, lab(opts, S.get(key, def)), () => pick(t, key, opts, def, then)), flip = (t, key, txt) => row(t, txt(S.get(key, false)), () => { S.set(key, !S.get(key, false)); redo(); });
    sect(tr('Mes listes'));
    for (const p of A.pls) row((p === A.pl ? '✓ ' : '') + p.name, p === A.pl ? tr('Liste active') : p.type === 'm3u' ? 'M3U' : 'Xtream', () => listMenu(p));
    row(tr('+ Ajouter une liste'), '', () => go('edit'));
    sect(tr('Langue')); opt(tr("Langue de l'appli"), 'lang', [['fr', 'Français'], ['en', 'English'], ['es', 'Español'], ['pt', 'Português']], LANG, k => LANG = k);
    sect(tr('Mises à jour')); row(tr('Version installée'), VERSION);
    if (A.update && A.update !== 'ipk') row(tr('Installer la version %s', A.update), '', () => location.reload());
    else row(tr('Rechercher une mise à jour'), tr('Automatique'), () => { toast(tr('Recherche…')); checkUpdate().then(v => { toast(v === 'ipk' ? tr('Cette mise à jour doit être installée avec Dev Manager') : v ? tr('Mise à jour disponible') + ' · ' + v : tr('MyTV est à jour')); if (v && A.view.name === 'settings') redo(); }, e => toast(e.message)); });
    sect(tr('Apparence')); opt(tr('Thème'), 'theme', Object.entries(THEMES).map(([k, t]) => [k, tr(t[0])]), 'night', theme);
    opt(tr('Disposition du direct'), 'layout', [['preview', tr('3 colonnes avec aperçu')], ['list', tr('Liste large, OK = plein écran')]], 'preview');
    flip(tr('Taille des affiches'), 'big', b => b ? tr('Grandes') : tr('Petites'));
    sect(tr('Lecture')); opt(tr('Format du direct'), 'format', [['auto', tr('Automatique') + ' (HLS)'], ['native', tr('HLS lecteur de la TV')], ['ts', 'MPEG-TS']], 'auto'); flip(tr('Relancer la dernière chaîne au démarrage'), 'autoplay', yn);
    if (A.pl) { sect(tr('Guide TV')); const pc = Guide.ptChannels(A.live);
      if (pc.length) { const on = Guide.ptOn(A.pl, A.live), n = on ? pc.filter(c => Guide.of(c).length).length : 0; row(tr('Guide TV Portugal (intégré)'), yn(on) + (n ? ' · ' + tr('%d chaînes', n) : ''), () => { const p = A.pl, l = A.live; S.set('ptguide_' + p.id, !on); Guide.data = null; Cache.del('guide_' + p.id); redo(); Guide.load(p, l).then(() => { if (A.view.name === 'settings' && !dialogOpen()) redo(); }); }); }
      row(tr('Guide TV supplémentaire'), S.get('extraepg_' + A.pl.id, '') ? tr('Défini') : tr('Aucun'), () => go('extra')); }
    sect(tr('Liste')); opt(tr('Mise à jour de la liste'), 'refresh', [['start', tr('À chaque démarrage')], ['daily', tr('Tous les jours')], ['manual', tr('Manuelle')]], 'daily');
    opt(tr('Tri des catégories'), 'gsort', [['p', tr('Ordre du fournisseur')], ['a', tr('De A à Z')], ['c', tr('Mon ordre')]], 'p');
    if (A.live) row(tr('Gérer les catégories'), '', () => go('manage', ''));
    opt(tr('Tri des chaînes'), 'sort', [['p', tr('Ordre du fournisseur')], ['a', tr('De A à Z')], ['n', tr('Par numéro')]], 'p');
    if (A.pl) row(tr('Éléments masqués'), tr('%d catégories, %d chaînes · Tout réafficher', A.g('hidegr').length, A.g('hidech').length), () => { ['hidegr', 'hidech', 'hidem', 'hides'].forEach(k => A.s(k, [])); redo(); });
    f.append(html('muted', `<div style="font-size:26px;margin-top:20px">MyTV ${VERSION} · ${esc(tr('lecteur uniquement, aucune chaîne incluse'))}<br>${COPYRIGHT}</div>`)); root.append(f);
  },

  extra(root) {
    const k = 'extraepg_' + A.pl.id, err = html('bad', ''), f = field(tr('Adresse du guide (http://…)'), S.get(k, ''), 'url'), end = v => { S.set(k, v); Guide.drop(A.pl.id); Guide.error = null; A.stack.pop(); show(); };
    root.append(div('form', html('title', esc(tr('Guide TV supplémentaire'))), html('muted', esc(tr("Colle l'adresse d'un guide au format XMLTV (.xml ou .xml.gz). Il complète le guide de ton fournisseur : les chaînes sans programme sont associées par identifiant ou par nom."))), f, err,
      div('btns', btn(tr('Enregistrer'), () => { const v = f.input.value.trim(); if (v && !/^https?:\/\//i.test(v)) err.textContent = tr('Le lien doit commencer par http:// ou https://'); else end(v); }), btn(tr('Supprimer'), () => end('')), btn(tr('Annuler'), back))));
    setFocus(f);
  },

  /** Ranger et masquer les catégories. OK : afficher/masquer ; appui long : déplacer. */
  manage(root, k) {
    if (k && !A.vod) { A.stack.pop(); show(); return; }
    const hk = hideKey(k), all = k === '' ? A.live.channels : k === 's' ? A.vod.series : A.vod.movies, cnt = new Map(); all.forEach(i => cnt.set(i.group, (cnt.get(i.group) || 0) + 1));
    let gs = ordered(k), hid = new Set(A.g(hk)), mv = null; const unit = k === '' ? '%d chaînes' : k === 's' ? '%d séries' : '%d films', cs = k === '' ? [...new Set(A.live.groups.map(countryOf))] : [];
    const save = () => { A.s(hk, [...hid]); list.refresh(); if (cl) cl.refresh(); };
    const allOf = c => A.live.groups.filter(g => countryOf(g) === c), off = c => allOf(c).every(g => hid.has(g));
    const eye = h => h ? `<div class="s bad">✗ ${esc(tr('Masquée'))}</div>` : `<div class="s acc">✓ ${esc(tr('Visible'))}</div>`;
    const drop = ok => { if (ok) { A.s('ord' + k, gs); S.set('gsort' + k, 'c'); } else gs = ordered(k); mv = null; tip(); list.refresh(); };
    const list = new VList({
      rowH: 92, gap: 12, count: gs.length, cls: i => 'row' + (hid.has(gs[i]) ? ' dim' : '') + (gs[i] === mv ? ' mv' : ''), html: i => `<div class="t cut">${gs[i] === mv ? '↕ ' : ''}${esc(gs[i])}</div><div class="s" style="margin-right:32px">${esc(tr(unit, cnt.get(gs[i]) || 0))}</div>${eye(hid.has(gs[i]))}`,
      ok: i => { if (mv) { drop(true); return; } const g = gs[i]; hid.has(g) ? hid.delete(g) : hid.add(g); save(); },
      long: i => { const g = gs[i], to = j => () => { gs = gs.filter(x => x !== g); gs.splice(j, 0, g); list.idx = j; drop(true); }; menu(g, [[tr('Déplacer avec ▲ ▼'), () => { gs = gs.slice(); mv = g; tip(); list.refresh(); list.focus(); }], [tr('Mettre tout en haut'), to(0)], [tr('Mettre tout en bas'), to(gs.length - 1)], [hid.has(g) ? tr('Afficher la catégorie') : tr('Masquer la catégorie'), () => list.ok(i)]]); },
    });
    const cl = cs.length > 1 ? new VList({ rowH: 92, gap: 12, count: cs.length, cls: i => 'row' + (off(cs[i]) ? ' dim' : ''), html: i => `<div class="t cut">${esc(countryName(cs[i]))}</div>${eye(off(cs[i]))}`, ok: i => { const o = off(cs[i]); allOf(cs[i]).forEach(g => o ? hid.delete(g) : hid.add(g)); save(); } }) : null;
    const hint = html('muted', ''), tip = () => hint.textContent = mv ? tr('▲ ▼ pour déplacer · OK pour poser · Retour pour annuler') : tr('OK : afficher ou masquer · appui long sur OK : déplacer');
    const sorts = [['p', 'Ordre du fournisseur'], ['a', 'De A à Z'], ['c', 'Mon ordre']], bs = div('btns', btn(tr('Tout afficher'), () => { hid.clear(); save(); }, true), btn(tr('Tout masquer'), () => { hid = new Set(gs); save(); }, true));
    const marks = sorts.map(([v, l]) => { const b = btn('', () => { S.set('gsort' + k, v); gs = ordered(k); mark(); list.refresh(); }, true); bs.append(b); return [b, v, l]; }), mark = () => marks.forEach(([b, v, l]) => { b.textContent = tr(l); b.classList.toggle('sel', gsort(k) === v); }); mark();
    const c1 = div('col', html('head', `<h2>${esc(tr('Pays entiers'))}</h2>`)), c2 = div('col', html('head', `<h2>${esc(k === '' ? tr('Listes') : tr('Catégories'))}</h2>`), list.el); c1.style.width = '480px'; c2.style.flex = 1; if (cl) c1.append(cl.el);
    const cols = div('cols', cl ? c1 : null, c2); cols.style.height = '760px'; bs.style.marginTop = '20px'; hint.style.margin = '14px 0';
    root.append(html('title', esc(tr('Gérer les catégories') + ' · ' + tr(k === '' ? 'Direct' : k === 's' ? 'Séries' : 'Films'))), bs, hint, cols); tip(); list.show(); if (cl) cl.show(); list.focus();
    return {
      key(x) {
        if (!mv || dialogOpen()) return false;
        if (x === 'up' || x === 'down') { const i = gs.indexOf(mv), j = i + (x === 'up' ? -1 : 1); if (j >= 0 && j < gs.length) { [gs[i], gs[j]] = [gs[j], gs[i]]; list.idx = j; list.refresh(); list.focus(); } return true; }
        return x !== 'ok';
      },
      back() { if (mv) { drop(false); return true; } return false; },
    };
  },

  guide(root) {
    Player.stop(); const PX = 9, NW = 420, W = 1872 - NW, HALF = 18e5, G = A.gmem || (A.gmem = {}), base = Math.floor(Date.now() / HALF) * HALF - HALF, SPAN = W / PX * 60000; let shift = 0, chans = []; if (!G.pl || G.pl !== A.pl.id) { G.pl = A.pl.id; G.group = null; } if (G.group === null) G.group = A.group;
    const lab = g => g === FAV ? '♥ ' + tr('Favoris') : g === ALL ? '☰ ' + tr('Tout') : g, head = html('head', `<h2 class="cut"></h2>`), ruler = html('ruler', ''), note = html('muted', '');
    const list = new VList({
      rowH: 120, gap: 8, count: 0, cls: i => 'row g' + (A.ch && chans[i].key === A.ch.key ? ' sel' : ''), ok: i => watch(chans[i]), long: i => day(chans[i]),
      html: i => {
        const c = chans[i], s = base + shift, e = s + SPAN, now = Date.now(), p = Guide.of(c);
        return `<div class="nm"><div class="s">${c.number}</div><div>${esc(c.name)}</div></div><div class="ln">` + (p.length ? p.filter(x => x.end > s && x.start < e).map(x => {
          const a = Math.max(x.start, s), z = Math.min(x.end, e), w = (z - a) / 60000 * PX - 4; return `<div class="pg${now >= x.start && now < x.end ? ' now' : ''}" style="left:${(a - s) / 60000 * PX}px;width:${Math.max(4, w)}px">${w > 50 ? `<div class="cut">${esc(x.title)}</div><div class="s">${hm(x.start)}</div>` : ''}</div>`;
        }).join('') : `<div class="s" style="line-height:120px;padding-left:16px">${esc(Guide.data ? tr('Pas de programme disponible') : '')}</div>`) + (now > s && now < e ? `<i style="left:${(now - s) / 60000 * PX}px"></i>` : '') + '</div>';
      },
    });
    const watch = c => { A.search = ''; A.group = G.group; A.level = 0; play(c); go('full'); };
    const day = c => menu(c.name, [['▶ ' + tr('Regarder en plein écran'), () => watch(c)], ['☰ ' + tr('Catégories'), cats], ...Guide.of(c).filter(x => x.end > Date.now()).slice(0, 20).map(x => [`${hm(x.start)}  ${x.title}`, () => setTimeout(() => menu(x.title, [[`${hm(x.start)} – ${hm(x.end)}`], ...(x.desc ? [[x.desc]] : [])], () => {}), 0)])]);
    const cats = () => { const hg = new Set(A.g('hidegr')), g = [FAV, ALL, ...ordered('').filter(x => !hg.has(x))]; menu(tr('Catégories'), g.map(x => [lab(x), () => { G.group = x; fill(); list.focus(0); }, x === G.group])); };
    const time = () => {
      const s = base + shift; $('h2', head).innerHTML = esc(tr('Guide TV')) + '<small>' + new Date(s).toLocaleDateString({ fr: 'fr-FR', en: 'en-GB', es: 'es-ES', pt: 'pt-PT' }[LANG], { weekday: 'long', day: 'numeric', month: 'long' }) + '</small>';
      let h = ''; for (let t = Math.ceil(s / HALF) * HALF; t < s + SPAN; t += HALF) h += `<span style="left:${NW + (t - s) / 60000 * PX}px">${hm(t)}</span>`; ruler.innerHTML = h;
    };
    const move = m => { shift = Math.max(-5 * 36e5, Math.min(34 * 36e5, shift + m * 60000)); time(); list.refresh(); };
    const fill = () => { chans = channelsOf(G.group); cb.textContent = G.group === ALL ? lab(ALL) : '☰ ' + lab(G.group); const i = chans.findIndex(c => A.ch && c.key === A.ch.key); list.reset(chans.length, Math.max(0, i)); state(); };
    const state = () => { note.textContent = Guide.loading ? tr("Chargement du guide… (jusqu'à une minute)") : !Guide.data && Guide.error ? tr('Guide indisponible : %s', Guide.error) : !chans.length ? tr('Aucune chaîne ici.') : tr('◀ ▶ : avancer dans le temps · OK : regarder · appui long : programmes du jour et catégories'); note.className = !Guide.data && Guide.error && !Guide.loading ? 'bad' : 'muted'; };
    const load = f => { const p = Guide.load(A.pl, A.live, f); setTimeout(state, 50); const v = A.view; p.then(() => { if (A.view === v) { state(); list.refresh(); } }); };
    const cb = btn('', cats, true); cb.style.maxWidth = '520px'; cb.style.overflow = 'hidden';
    head.append(cb, btn('◀ 1h', () => move(-60), true), btn(tr('Maintenant'), () => { shift = 0; move(0); }, true), btn('1h ▶', () => move(60), true), btn('⟳', () => load(true), true));
    const box = div('gd', head, ruler, list.el, note); note.style.cssText = 'margin-top:8px;font-size:22px'; root.append(box); time(); fill(); if (chans.length) list.focus(); else setFocus(cb); setTimeout(() => load(false), 0);
    const iv = setInterval(() => { if (!dialogOpen()) list.refresh(); }, 60000);
    return { leave() { clearInterval(iv); }, key(k) { if (dialogOpen()) return false; if (k === 'red') { cats(); return true; } if (k === 'rw' || k === 'ff') { move(k === 'rw' ? -60 : 60); return true; } if (cur && cur._list === list && (k === 'left' || k === 'right')) { move(k === 'left' ? -30 : 30); return true; } return false; } };
  },

  live(root) {
    const wide = S.get('layout', 'preview') === 'list', SP = g => g === FAV || g === ALL, cOf = g => SP(g) ? g : countryOf(g);
    A.country = cOf(A.group); let level = A.ch ? 2 : 0, cs = [], gs = [], chans = [], fs, hc, hg;
    const flex = (c, n) => { c.style.flex = n * 100 + ' 1 0'; return c; }, label = g => g === FAV ? tr('Favoris') : g === ALL ? tr('Toutes les chaînes') : g;
    const two = (t, s) => `<div class="t"><div class="cut">${esc(t)}</div><div class="s">${esc(s)}</div></div>`, inC = c => A.live.groups.filter(g => countryOf(g) === c), off = c => !SP(c) && inC(c).every(g => hg.has(g));
    const togg = () => { A.showHidden = !A.showHidden; data(); }, toggT = () => `<div class="t s">${esc(A.showHidden ? tr('Cacher les éléments masqués') : tr('Voir les éléments masqués'))}</div>`;
    const hide = (l, on) => { const a = new Set(A.g('hidegr')); l.forEach(g => on ? a.add(g) : a.delete(g)); A.s('hidegr', [...a]); data(); };
    const L0 = new VList({
      rowH: 112, gap: 12, count: 0, cls: i => 'row' + (cs[i] === A.country ? ' sel' : '') + (i < cs.length && off(cs[i]) ? ' dim' : ''),
      html: i => { const c = cs[i]; if (!c) return toggT(); return SP(c) ? two(c === FAV ? '♥ ' + tr('Favoris') : '☰ ' + tr('Tout'), tr('%d chaînes', channelsOf(c).length)) : two(countryName(c), (off(c) ? tr('Masqué · ') : '') + tr('%d listes', inC(c).filter(g => A.showHidden || !hg.has(g)).length)); },
      ok: i => { const c = cs[i]; if (!c) togg(); else if (SP(c)) choose(c); else { A.country = c; setLevel(1); } },
      long: i => { const c = cs[i]; if (!c || SP(c)) { L0.ok(i); return; } const o = off(c); menu(countryName(c), [[o ? tr('Afficher le pays') : tr('Masquer le pays'), () => hide(inC(c), !o)]]); },
    });
    const L1 = new VList({
      rowH: 112, gap: 12, count: 0, cls: i => 'row' + (gs[i] === A.group ? ' sel' : '') + (hg.has(gs[i]) ? ' dim' : ''),
      html: i => gs[i] ? two(gs[i], (hg.has(gs[i]) ? tr('Masquée · ') : '') + tr('%d chaînes', channelsOf(gs[i]).length)) : toggT(), ok: i => gs[i] ? choose(gs[i]) : togg(),
      long: i => { const g = gs[i]; if (!g) togg(); else menu(g, [[hg.has(g) ? tr('Afficher la catégorie') : tr('Masquer la catégorie'), () => hide([g], !hg.has(g))]]); },
    });
    const right = new VList({
      rowH: 100, gap: 12, count: 0, cls: i => 'row ch' + (A.ch && chans[i].key === A.ch.key ? ' sel' : '') + (hc.has(chans[i].key) ? ' dim' : ''),
      html: i => { const c = chans[i]; return `<div class="n">${c.number}</div><div class="lg">${img(c.logo)}</div><div class="t cut">${esc(c.name)}</div>${fs.has(c.key) ? '<div class="acc">♥</div>' : ''}<div class="more">⋮</div>`; },
      ok: i => { const c = chans[i]; if (wide) { play(c); go('full'); } else if (A.ch && A.ch.key === c.key && Player.item) go('full'); else { play(c); right.refresh(); info(); } },
      long: i => {
        const c = chans[i], fav = fs.has(c.key), hid = hc.has(c.key);
        const mv = d => () => { const a = A.g('fav'), k = a.indexOf(c.key), j = k + d; if (j >= 0 && j < a.length) { [a[k], a[j]] = [a[j], a[k]]; A.s('fav', a); right.idx = j; fill(true); } };
        menu(c.name, [[fav ? tr('Retirer des favoris') : tr('Ajouter aux favoris'), () => { A.toggle('fav', c.key); fill(true); }], [hid ? tr('Afficher la chaîne') : tr('Masquer la chaîne'), () => { A.toggle('hidech', c.key); fill(true); }],
          [tr('Regarder en plein écran'), () => { if (!A.ch || A.ch.key !== c.key || !Player.item) play(c); go('full'); }],
          ...(fav && A.group === FAV && !A.search ? [['▲ ' + tr('Monter dans les favoris'), mv(-1)], ['▼ ' + tr('Descendre dans les favoris'), mv(1)]] : [])]);
      },
    });
    const H = () => html('head', '<h2 class="cut"></h2>'), h0 = H(), h1 = H(), h2 = H(), h3 = H(), empty = html('muted', ''), prev = html('', ''), box = html('', ''); prev.id = 'prev'; empty.style.cssText = 'white-space:pre-line;font-size:34px;padding:0 24px';
    const manage = () => btn('⚙ ' + tr('Gérer'), () => go('manage', ''), true), guideB = () => btn('📅 ' + tr('Guide TV'), () => go('guide'), true);
    const sortT = () => '⇅' + ({ a: ' A-Z', n: ' N°' }[S.get('sort', 'p')] || ''), sb = btn(sortT(), () => { const o = ['p', 'a', 'n'], s = o[(o.indexOf(S.get('sort', 'p')) + 1) % 3]; S.set('sort', s); sb.textContent = sortT(); fill(); }, true);
    const find = () => ask(tr('Nom de la chaîne…'), A.search, v => { A.search = v; fill(); if (chans.length) right.focus(); }), fb = btn('🔍', find, true);
    $('h2', h0).textContent = tr('Pays'); $('h2', h3).textContent = A.pl.name; h0.append(manage()); h1.append(manage()); h2.append(fb, sb); if (wide) h2.append(guideB()); h3.append(guideB());
    const C0 = flex(div('col', h0, L0.el), 0.22), C1 = flex(div('col', h1, L1.el), 0.27), C2 = div('col', h2, empty, right.el), C3 = div('col', h3, prev, box), cols = div('cols'); root.append(cols);
    const tab = (n, t, l) => { const d = el('tab', `<b>${n}</b><span class="cut">${esc(t)}</span>`, () => setLevel(l)); d._left = d._ok; return d; };
    const fill = keep => {
      fs = new Set(A.g('fav')); hc = new Set(A.g('hidech')); chans = currentList();
      $('h2', h2).textContent = (A.search ? tr('Recherche') : label(A.group)) + ' · ' + chans.length; fb.classList.toggle('sel', !!A.search);
      empty.textContent = chans.length ? '' : A.group === FAV && !A.search ? tr("Aucun favori.\nAppui long sur une chaîne pour l'ajouter.") : tr('Aucune chaîne ici.');
      const i = chans.findIndex(c => A.ch && c.key === A.ch.key); right.reset(chans.length, keep ? right.idx : Math.max(0, i));
    };
    const data = () => {                       // pays et listes
      hg = new Set(A.g('hidegr')); const vis = ordered('').filter(g => A.showHidden || !hg.has(g)); cs = [FAV, ALL, ...new Set(vis.map(countryOf))];
      gs = SP(A.country) ? [] : vis.filter(g => countryOf(g) === A.country); $('h2', h1).textContent = tr('Listes') + ' · ' + (SP(A.country) ? '' : countryName(A.country));
      L0.reset(cs.length + 1, L0.idx); L1.reset(gs.length + 1, L1.idx); fill(true);
    };
    const setLevel = (l, quiet) => {           // le tiroir ouvert replie le précédent en onglet
      level = l; const sp = SP(A.country);
      cols.replaceChildren(...[l === 0 ? C0 : tab(1, tr('Pays') + ' · ' + countryName(A.country), 0), sp || l === 0 ? null : l === 1 ? C1 : tab(2, tr('Liste') + ' · ' + label(A.group), 1), flex(C2, wide ? 1 : l < 2 ? 0.35 : 0.55), wide ? null : flex(C3, l < 2 ? 0.38 : 0.45)].filter(Boolean));
      data(); if (!wide) Player.place(prev.getBoundingClientRect());
      if (l === 0) L0.focus(Math.max(0, cs.indexOf(A.country))); else if (l === 1) L1.focus(Math.max(0, gs.indexOf(A.group))); else if (!quiet) right.focus() || setFocus(fb);
    };
    const choose = g => { A.search = ''; A.group = g; A.country = cOf(g); fill(); setLevel(2); };
    const info = () => {
      prev.innerHTML = A.ch && Player.item ? '' : `<span class="muted">${esc(tr('Choisis une chaîne'))}</span>`; const now = Date.now();
      box.innerHTML = A.ch ? `<div class="cut now1">${A.ch.number}  ${esc(A.ch.name)}</div>` + (A.epg.length ? A.epg.slice(0, 3).map(e => {
        const on = now >= e.start && now < e.end;
        return `<div class="epg${on ? ' now' : ''}"><div class="h ${on ? 'acc' : 'muted'}">${hm(e.start)} – ${hm(e.end)}${on ? '  ·  ' + esc(tr('En cours')) : ''}</div><div class="cut">${esc(e.title)}</div>${on ? `<div class="bar"><b style="width:${100 * (now - e.start) / (e.end - e.start)}%"></b></div>${e.desc ? `<div class="d muted">${esc(e.desc)}</div>` : ''}` : ''}</div>`;
      }).join('') : `<div class="muted" style="font-size:30px">${esc(tr('Pas de programme disponible'))}</div>`) : '';
    };
    Player.fit = 0; if (wide) Player.stop(); fill(); setLevel(level);
    if (A.ch && !Player.item && !wide) play(A.ch);
    info();
    return {
      onEpg: info, zap: d => { if (wide) { if (cur && cur._list) cur._list.page(d); return; } zap(d); fill(); right.focus(); info(); },
      key(k) { if (dialogOpen()) return false; if (k === 'blue') go('guide'); else if (k === 'red') find(); else if (k === 'pause' || k === 'toggle' || k === 'play') { Player.paused ? Player.resumeLive() : k !== 'play' && Player.pauseLive(); } else return false; return true; },
      back() { if (!level) return false; setLevel(level === 2 && !SP(A.country) ? 1 : 0); return true; },
    };
  },

  full() {
    document.body.classList.add('full'); Player.place(null); if (!Player.item) play(A.ch);
    const o = $('#over'); o.style.display = 'block'; let t, num = '', nt, shown;
    const favTxt = () => A.g('fav').includes(A.ch.key) ? tr('Retirer des favoris') : tr('♥ Favori');
    const osd = focus => {
      const now = Date.now(), e = A.epg, a = e.find(x => now >= x.start && now < x.end), n = e.find(x => x.start > now), bi = focus === undefined && shown === 2 ? focusables().indexOf(cur) : -1;
      const d = html('osd', `<div class="hd"><span class="nb">${A.ch.number}</span>${img(A.ch.logo)}<h1 class="cut">${esc(A.ch.name)}${A.g('fav').includes(A.ch.key) ? '  ♥' : ''}</h1><span class="muted">${esc(A.group === FAV ? tr('Favoris') : A.group === ALL ? tr('Toutes les chaînes') : A.group)}</span></div>${a ? `<div class="l">${esc(tr('Maintenant'))}  ${hm(a.start)}–${hm(a.end)}  ${esc(a.title)}</div><div class="bar"><b style="width:${100 * (now - a.start) / (a.end - a.start)}%"></b></div>` : ''}${n ? `<div class="l muted">${esc(tr('Ensuite'))}  ${hm(n.start)}  ${esc(n.title)}</div>` : ''}`);
      if (focus || bi >= 0) {
        d.append(div('btns scx', btn(Player.paused ? '▶ ' + tr('Reprendre') : '⏸ ' + tr('Pause'), pause), Player.delay() > 2000 ? btn('⏭ ' + tr('Direct'), () => { Player.goLive(); osd(true); }) : null, btn(tr('◀ Précédente'), () => step(-1)), btn(tr('Suivante ▶'), () => step(1)), btn(tr('Sous-titres'), () => trackMenu('text')), btn(tr('Audio'), () => trackMenu('audio')), btn(tr('Format'), fitMenu),
          btn(favTxt(), () => { toast(A.toggle('fav', A.ch.key) ? tr('Ajoutée aux favoris') : tr('Retirée des favoris')); osd(); }), btn('📅 ' + tr('Guide TV'), () => go('guide')), btn(tr('Liste des chaînes'), () => { A.stack = [['home'], ['live']]; show(); })));
        shown = 2;
      } else shown = 1;
      o.replaceChildren(d); if (shown === 2) setFocus(focusables()[Math.max(0, bi)]); else cur = null; wake();
    };
    const hideOsd = () => { if (dialogOpen()) return; o.replaceChildren(); shown = 0; cur = null; };
    const wake = () => { clearTimeout(t); t = setTimeout(() => { if (Player.paused) wake(); else hideOsd(); }, 6000); };
    const step = d => { zap(d); osd(); };
    const pause = () => { Player.paused ? Player.resumeLive() : Player.pauseLive(); osd(true); };
    const lag = html('lag', ''), iv = setInterval(() => {       // retard sur le direct
      const s = Math.floor(Player.delay() / 1000), p = Player.paused; if (!p && s < 2) { lag.remove(); return; }
      lag.textContent = (p ? '⏸ ' + tr('En pause') : '⏪ ' + tr('Différé')) + `  −${dur(s)}`; if (!lag.isConnected) document.body.append(lag);
    }, 500);
    osd();
    return {
      wake, onEpg: () => { if (shown) osd(); }, zap: step, leave() { clearTimeout(t); clearTimeout(nt); clearInterval(iv); lag.remove(); }, back() { if (shown === 2) { hideOsd(); return true; } return false; },
      mouse() { if (!shown) osd(true); else wake(); },
      key(k) {
        if (dialogOpen()) return false;
        if (/^\d$/.test(k)) {
          num = (num + k).slice(-5); $('.num') && $('.num').remove(); o.append(html('num', num)); clearTimeout(nt);
          nt = setTimeout(() => { const c = currentList().find(x => x.number === +num) || A.live.channels.find(x => x.number === +num); num = ''; $('.num') && $('.num').remove(); if (c) { if (!currentList().includes(c)) { A.search = ''; A.group = c.group; A.country = countryOf(c.group); A.level = 1; } play(c); osd(); } else toast(tr('Aucune chaîne ici.')); }, 1500);
          return true;
        }
        if (k === 'pause' || k === 'toggle' || k === 'play') { if (k !== 'play' || Player.paused) pause(); return true; }
        if (k === 'blue') { go('guide'); return true; }
        if (shown === 2) { wake(); return k === 'up' || k === 'down' ? (step(k === 'up' ? -1 : 1), true) : false; }
        if (k === 'up') step(-1); else if (k === 'down') step(1); else if (k === 'ok') osd(true); else if (k === 'left' || k === 'right') osd(); else return false;
        return true;
      },
    };
  },

  vod(root, kind) {
    const ser = kind === 's', M = A.mem[kind] || (A.mem[kind] = { group: ALL, q: '', sort: 0, idx: 0 });
    Player.stop();
    if (!A.vod) {
      const w = html('home', `<div>${esc(tr('Chargement du catalogue…'))}</div>`); root.append(w); const pl = A.pl;
      Repo.load(pl, 'vod').then(v => { if (A.pl === pl) A.vod = v; }, e => { w.innerHTML = `<div class="bad">${esc(tr('Impossible de charger le catalogue : %s', e.message))}</div>`; })
        .then(() => { if (A.vod && A.view.name === 'vod') show(); });
      return;
    }
    const c1 = div('col'), c2 = div('col'); c1.style.flex = '26 1 0'; c2.style.flex = '74 1 0'; const cw = div('cols', c1, c2); cw.style.cssText = 'gap:28px;height:1016px;margin:-8px'; root.append(cw);
    const all = ser ? A.vod.series : A.vod.movies, gs = ordered(kind), hk = 'hide' + kind; let groups, list, favs, hid;
    const BIG = S.get('big', false), pos = S.get('pos', {}), cnt = new Map(); const nc = BIG ? 3 : 5, cardH = Math.ceil(((1353 - 24 * (nc - 1)) / nc - 24) * 1.5) + 108; all.forEach(i => cnt.set(i.group, (cnt.get(i.group) || 0) + 1));
    const name = g => g === FAV ? '♥ ' + tr('Favoris') : g === ALL ? '☰ ' + tr('Tout') : g;
    const left = new VList({
      rowH: 102, gap: 12, count: 0, cls: i => 'row' + (groups[i] === M.group && !M.q ? ' sel' : '') + (hid.has(groups[i]) ? ' dim' : ''), html: i => `<div class="t" style="font-size:32px"><div class="cut">${esc(name(groups[i]))}</div><div class="s" style="font-size:24px">${groups[i] === FAV ? favs.size : groups[i] === ALL ? all.filter(x => !hid.has(x.group)).length : cnt.get(groups[i])}</div></div>`,
      ok: i => { M.group = groups[i]; M.q = ''; M.idx = 0; fill(); left.refresh(); if (list.length) grid.focus(0); },
      long: i => { const g = groups[i]; if (g !== FAV && g !== ALL) menu(g, [[hid.has(g) ? tr('Afficher la catégorie') : tr('Masquer la catégorie'), () => { A.toggle(hk, g); cats(); fill(); }], [tr('Voir les éléments masqués'), () => { A.showHidden = !A.showHidden; cats(); }, A.showHidden]]); },
    });
    const grid = new VList({
      rowH: cardH, cols: nc, gap: 24, count: 0, cls: () => 'card',
      html: i => { const c = list[i], p = pos[c.key], b = c.rating ? '★ ' + c.rating : c.year; return `<div class="p">${esc(c.name[0] || '')}${img(c.poster)}${favs.has(c.key) ? '<span class="hv">♥</span>' : ''}${b ? `<span class="bd">${esc(b)}</span>` : ''}${p ? `<div class="bar"><b style="width:${100 * p[0] / p[1]}%"></b></div>` : ''}</div><div class="nm">${esc(c.name)}</div>`; },
      ok: i => { M.idx = i; M.back = true; go(ser ? 'series' : 'movie', list[i]); },
      long: i => { const c = list[i]; menu(c.name, [[tr('Ouvrir'), () => grid.ok(i)], [favs.has(c.key) ? tr('Retirer des favoris') : tr('Ajouter aux favoris'), () => { A.toggle('favvod', c.key); favs = new Set(A.g('favvod')); M.group === FAV ? fill() : grid.refresh(); }]]); },
    });
    const cats = () => { hid = new Set(A.g(hk)); favs = new Set(A.g('favvod')); groups = [FAV, ALL, ...gs.filter(g => A.showHidden || !hid.has(g))]; left.reset(groups.length, Math.max(0, groups.indexOf(M.group))); };
    const h2 = html('head', ''), empty = html('muted', ''); h2.style.height = '100px'; h2.style.gap = '20px';
    const SORTS = ['Ordre du fournisseur', 'Récents', 'De A à Z'];
    const sq = el('srch cut', '', () => ask(tr('Rechercher'), M.q, v => { M.q = v; M.idx = 0; fill(); left.refresh(); if (list.length) grid.focus(0); })), so = btn('', () => { M.sort = (M.sort + 1) % 3; M.idx = 0; fill(); }, true);
    const fill = () => {
      const q = M.q.toLowerCase();
      list = q ? all.filter(i => i.name.toLowerCase().includes(q)) : M.group === FAV ? all.filter(i => favs.has(i.key)) : M.group === ALL ? all.filter(i => !hid.has(i.group)) : all.filter(i => i.group === M.group);
      if (M.sort === 1) list = list.slice().sort((a, b) => b.added - a.added); else if (M.sort === 2) list = list.slice().sort((a, b) => a.name.localeCompare(b.name));
      sq.textContent = '🔍 ' + (M.q || tr('Rechercher')); sq.style.color = M.q ? 'var(--text)' : ''; so.textContent = '⇅ ' + tr(SORTS[M.sort]);
      empty.textContent = list.length ? '' : M.group === FAV && !q ? tr("Aucun favori. Appui long sur une affiche pour l'ajouter.") : tr('Rien à afficher ici.');
      grid.reset(list.length, M.idx);
    };
    h2.append(sq, so, btn('⟳', () => { const p = A.pl; toast(tr('Chargement du catalogue…')); Repo.load(p, 'vod', true).then(v => { if (A.pl === p) { A.vod = v; if (A.view.name === 'vod') show(); } }, e => toast(e.message)); }, true));
    c1.append(div('head', html('', `<h2>${esc(ser ? tr('Séries') : tr('Films'))}</h2>`).firstChild, btn('⚙ ' + tr('Gérer'), () => go('manage', kind), true)), left.el); c2.append(h2, empty, grid.el);
    cats(); fill();
    if (M.back && list.length) { M.back = false; grid.focus(); } else left.focus();
    return { back() { if (cur && cur._list !== left) { left.focus(Math.max(0, groups.indexOf(M.group))); return true; } return false; } };
  },

  movie(root, it) {
    const url = it.url || `${Xtream.base(A.pl)}/movie/${Xtream.cred(A.pl)}/${it.id}.${it.ext}`;
    const draw = d => {
      const p = S.get('pos', {})[it.key], bs = div('btns'), start = at => go('player', { it, title: it.name, url, at });
      if (p) bs.append(btn('▶ ' + tr('Reprendre à %s', dur(p[0])), () => start(p[0])), btn(tr('Depuis le début'), () => start(0))); else bs.append(btn('▶ ' + tr('Lecture'), () => start(0)));
      const fb = btn('', () => { A.toggle('favvod', it.key); lab(); }), lab = () => fb.textContent = A.g('favvod').includes(it.key) ? '♥ ' + tr('Retirer des favoris') : '♡ ' + tr('Ajouter aux favoris'); lab(); bs.append(fb);
      detail(root, it, d, bs); setFocus($('.btn', bs));
    };
    draw(it.info); if (!it.info && it.id) Xtream.movieInfo(A.pl, it.id).then(d => { it.info = d; if (A.view.it === it && !dialogOpen()) draw(d); }, () => {});
    return { it };
  },

  series(root, it) {
    const draw = r => {
      const eps = r.episodes, pos = S.get('pos', {}), seasons = [...new Set(eps.map(e => e.season))].sort((a, b) => a - b), last = S.get('ep', {})[it.key], li = eps.findIndex(e => e.key === last);
      let season = li >= 0 ? eps[li].season : seasons[0], shown = [];
      const start = e => { const p = S.get('pos', {})[e.key], run = at => go('player', { it: e, sk: it.key, title: `${it.name} · S${e.season}E${e.number}`, url: e.url, at, next: eps.slice(eps.indexOf(e) + 1) }); p ? menu(e.title || it.name, [[tr('Reprendre à %s', dur(p[0])), () => run(p[0])], [tr('Depuis le début'), () => run(0)]]) : run(0); };
      const vl = new VList({ rowH: 184, gap: 16, count: 0, cls: i => 'ep' + (shown[i].key === last ? ' sel' : ''), html: i => { const e = shown[i], p = pos[e.key], sub = [e.duration, p && tr('Reprendre à %s', dur(p[0]))].filter(Boolean).join('  ·  '); return `<div class="th">${img(e.image)}${p ? `<div class="bar"><b style="width:${100 * p[0] / p[1]}%"></b></div>` : ''}</div><div class="t"><div class="cut">${e.number}. ${esc(e.title)}</div>${sub ? `<div class="s acc">${esc(sub)}</div>` : ''}${e.plot ? `<div class="d">${esc(e.plot)}</div>` : ''}</div>`; }, ok: i => start(shown[i]) });
      const bs = div('btns scx'), sbs = seasons.map(s => { const b = btn(tr('Saison %d', s), () => pick(s), true); bs.append(b); return b; });
      const pick = s => { season = s; shown = eps.filter(e => e.season === s); vl.reset(shown.length, Math.max(0, shown.findIndex(e => e.key === last))); sbs.forEach((b, i) => b.classList.toggle('sel', seasons[i] === s)); };
      const fb = btn('', () => { A.toggle('favvod', it.key); lab(); }, true), lab = () => fb.textContent = A.g('favvod').includes(it.key) ? '♥ ' + tr('Retirer des favoris') : '♡ ' + tr('Ajouter aux favoris'); lab(); bs.append(fb);
      const x = detail(root, it, r.info, bs, true); if (eps.length) { x.append(vl.el); pick(season); li >= 0 ? vl.focus() : setFocus(sbs[0]); } else { x.append(html('muted', esc(tr('Aucun épisode disponible')))); setFocus(fb); }
    };
    if (it.eps) draw(it.eps);
    else if (A.vod.episodes) draw({ info: { plot: it.plot }, episodes: A.vod.episodes[it.key] || [] });
    else {
      detail(root, it, null, null, true);
      Xtream.seriesInfo(A.pl, it.id).then(r => { it.eps = r; if (A.view.it === it) draw(r); }, e => { if (A.view.it === it) $('.rt', root).append(html('bad', esc(tr('Impossible de charger la série : %s', e.message)))); });
    }
    return { it };
  },

  player(root, a) {
    document.body.classList.add('full'); Player.fit = 0; Player.place(null); Player.playVod(a, a.url, a.at);
    if (a.sk) { const m = S.get('ep', {}); m[a.sk] = a.it.key; S.set('ep', m); }
    const o = $('#over'); o.style.display = 'block'; let t, shown = 0, n = 0, seekT, target = null, b1, pp;
    const save = () => {
      const d = Player.len(), p = target == null ? Player.pos() : target; if (!isFinite(d) || d < 60 || !Player.started) return;
      const m = S.get('pos', {}); delete m[a.it.key]; if (p > 15 && p < d * 0.95) m[a.it.key] = [Math.floor(p), Math.floor(d)];
      const ks = Object.keys(m); if (ks.length > 500) delete m[ks[0]]; S.set('pos', m);
    };
    const tick = () => { if (!shown) return; const p = target == null ? Player.pos() : target, d = isFinite(Player.len()) ? Player.len() : 0; $('.tl', o).innerHTML = `<span>${dur(p)}</span><div class="bar"><b style="width:${d ? 100 * p / d : 0}%"></b></div><span>${dur(d)}</span>`; if (pp) pp.textContent = V.paused ? '▶ ' + tr('Lecture') : '⏸ ' + tr('Pause'); };
    const wake = () => { clearTimeout(t); t = setTimeout(() => { if (!dialogOpen() && !V.paused) hideO(); else wake(); }, 5000); };
    const hideO = () => { o.replaceChildren(); shown = 0; cur = null; };
    const showO = () => {
      if (!shown) {
        shown = 1; pp = btn('', toggle);
        o.replaceChildren(div('osd', html('', `<h1 class="cut">${esc(a.title)}</h1>`), html('tl', ''), div('btns scx', btn('⏪ 10 s', () => seek(-10)), pp, btn('10 s ⏩', () => seek(10)), btn('1 min ⏩', () => seek(60)), btn(tr('Sous-titres'), () => trackMenu('text')), btn(tr('Audio'), () => trackMenu('audio')), btn(tr('Format'), fitMenu), a.next && a.next.length ? btn(tr('Épisode suivant'), next) : null)));
        setFocus(pp);
      } tick(); wake();
    };
    const toggle = () => { V.paused ? V.play() : V.pause(); save(); setTimeout(tick, 60); showO(); };
    const seek = s => {
      if (!isFinite(Player.len()) || !Player.started) return; showO(); target = Math.max(0, Math.min(Player.len() - 5, (target == null ? Player.pos() : target) + s)); tick();
      clearTimeout(seekT); seekT = setTimeout(() => { Player.seekTo(target); target = null; n = 0; }, Player.conv ? 900 : 500);
    };
    const next = () => { save(); const [e, ...r] = a.next; const s = a.title.split(' · ')[0]; A.stack.pop(); go('player', { it: e, sk: a.sk, title: `${s} · S${e.season}E${e.number}`, url: e.url, at: 0, next: r }); };
    Player.onEnd = () => { const m = S.get('pos', {}); delete m[a.it.key]; S.set('pos', m); if (a.next && a.next.length) next(); else back(); };
    const iv = setInterval(tick, 1000), sv = setInterval(save, 10000); showO();
    return {
      wake, mouse: showO, leave() { save(); clearInterval(iv); clearInterval(sv); clearTimeout(t); clearTimeout(seekT); Player.onEnd = null; Player.stop(); V.style.display = 'none'; },
      back() { if (shown && Player.started && !V.paused) { hideO(); return true; } return false; },
      key(k) {
        if (dialogOpen()) return false; wake();
        if (k === 'play') { V.play(); showO(); } else if (k === 'pause' || k === 'toggle') toggle(); else if (k === 'rw') seek(-30); else if (k === 'ff') seek(30); else if (k === 'stop') { A.stack.pop(); show(); }
        else if (shown) return false;
        else if (k === 'left') seek(-(n++ > 6 ? 60 : 10)); else if (k === 'right') seek(n++ > 6 ? 60 : 10); else if (k === 'ok') toggle(); else if (k === 'up' || k === 'down') showO(); else return false;
        return true;
      },
    };
  },
};

function detail(root, it, d, bs, ser) {
  const i = d || {}, meta = [i.year || it.year, i.genre, i.duration, (i.rating || it.rating) && '★ ' + (i.rating || it.rating)].filter(Boolean).join('  ·  '), bd = i.backdrop || it.poster, web = u => u && /^https?:/i.test(u), plot = i.plot || it.plot || (d ? '' : tr('Chargement…'));
  const rt = html('rt', `<div class="tt">${esc(it.name)}</div>${meta ? `<div class="acc cut" style="font-size:28px">${esc(meta)}</div>` : ''}`); if (bs) rt.append(bs);
  if (plot) rt.append(html('pl' + (ser ? ' s' : ''), esc(plot))); if (i.director && !ser) rt.append(html('x', esc(tr('Réalisation : %s', i.director)))); if (i.cast) rt.append(html('x', esc(tr('Avec : %s', i.cast))));
  const x = div('detail', html('bk' + (ser ? ' s' : ''), ''), html('gr', ''), div('top', html('', web(it.poster) ? `<img class="po" src="${esc(it.poster)}" onerror="this.style.visibility='hidden'">` : '<div class="po"></div>'), rt));
  if (web(bd)) $('.bk', x).style.backgroundImage = `url("${bd.replace(/["\\\n]/g, encodeURIComponent)}")`;
  root.replaceChildren(x); return x;
}

// ---------- télécommande ----------
const KEYS = { 37: 'left', 38: 'up', 39: 'right', 40: 'down', 13: 'ok', 461: 'back', 27: 'back', 415: 'play', 19: 'pause', 10252: 'toggle', 413: 'stop', 412: 'rw', 417: 'ff', 33: 'chup', 34: 'chdown', 403: 'red', 404: 'green', 405: 'yellow', 406: 'blue' };
let press = null;
function pressStart(n) { pressCancel(); if (!n) return; const me = press = { n }; me.t = setTimeout(() => { if (press === me) { me.done = true; if (n.isConnected) fire(n, true); } }, 600); }
function pressCancel() { if (press) clearTimeout(press.t); press = null; }
function pressEnd() { const p = press; if (!p) return; pressCancel(); if (!p.done && p.n.isConnected) fire(p.n, false); }

document.addEventListener('keydown', e => {
  const k = KEYS[e.keyCode] || (e.keyCode >= 48 && e.keyCode <= 57 ? String(e.keyCode - 48) : null), ae = document.activeElement;
  if (ae && ae.tagName === 'INPUT') {
    if (k === 'ok' && e.keyCode === 13) { e.preventDefault(); const f = ae.onenter; ae.blur(); if (f) f(); else navigate('down'); }
    else if (e.keyCode === 461 || k === 'back') { e.preventDefault(); ae.blur(); }
    else if (k === 'up' || k === 'down') { e.preventDefault(); ae.blur(); navigate(k); }
    return;
  }
  if (!k) return; e.preventDefault();
  if (k === 'ok' && e.repeat) return;
  if (k === 'back') { if (!e.repeat) back(); return; }
  if (!dialogOpen() && (k === 'chup' || k === 'chdown')) { const d = k === 'chup' ? 1 : -1; if (A.view.zap && A.live) A.view.zap(d); else if (cur && cur._list) cur._list.page(d); return; }
  if (A.view.key && A.view.key(k)) return;
  if (k === 'ok') pressStart(cur && cur.isConnected ? cur : null); else if (['left', 'right', 'up', 'down'].includes(k)) { navigate(k); if (k === 'left' && cur && cur._left) cur._left(); }
});
document.addEventListener('keyup', e => { if (e.keyCode === 13) pressEnd(); });
// Magic Remote : le pointeur vise, la molette fait défiler.
let mx = -1, my = -1;
document.addEventListener('mousemove', e => { if (Math.abs(e.clientX - mx) + Math.abs(e.clientY - my) < 4) return; mx = e.clientX; my = e.clientY; if (A.view && A.view.mouse && !dialogOpen()) A.view.mouse(); const n = e.target.closest && e.target.closest('.f'); if (n && n !== cur && layer().contains(n)) setFocus(n, true); });
document.addEventListener('mousedown', e => { if (e.target.tagName === 'INPUT') return; const n = e.target.closest('.f'); if (n && layer().contains(n)) { e.preventDefault(); setFocus(n, true); if (e.target.classList.contains('more')) fire(n, true); else pressStart(n); } });
document.addEventListener('mouseup', pressEnd);
document.addEventListener('wheel', e => { const v = e.target.closest('.vl'), l = v && v._vl; if (l) { l.top += Math.sign(e.deltaY) * l.step * (l.cols > 1 ? 1 : 2); l.draw(); if (cur && cur._list === l && !cur.isConnected) cur = null; } }, { passive: true });
// L'appli passe en arrière-plan : on libère la connexion, puis on reprend la chaîne au retour.
document.addEventListener('visibilitychange', () => {
  if (document.hidden) { A.resume = Player.live && Player.item; if (A.resume) Player.stop(); else if (Player.item) V.pause(); }
  else if (A.resume) { play(A.resume); A.resume = null; }
});

/**
 * Mise à jour automatique : télécharge le nouveau code et l'applique dès que la télé est au repos sur l'accueil.
 * Rend '' (à jour), la version prête, ou 'ipk' s'il faut réinstaller l'appli.
 */
const vnum = v => String(v).split('.').reduce((a, x) => a * 100000 + (+x || 0), 0);
async function checkUpdate() {
  const b = JSON.parse(await http(LIVE + '?t=' + Math.floor(Date.now() / 3e5), 30000));
  if (b.pk) { S.set('pk', b.pk); if (await sealedPreset(b.pk)) A.presetNew = true; }   // nouveau serveur : appliqué au prochain moment calme
  if (!b.version || !b.files || vnum(b.version) <= vnum(VERSION) || localStorage.getItem('mytv.bad') === b.version) return A.update = '';
  if (b.shell !== window.SHELL) return A.update = 'ipk';
  const t = JSON.stringify(b); localStorage.setItem('mytv.code', t); if (localStorage.getItem('mytv.code') !== t) throw new Error(tr('Échec : %s', 'stockage'));
  return A.update = b.version;
}
let lastInput = 0;
const applyUpdate = () => { if ((A.update && A.update !== 'ipk' || A.presetNew) && A.view.name === 'home' && !dialogOpen() && !A.loading && !document.hidden && Date.now() - lastInput > 8000) location.reload(); };
const autoUpdate = () => setTimeout(autoUpdate, 3000);
['keydown', 'mousedown', 'wheel'].forEach(e => document.addEventListener(e, () => { lastInput = Date.now(); }, true));
setInterval(applyUpdate, 5000); setInterval(autoUpdate, 6 * 36e5);

// ---------- démarrage ----------
theme(S.get('theme', 'night'));
/**
 * Version perso : la liste intégrée est ajoutée une fois, sans doublon. Quand le serveur change dans GitHub,
 * la mise à jour automatique apporte la nouvelle liste chiffrée (clé connue de la seule appli perso).
 */
const presetNorm = s => String(s || '').trim().replace(/^https?:\/\//i, '').replace(/\/+$/, '').toLowerCase();
function applyPreset(P) {
  if (!P || !P.server) return false;
  const sig = hash(JSON.stringify({ server: P.server, user: P.user, pass: P.pass })), seen = S.get('presets', null) || [S.get('preset', '')];
  if (seen.includes(sig)) return false;
  const same = A.pls.find(p => p.id === S.get('presetId', '')) || A.pls.find(p => p.id === 'preset')
    || A.pls.find(p => p.type === 'xtream' && presetNorm(p.server) === presetNorm(P.server) && p.username === P.user)
    || A.pls.find(p => p.type === 'xtream' && p.username === P.user);
  const p = Object.assign(same || { id: 'preset', name: 'Ma liste', type: 'xtream', url: '' }, { server: P.server, username: P.user, password: P.pass });
  if (!same) A.pls.unshift(p); else { Cache.del('live_' + p.id); Cache.del('vod_' + p.id); Guide.drop(p.id); }   // listes gardées avec l'ancien serveur
  S.set('playlists', A.pls); S.set('current', p.id); S.set('presetId', p.id); S.set('preset', sig); S.set('presets', [sig, ...seen.filter(Boolean)].slice(0, 20));
  return true;
}
async function sealedPreset(pk) {
  if (!window.PRESET_KEY || !pk || !window.crypto || !crypto.subtle) return false;
  try {
    const bin = b => Uint8Array.from(atob(b), c => c.charCodeAt(0)), raw = Uint8Array.from(PRESET_KEY.match(/../g), h => parseInt(h, 16));
    const key = await crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['decrypt']);
    const P = JSON.parse(new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: bin(pk.iv) }, key, bin(pk.d))));
    return applyPreset(P);
  } catch (e) { return false; }
}
if (window.PRESET) applyPreset(PRESET);
if (window.PRESET && !S.get('starterPt', false)) {   // version perso : chaînes portugaises gratuites, depuis leur source officielle
  A.pls.push({ id: 'starter-pt', name: 'Chaînes gratuites (Portugal)', type: 'm3u', url: STARTER_PT, server: '', username: '', password: '' }); S.set('playlists', A.pls); S.set('starterPt', true);
}
if (!A.pls.length && !S.get('starter', false)) {
  A.pls.push({ id: 'starter-fr', name: 'Chaînes gratuites (France)', type: 'm3u', url: STARTER, server: '', username: '', password: '' }); S.set('playlists', A.pls);
}
S.set('starter', true);
checkUpdate().then(v => { if (v && A.view.name === 'home' && !dialogOpen()) show(); }, () => {});
home();
if (A.pls.length) openList(A.pls.find(p => p.id === S.get('current', null)) || A.pls[0]).then(() => {
  if (S.get('autoplay', false) && A.ch && A.view.name === 'home') { go('live'); go('full'); }
});
window.MYTV_OK = true;
