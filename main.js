// ClaudeX by Anas Rizwan <anasrizz@proton.me>. Unofficial; not affiliated with Anthropic.
const { app, BrowserWindow, WebContentsView, ipcMain, Notification, shell, dialog, session } = require('electron');
const { autoUpdater } = require('electron-updater');
const path = require('path');
const fs = require('fs');
const crypto = require('crypto');

const RAIL = 96, POLL_MS = 15000;
const COLORS = ['#006A6A', '#6B4EFF', '#C2185B', '#2E7D32', '#0061A4', '#9C6B00'];
let win, active = null, store = { accounts: [] };
const views = new Map(), state = new Map(), lastClick = new Map(), reloaded = new Map();

const file = () => path.join(app.getPath('userData'), 'accounts.json');
const load = () => { try { store = JSON.parse(fs.readFileSync(file(), 'utf8')); } catch {} };
const save = () => fs.writeFileSync(file(), JSON.stringify(store, null, 2)); // no credentials: only names and flags
const send = (c, d) => win && !win.isDestroyed() && win.webContents.send(c, d);
const snapshot = () => store.accounts.map(a => ({ ...a, status: 'loading', ...state.get(a.id) }));
const push = () => send('state', snapshot());

const PROBE = `(() => {
  const t = document.body ? document.body.innerText : '';
  const working = !!document.querySelector('button[aria-label*="Stop" i]');
  const editor = !!document.querySelector('[contenteditable="true"]');
  const signedOut = !editor && /(log in|sign in|continue with (google|email))/i.test(t);
  const limited = /(usage limit|limit reached|reached your|out of (free )?messages)/i.test(t);
  const m = t.match(/(resets?|available again|try again)[^\\n]{0,60}/i);
  const hasContinue = [...document.querySelectorAll('button')].some(b => /^continue$/i.test(b.innerText.trim()));
  return { title: document.title.replace(/\\s*[-|]\\s*Claude\\s*$/i, ''), working, signedOut, limited, resetText: m ? m[0] : null, hasContinue };
})()`;
const CLICK_CONTINUE = `(() => { const b = [...document.querySelectorAll('button')].find(b => /^continue$/i.test(b.innerText.trim())); if (b) b.click(); return !!b; })()`;

function parseReset(t) {
  if (!t) return null;
  const now = Date.now();
  let m = t.match(/in\s+(?:(\d+)\s*(?:hr|hour|h)\w*)?\s*(?:(\d+)\s*(?:min|m)\w*)?/i);
  if (m && (m[1] || m[2])) return now + ((+m[1] || 0) * 60 + (+m[2] || 0)) * 60000;
  m = t.match(/(\d{1,2})(?::(\d{2}))?\s*(AM|PM)/i) || t.match(/(\d{1,2}):(\d{2})()/);
  if (!m) return null;
  let h = +m[1]; const p = (m[3] || '').toUpperCase();
  if (p === 'PM' && h < 12) h += 12; if (p === 'AM' && h === 12) h = 0;
  const d = new Date(); d.setHours(h, +(m[2] || 0), 0, 0);
  if (d.getTime() <= now) d.setDate(d.getDate() + 1);
  return d.getTime();
}

function notify(a, body) {
  if (!a.notify || !Notification.isSupported()) return;
  const n = new Notification({ title: a.name, body });
  n.on('click', () => { win.show(); showView(a.id); send('view', a.id); });
  n.show();
}

async function probe(a) {
  const v = views.get(a.id);
  if (!v || v.webContents.isLoading()) return;
  let r; try { r = await v.webContents.executeJavaScript(PROBE); } catch { return; }
  const prev = state.get(a.id) || {};
  const status = r.signedOut ? 'signed-out' : r.limited ? 'limited' : r.working ? 'working' : 'idle';
  const resetAt = status === 'limited' ? (parseReset(r.resetText) || prev.resetAt || null) : null;
  if (prev.status === 'limited' && status !== 'limited') notify(a, 'Limit reset. This account is ready to use.');
  if (prev.status === 'working' && status === 'idle') notify(a, 'Task finished.');
  if (status === 'limited' && resetAt && Date.now() > resetAt + 30000 && Date.now() - (reloaded.get(a.id) || 0) > 120000) {
    reloaded.set(a.id, Date.now()); v.webContents.reload(); // refresh the page once the reset time has passed
  }
  if (a.autoContinue && r.hasContinue && Date.now() - (lastClick.get(a.id) || 0) > 15000) {
    lastClick.set(a.id, Date.now());
    try { await v.webContents.executeJavaScript(CLICK_CONTINUE); } catch {}
  }
  state.set(a.id, { status, title: r.title, resetText: r.resetText, resetAt, checked: Date.now() });
  push();
}

function layout() {
  const [w, h] = win.getContentSize();
  views.forEach(v => v.setBounds({ x: RAIL, y: 0, width: Math.max(0, w - RAIL), height: h }));
}
function showView(id) {
  active = id;
  views.forEach((v, k) => v.setVisible(k === id));
  layout();
}
function mount(a) {
  const v = new WebContentsView({ webPreferences: { partition: `persist:acct-${a.id}`, contextIsolation: true, sandbox: true } });
  v.setVisible(false);
  win.contentView.addChildView(v);
  v.webContents.setWindowOpenHandler(({ url }) => {
    const ok = /(^|\.)(claude\.ai|anthropic\.com|google\.com|apple\.com|microsoft\.com|live\.com)$/.test(new URL(url).hostname);
    if (ok) return { action: 'allow' };
    shell.openExternal(url); return { action: 'deny' };
  });
  v.webContents.on('did-finish-load', () => setTimeout(() => probe(a), 3000));
  v.webContents.loadURL('https://claude.ai');
  views.set(a.id, v); layout();
}

function setupUpdater() {
  autoUpdater.autoDownload = true;
  const u = (s, x = {}) => send('update', { state: s, ...x });
  autoUpdater.on('checking-for-update', () => u('checking'));
  autoUpdater.on('update-available', i => u('available', { version: i.version }));
  autoUpdater.on('update-not-available', () => u('none'));
  autoUpdater.on('download-progress', p => u('downloading', { percent: Math.round(p.percent) }));
  autoUpdater.on('update-downloaded', i => u('ready', { version: i.version }));
  autoUpdater.on('error', e => u('error', { message: String(e && e.message || e).slice(0, 140) }));
  if (app.isPackaged) { autoUpdater.checkForUpdates().catch(() => {}); setInterval(() => autoUpdater.checkForUpdates().catch(() => {}), 4 * 3600e3); }
}

app.whenReady().then(() => {
  load();
  win = new BrowserWindow({ width: 1280, height: 820, minWidth: 900, minHeight: 600, title: 'ClaudeX', backgroundColor: '#0E1514',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true } });
  win.setMenuBarVisibility(false);
  win.loadFile('renderer/index.html');
  win.on('resize', layout);
  win.webContents.once('did-finish-load', () => { store.accounts.forEach(mount); push(); setupUpdater(); });
  setInterval(() => store.accounts.forEach(probe), POLL_MS);
});
app.on('window-all-closed', () => app.quit());

ipcMain.handle('list', () => snapshot());
ipcMain.handle('add', (_, name) => {
  const n = store.accounts.length;
  const a = { id: crypto.randomUUID().slice(0, 8), name: String(name || 'Account').trim().slice(0, 24) || 'Account',
    color: COLORS[n % COLORS.length], shape: n, autoContinue: false, notify: true };
  store.accounts.push(a); save(); mount(a); showView(a.id); push(); return a.id;
});
ipcMain.handle('remove', async (_, id) => {
  const v = views.get(id);
  if (v) { win.contentView.removeChildView(v); v.webContents.close(); views.delete(id); }
  await session.fromPartition(`persist:acct-${id}`).clearStorageData().catch(() => {});
  store.accounts = store.accounts.filter(a => a.id !== id); state.delete(id); save();
  if (active === id) showView(null); push();
});
ipcMain.handle('patch', (_, id, p) => {
  const a = store.accounts.find(x => x.id === id); if (!a) return;
  for (const k of ['name', 'autoContinue', 'notify']) if (k in p) a[k] = k === 'name' ? String(p[k]).slice(0, 24) : !!p[k];
  save(); push();
});
ipcMain.handle('show', (_, id) => showView(id));
ipcMain.handle('pick', async () => (await dialog.showOpenDialog(win, { properties: ['openFile', 'multiSelections'] })).filePaths);
ipcMain.handle('compose', async (_, { id, text, files }) => {
  const wc = views.get(id)?.webContents;
  if (!wc) return { ok: false, error: 'Account not loaded yet.' };
  try {
    if (files?.length) {
      const d = wc.debugger; if (!d.isAttached()) d.attach('1.3');
      try {
        const { root } = await d.sendCommand('DOM.getDocument', { depth: -1 });
        const { nodeId } = await d.sendCommand('DOM.querySelector', { nodeId: root.nodeId, selector: 'input[type=file]' });
        if (!nodeId) throw new Error('No upload field found. Open a chat in this account first.');
        await d.sendCommand('DOM.setFileInputFiles', { nodeId, files });
      } finally { d.detach(); }
    }
    if (text) {
      const ok = await wc.executeJavaScript(`(() => { const e = document.querySelector('[contenteditable="true"]'); if (!e) return false; e.focus(); document.execCommand('insertText', false, ${JSON.stringify(text)}); return true; })()`);
      if (!ok) throw new Error('No message box found. Open a chat in this account first.');
    }
    return { ok: true };
  } catch (e) { return { ok: false, error: e.message }; }
});
ipcMain.handle('info', () => ({ version: app.getVersion(), creator: 'Anas Rizwan', contact: 'anasrizz@proton.me', packaged: app.isPackaged }));
ipcMain.handle('update:check', () => { if (!app.isPackaged) return send('update', { state: 'dev' }); autoUpdater.checkForUpdates().catch(() => {}); });
ipcMain.handle('update:install', () => autoUpdater.quitAndInstall());
