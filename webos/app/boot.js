'use strict';
/**
 * Démarrage : lance la version la plus récente du code, celle du .ipk ou celle téléchargée depuis GitHub.
 * Si une version téléchargée plante au lancement, elle est jetée et celle du .ipk reprend.
 */
(function () {
  var KEY = 'mytv.code', TRY = 'mytv.trying', BAD = 'mytv.bad', FILES = ['i18n.js', 'data.js', 'shift.js', 'guide.js', 'ui.js', 'player.js', 'app.js'];
  var num = function (v) { return String(v).split('.').reduce(function (a, x) { return a * 100000 + (+x || 0); }, 0); };
  var drop = function (v) { try { localStorage.setItem(BAD, v); localStorage.removeItem(KEY); localStorage.removeItem(TRY); } catch (e) { /* rien */ } };
  var b = null;
  try {
    b = JSON.parse(localStorage.getItem(KEY));
    if (b && localStorage.getItem(TRY) === b.version) { drop(b.version); b = null; }          // bloquée au lancement précédent
    if (b && (b.shell !== window.SHELL || num(b.version) <= num(window.BUILD) || !FILES.every(function (f) { return b.files[f]; }) || !b.files['style.css'])) { localStorage.removeItem(KEY); b = null; }
    if (b) localStorage.setItem(TRY, b.version);
  } catch (e) { b = null; }
  window.CODE_VERSION = b ? b.version : window.BUILD;
  if (!b) {
    var l = document.createElement('link'); l.rel = 'stylesheet'; l.href = 'style.css'; document.head.appendChild(l);
    FILES.forEach(function (f) { var s = document.createElement('script'); s.src = f; s.async = false; document.body.appendChild(s); });
    return;
  }
  var st = document.createElement('style'); st.textContent = b.files['style.css']; document.head.appendChild(st);
  var bad = false, on = function () { bad = true; }; window.addEventListener('error', on);
  FILES.forEach(function (f) { if (bad) return; var s = document.createElement('script'); s.textContent = b.files[f]; document.body.appendChild(s); });
  window.removeEventListener('error', on);
  if (bad || !window.MYTV_OK) { drop(b.version); location.reload(); return; }
  localStorage.removeItem(TRY);
})();
