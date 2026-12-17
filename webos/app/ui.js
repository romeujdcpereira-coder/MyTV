'use strict';
const $ = (s, r = document) => r.querySelector(s);
const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const img = u => u && /^https?:/i.test(u) ? `<img src="${esc(u)}" onerror="this.remove()">` : '';
const hm = t => new Date(t).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
const dur = s => { s = Math.max(0, Math.floor(s || 0)); const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, z = n => String(n).padStart(2, '0'); return (h ? h + ':' + z(m) : m) + ':' + z(s % 60); };

/** Élément qu'on peut viser à la télécommande. */
function el(cls, html, ok, long) {
  const d = document.createElement('div'); d.className = 'f ' + cls; d.innerHTML = html; d._ok = ok; d._long = long; return d;
}
const btn = (t, ok, small) => el('btn' + (small ? ' small' : ''), esc(t), ok);
function div(cls, ...kids) { const d = document.createElement('div'); d.className = cls; kids.forEach(k => k && d.append(k)); return d; }
function html(cls, h) { const d = document.createElement('div'); d.className = cls; d.innerHTML = h; return d; }

/** Liste ou grille qui ne dessine que ce qui est visible : fluide même avec 50 000 éléments. */
class VList {
  constructor(o) {                             // {rowH, cols, gap, count, cls(i), html(i), ok(i), long(i)}
    Object.assign(this, { cols: 1, gap: 10, idx: 0, top: 0 }, o);
    this.el = document.createElement('div'); this.el.className = 'vl'; this.el._vl = this;
    this.in = document.createElement('div'); this.in.className = 'in'; this.el.append(this.in); this.nodes = new Map();
  }
  get step() { return this.rowH + this.gap; }
  get max() { return Math.max(0, Math.ceil(this.count / this.cols) * this.step - this.gap - this.el.clientHeight); }
  draw() {
    const H = this.el.clientHeight, W = this.el.clientWidth, w = (W - this.gap * (this.cols - 1)) / this.cols;
    this.top = Math.min(Math.max(0, this.top), this.max);
    const a = Math.max(0, Math.floor(this.top / this.step) - 2) * this.cols, b = Math.min(this.count, (Math.ceil((this.top + H) / this.step) + 2) * this.cols);
    for (const [i, n] of this.nodes) if (i < a || i >= b) { n.remove(); this.nodes.delete(i); }
    for (let i = a; i < b; i++) if (!this.nodes.has(i)) {
      const n = el('it ' + this.cls(i), this.html(i)); n._list = this; n._i = i;
      n.style.cssText = `left:${(i % this.cols) * (w + this.gap)}px;top:${Math.floor(i / this.cols) * this.step}px;width:${w}px;height:${this.rowH}px`;
      this.in.append(n); this.nodes.set(i, n);
    }
    this.in.style.transform = `translateY(${-this.top}px)`;
  }
  reset(count, idx = 0) { const had = cur && cur._list === this; this.nodes.forEach(n => n.remove()); this.nodes.clear(); this.count = count; this.idx = Math.max(0, Math.min(idx, count - 1)); this.show(); if (had) { if (count) this.focus(); else focusFirst(); } }
  refresh() { this.reset(this.count, this.idx); }
  show() { const y = Math.floor(this.idx / this.cols) * this.step, H = this.el.clientHeight, m = H > 3 * this.step ? this.step : 0; if (y < this.top + m) this.top = y - m; if (y + this.rowH > this.top + H - m) this.top = y + this.rowH - H + m; this.draw(); }
  focus(i = this.idx) { if (!this.count) return false; this.idx = Math.max(0, Math.min(i, this.count - 1)); this.show(); setFocus(this.nodes.get(this.idx)); return true; }
  move(d) {
    const c = this.idx % this.cols;
    if (d === 'up' && this.idx >= this.cols) return this.focus(this.idx - this.cols);
    if (d === 'down' && Math.floor(this.idx / this.cols) < Math.floor((this.count - 1) / this.cols)) return this.focus(this.idx + this.cols);
    if (d === 'left' && c > 0) return this.focus(this.idx - 1);
    if (d === 'right' && c < this.cols - 1 && this.idx < this.count - 1) return this.focus(this.idx + 1);
    return false;
  }
  page(n) { return this.focus(this.idx + n * this.cols * Math.max(1, Math.floor(this.el.clientHeight / this.step) - 1)); }
}

// ---------- focus ----------
let cur = null;
function setFocus(n, quiet) {
  if (!n) return;
  if (cur && cur !== n) cur.classList.remove('on');
  cur = n; n.classList.add('on');
  if (n._list) n._list.idx = n._i;
  else if (!quiet && n.scrollIntoView && n.closest('.list,.form,.scx,.cards')) n.scrollIntoView({ block: n.closest('.form') ? 'center' : 'nearest', inline: 'nearest' });
}
const layer = () => dialogOpen() ? $('#dialog') : document.body.classList.contains('full') ? $('#over') : $('#screen');
function focusables() { return [...layer().querySelectorAll('.f')].filter(n => n.offsetParent !== null); }
function focusFirst() { const n = focusables()[0]; if (n) n._list ? n._list.focus() : setFocus(n); }
function navigate(d) {
  if (!cur || !cur.isConnected || !layer().contains(cur)) { focusFirst(); return; }
  if (cur._list && cur._list.move(d)) return;
  const r = cur.getBoundingClientRect(), cx = r.left + r.width / 2, cy = r.top + r.height / 2;
  let best = null, score = 1e9;
  for (const n of focusables()) {
    if (n === cur || (cur._list && n._list === cur._list)) continue;
    const q = n.getBoundingClientRect(), vp = n._list ? n._list.el.getBoundingClientRect() : null;
    if (vp && (q.bottom <= vp.top + 2 || q.top >= vp.bottom - 2)) continue;
    const gap = { left: r.left - q.right, right: q.left - r.right, up: r.top - q.bottom, down: q.top - r.bottom }[d];
    if (gap < -6) continue;
    const hor = d === 'left' || d === 'right';
    const off = hor ? Math.max(0, q.top - cy, cy - q.bottom) : Math.max(0, q.left - cx, cx - q.right);
    const s = Math.max(0, gap) + off * 2 + (hor ? Math.abs(q.top + q.height / 2 - cy) : Math.abs(q.left + q.width / 2 - cx)) * 0.05;
    if (s < score) { score = s; best = n; }
  }
  if (best) best._list ? best._list.focus() : setFocus(best);
}
function fire(n, long) {
  if (!n) return;
  if (n._list) { const l = n._list; if (long && l.long) l.long(n._i); else l.ok(n._i); }
  else if (long && n._long) n._long(); else if (n._ok) n._ok();
}

// ---------- fenêtres ----------
let dlgBack = null, dlgOnClose = null;
const dialogOpen = () => $('#dialog').style.display === 'flex';
function menu(title, items, onClose) {
  if (!dialogOpen()) dlgBack = cur;
  dlgOnClose = onClose || null;
  const list = html('list', '');
  for (const [label, fn, sel] of items) list.append(el('m', esc((sel ? '✓ ' : '') + label), () => { closeDialog(); fn && fn(); }));
  if (items.length) list.append(el('m q', esc(tr('Fermer')), closeDialog));
  const box = div('dlg', html('', `<h2 class="cut">${esc(title)}</h2>`), list);
  $('#dialog').replaceChildren(box); $('#dialog').style.display = 'flex';
  const s = Math.max(0, items.findIndex(i => i[2])); setFocus(list.children[s]);
}
function closeDialog() {
  $('#dialog').style.display = 'none'; $('#dialog').replaceChildren();
  if (dlgBack && dlgBack.isConnected) setFocus(dlgBack); else { cur = null; focusFirst(); }
  const f = dlgOnClose; dlgOnClose = null; if (f) f();
}
let toastT;
function toast(t) { const d = $('#toast'); d.textContent = t; d.style.display = 'block'; clearTimeout(toastT); toastT = setTimeout(() => d.style.display = 'none', 2500); }

/** Champ de texte : OK ouvre le clavier de la télé. */
function field(label, value, type, onDone) {
  const f = el('field', `<input type="${type || 'text'}" placeholder=" " autocomplete="off" autocapitalize="off" spellcheck="false"><label>${esc(label)}</label>`, () => { i.focus(); });
  const i = $('input', f); i.value = value || ''; f.input = i;
  i.onfocus = () => { f.classList.add('edit'); setFocus(f); };
  i.onblur = () => { f.classList.remove('edit'); if (onDone) onDone(i.value); };
  return f;
}
