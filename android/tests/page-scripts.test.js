// Runs the page scripts that ship inside Hub.kt against mock Claude pages. Run: npm install && node page-scripts.test.js
const { JSDOM } = require('jsdom'); const fs = require('fs'); const path = require('path');
const src = fs.readFileSync(path.join(__dirname, '../app/src/main/java/com/anasrizwan/claudex/Hub.kt'), 'utf8');
const js = {};
for (const m of src.matchAll(/private (?:val|fun) (\w+)\(?\)?(?::\s*String)?\s*=\s*"""([\s\S]*?)"""/g)) js[m[1]] = m[2].split("${'$'}").join('$').split('$accent').join('#C15F3C');
for (const n of ['STATUS_JS', 'USAGE_JS', 'SEND_JS', 'DRAFT_JS', 'CLICK_CONTINUE_JS']) if (!js[n]) throw new Error('missing script ' + n);
function dom(html, { url = 'https://claude.ai/chat/abc', cookie = 'lastActiveOrg=org1' } = {}) {
  const w = new JSDOM('<!doctype html><html><body>' + html + '</body></html>', { url, runScripts: 'outside-only', pretendToBeVisual: true }).window;
  const block = new Set(['DIV', 'P', 'LI', 'H1', 'H2', 'H3', 'FIELDSET', 'MAIN', 'SECTION', 'BUTTON', 'FORM', 'PRE', 'HEADER']);
  const it = n => { let s = ''; n.childNodes.forEach(c => { if (c.nodeType === 3) s += c.textContent; else if (c.nodeType === 1) { const b = block.has(c.tagName); s += (b ? '\n' : '') + it(c) + (b ? '\n' : ''); } }); return s; };
  Object.defineProperty(w.HTMLElement.prototype, 'innerText', { get() { return it(this).replace(/\n+/g, '\n').trim(); } });
  w.document.elementFromPoint = () => w.document.querySelector('main') || w.document.body;
  w.document.cookie = cookie; w.fetch = () => Promise.resolve({ status: 200, json: () => Promise.resolve({ five_hour: null }) });
  return w;
}
const status = w => JSON.parse(w.eval(js.STATUS_JS));
const composer = '<fieldset><div contenteditable="true" role="textbox"><p><br></p></div><button aria-label="Send message" disabled>x</button></fieldset>';
const filler = 'Here is the answer you asked for, with a long explanation so the page has enough text to count as loaded. '.repeat(3);
const chat = (assistant = '', extra = '') => '<main><div data-testid="user-message">hello</div><div class="font-claude-response standard-markdown"><p>' + filler + assistant + '</p></div>' + extra + composer + '</main>';
let failed = 0; const ok = (name, cond) => { console.log((cond ? 'PASS ' : 'FAIL ') + name); if (!cond) failed++; };

let s = status(dom(chat())); ok('idle chat: not working, no limit, loaded', !s.working && !s.limit && s.ok && !s.err && !s.login);
s = status(dom(chat('', '<button aria-label="Stop response">s</button>'))); ok('stop button means working', s.working);
s = status(dom('<main><div data-is-streaming="true"><p>hi</p></div>' + composer + '</main>')); ok('streaming marker means working', s.working);
s = status(dom(chat('', '<div class="banner">You\'ve hit your usage limit · resets 6:30 PM</div>'))); ok('real limit banner is detected', /usage limit/.test(s.limit) && /6:30/.test(s.limit));
s = status(dom(chat('', '<div>Claude usage limit reached. Your limit will reset at 5:00 PM</div>'))); ok('limit banner variant is detected', /reset at 5:00/.test(s.limit));
s = status(dom(chat('When you hit your usage limit a "limit reached" notice appears. It resets at 5 PM.'))); ok('reply that mentions limits is NOT a limit', !s.limit);
s = status(dom('<main><div data-testid="user-message">my usage limit reached again, resets 5pm</div>' + composer + '</main>')); ok('your own message mentioning limits is NOT a limit', !s.limit);
s = status(dom(chat('<pre><code>if (limit reached) { usage limit }</code></pre>'))); ok('code block mentioning limits is NOT a limit', !s.limit);
s = status(dom('<main><h1>Sign in</h1></main>', { url: 'https://claude.ai/login' })); ok('login page', s.login && !s.ok);
s = status(dom('<body>Web page not available</body>')); ok('error page is flagged', s.err);
s = status(dom(chat('', '<button>Continue</button>'))); ok('continue button found', s.cont);
s = status(dom(chat())); ok('counts your messages and reports the chat path', s.um === 1 && s.chat === '/chat/abc');
s = status(dom('<main>' + composer + '</main>', { url: 'https://claude.ai/new' })); ok('new chat: zero messages, /new path', s.um === 0 && s.chat === '/new');
let w = dom(chat()); ok('draft: empty box -> 0', w.eval(js.DRAFT_JS) === '0');
w.document.querySelector('[contenteditable]').textContent = 'typing'; ok('draft: typed text -> 1', w.eval(js.DRAFT_JS) === '1');
ok('draft: no box -> -1', dom('<main></main>').eval(js.DRAFT_JS) === '-1');
w = dom(chat()); let clicks = 0; const b = w.document.querySelector('button[aria-label="Send message"]'); b.disabled = false; b.addEventListener('click', () => clicks++); w.eval(js.SEND_JS); ok('send button is clicked', clicks === 1);
w = dom(chat('', '<button>Continue</button>')); let c2 = 0; w.document.querySelectorAll('button').forEach(x => { if (x.textContent === 'Continue') x.addEventListener('click', () => c2++); }); w.eval(js.CLICK_CONTINUE_JS); ok('continue is clicked', c2 === 1);
const u = JSON.parse(dom('<main><div>Current session</div><div>Resets in 3 hr 12 min</div><div>45% used</div><div>Weekly limits</div><div>All models</div><div>23% used</div></main>').eval(js.USAGE_JS));
ok('usage screen: session and weekly percent', u.s && u.s.p === 45 && u.w && u.w.p === 23);
if (failed) { console.error(failed + ' test(s) failed'); process.exit(1); } console.log('all page-script tests passed');
