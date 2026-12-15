const $ = s => document.querySelector(s);
const P = { grid: 'M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z', add: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6z',
  info: 'M11 7h2v2h-2zm0 4h2v6h-2zm1-9a10 10 0 100 20 10 10 0 000-20z', del: 'M6 19a2 2 0 002 2h8a2 2 0 002-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z' };
const ic = n => `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${P[n]}"/></svg>`;
const SHAPES = ['50%', '34% 66% 58% 42%/45% 40% 60% 55%', '30%', '62% 38% 30% 70%/55% 35% 65% 45%', '42% 58% 70% 30%/40% 60% 40% 60%'];
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const LABEL = { working: 'Working', idle: 'Ready', limited: 'Limit reached', 'signed-out': 'Sign in needed', loading: 'Loading' };
let accts = [], view = null, files = [];
const shp = a => SHAPES[a.shape % SHAPES.length];

function doing(a) {
  if (a.status === 'working') return `Working in "${a.title || 'a chat'}"`;
  if (a.status === 'limited') return a.resetText || 'Limit reached. Claude has not shown a reset time yet.';
  if (a.status === 'signed-out') return 'Switch to this account and sign in to Claude.';
  if (a.status === 'idle') return a.title ? `Idle in "${a.title}"` : 'Idle. Ready for a new chat.';
  return 'Loading Claude…';
}
function render() {
  $('#accts').innerHTML = accts.map(a => `<button class="av ${view === a.id ? 'on' : ''} ${a.status}" style="--c:${a.color};--r:${shp(a)}" data-sw="${a.id}" title="${esc(a.name)}: ${LABEL[a.status]}" aria-label="Switch to ${esc(a.name)}">${esc((a.name[0] || '?').toUpperCase())}</button>`).join('');
  $('#dashBtn').classList.toggle('on', view === null);
  const n = s => accts.filter(a => a.status === s).length;
  $('#sum').innerHTML = accts.length ? `<span class="chip">${n('working')} working</span><span class="chip">${n('limited')} at limit</span><span class="chip">${accts.length} total</span>` : '';
  $('#cards').innerHTML = accts.length ? accts.map(a => `
  <article class="card ${a.status}" style="--c:${a.color};--r:${shp(a)}">
    <header><div class="blob">${esc((a.name[0] || '?').toUpperCase())}</div><div><h2>${esc(a.name)}</h2><span class="pill ${a.status}">${LABEL[a.status]}</span></div></header>
    <p class="doing">${esc(doing(a))}</p>
    ${a.status === 'limited' ? `<p class="eta" data-t="${a.resetAt || ''}"></p>` : ''}
    <div class="opts">
      <label class="sw"><input type="checkbox" data-opt="autoContinue" data-id="${a.id}" ${a.autoContinue ? 'checked' : ''}><span></span>Auto-continue long tasks</label>
      <label class="sw"><input type="checkbox" data-opt="notify" data-id="${a.id}" ${a.notify ? 'checked' : ''}><span></span>Notify on reset and finish</label>
    </div>
    <footer><button class="btn fill" data-sw="${a.id}">Switch</button><button class="btn tonal" data-compose="${a.id}">Compose</button><button class="icon" data-rm="${a.id}" aria-label="Remove ${esc(a.name)}">${ic('del')}</button></footer>
  </article>`).join('') : `<div class="empty"><h2>Add your first account</h2><p>Each account gets its own sign-in, kept separate from the others. Switch between them in one click.</p></div>`;
  tick();
}
function tick() {
  document.querySelectorAll('[data-t]').forEach(el => {
    const t = +el.dataset.t; if (!t) { el.textContent = 'Reset time not shown yet'; return; }
    const d = t - Date.now(); if (d <= 0) { el.textContent = 'Resetting…'; return; }
    const h = Math.floor(d / 36e5), m = Math.floor(d % 36e5 / 6e4), s = Math.floor(d % 6e4 / 1e3);
    el.textContent = `Resets in ${h ? h + 'h ' : ''}${m}m ${String(s).padStart(2, '0')}s at ${new Date(t).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })}`;
  });
}
async function go(id) { view = id; await api.show(id); $('#dash').hidden = id !== null; render(); }
async function dash() { await go(null); }

document.addEventListener('click', async e => {
  const t = e.target.closest('button'); if (!t) return;
  if (t.dataset.sw) go(t.dataset.sw);
  else if (t.dataset.rm) { const a = accts.find(x => x.id === t.dataset.rm); if (confirm(`Remove ${a.name}? This signs it out of ClaudeX.`)) api.remove(a.id); }
  else if (t.dataset.compose) openCompose(t.dataset.compose);
});
document.addEventListener('change', e => { const o = e.target.dataset.opt; if (o) api.patch(e.target.dataset.id, { [o]: e.target.checked }); });
$('#dashBtn').onclick = dash;
$('#addBtn').onclick = async () => { await dash(); $('#addName').value = ''; $('#addDlg').showModal(); $('#addName').focus(); };
$('#addDlg').addEventListener('close', async () => { if ($('#addDlg').returnValue === 'ok') { const id = await api.add($('#addName').value); view = id; $('#dash').hidden = true; render(); } });
async function openCompose(id) {
  await dash(); files = []; $('#cFiles').textContent = 'No files'; $('#cErr').hidden = true;
  $('#cAcct').innerHTML = accts.map(a => `<option value="${a.id}" ${a.id === id ? 'selected' : ''}>${esc(a.name)}</option>`).join('');
  $('#composeDlg').showModal();
}
$('#cText').oninput = () => { const w = $('#cText').value.trim().split(/\s+/).filter(Boolean).length; $('#cCount').textContent = `${w} words`; };
$('#cPick').onclick = async () => { files = await api.pick(); $('#cFiles').textContent = files.length ? `${files.length} file(s)` : 'No files'; };
$('#cGo').onclick = async () => {
  if (!accts.length) return;
  const id = $('#cAcct').value, r = await api.compose({ id, text: $('#cText').value, files });
  if (!r.ok) { $('#cErr').textContent = r.error; $('#cErr').hidden = false; return; }
  $('#composeDlg').close(); go(id);
};
$('#aboutBtn').onclick = async () => { await dash(); const i = await api.info(); $('#ver').textContent = 'v' + i.version; $('#aboutDlg').showModal(); };
$('#chk').onclick = () => api.checkUpdate();
$('#inst').onclick = () => api.install();
api.onUpdate(u => {
  const m = { checking: 'Checking for updates…', none: 'You are on the latest version.', available: `Version ${u.version} found. Downloading…`,
    downloading: `Downloading update: ${u.percent}%`, ready: `Version ${u.version} is ready to install.`, error: `Update check failed. ${u.message || ''}`, dev: 'Updates are checked in installed builds only.' };
  $('#upd').textContent = m[u.state] || ''; $('#inst').hidden = u.state !== 'ready';
});
api.onState(l => { accts = l; render(); });
api.onView(id => go(id));
api.list().then(l => { accts = l; render(); });
setInterval(tick, 1000);
