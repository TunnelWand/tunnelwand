// The Pair page itself (src/routes/pair/+page.svelte) in headless Chrome with
// the Tauri bridge stubbed. Starts `vite dev` on a free port. Skipped when
// Chrome is not installed or SKIP_BROWSER_TESTS is set. `npm test`.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { after, before, test } from 'node:test';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const FP = '734b7d1d9fa09e7c9e0b6aedc7e029f78eac0220d302a0daf3ac02541fa7ba48';
const GROUPED = '734B 7D1D 9FA0 9E7C 9E0B 6AED C7E0 29F7 8EAC 0220 D302 A0DA F3AC 0254 1FA7 BA48';
// Too long and too technical for friendlyError, so the page gets no reason.
const RUST_ERROR = 'Failed to read /var/lib/tunnelwand/tls/key.pem: Is a directory (os error 21) while loading identity';

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function findChrome() {
  const names = [
    process.env.CHROME_BIN,
    'google-chrome-stable',
    'google-chrome',
    'chromium',
    'chromium-browser',
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
  ].filter(Boolean);
  for (const name of names) {
    const dirs = path.isAbsolute(name) ? [''] : (process.env.PATH ?? '').split(path.delimiter);
    for (const dir of dirs) {
      const p = path.join(dir, name);
      if (fs.existsSync(p)) return p;
    }
  }
  return null;
}

const chromePath = process.env.SKIP_BROWSER_TESTS ? null : findChrome();
const skip = chromePath ? false : 'Chrome not found or SKIP_BROWSER_TESTS set';

function freePort() {
  return new Promise((resolve, reject) => {
    const s = net.createServer();
    s.on('error', reject);
    s.listen(0, '127.0.0.1', () => {
      const { port } = s.address();
      s.close(() => resolve(port));
    });
  });
}

/** Resolves with the first match of `re` in the process output. */
function waitForOutput(child, stream, re, ms, what) {
  return new Promise((resolve, reject) => {
    let out = '';
    const timer = setTimeout(() => reject(new Error(`${what} did not start:\n${out}`)), ms);
    child[stream].on('data', (d) => {
      out += String(d).replace(/\x1b\[[0-9;]*m/g, '');
      const m = out.match(re);
      if (m) {
        clearTimeout(timer);
        resolve(m[1]);
      }
    });
    child.on('exit', (code) => reject(new Error(`${what} exited (${code}):\n${out}`)));
  });
}

// Replaces window.__TAURI_INTERNALS__ before the app loads. Date.now can be
// shifted to reach expiry; generate_pairing_qr answers by __H.mode.
const STUB = (devices) => `(() => {
  const realNow = Date.now.bind(Date);
  window.__shift = 0;
  Date.now = () => realNow() + window.__shift;
  const cbs = new Map(); const listeners = new Map(); let nextId = 1;
  const H = window.__H = {
    mode: 'ok', calls: 0, codes: 0, held: [], devices: ${JSON.stringify(devices)},
    status: { running: true, ip: '192.168.0.192', port: 38444, uptime_secs: 42 },
    listening: (event) => (listeners.get(event) || []).length > 0,
    emit(event, payload) { for (const l of listeners.get(event) || []) cbs.get(l.cb)?.({ event, id: l.id, payload }); },
    release() { const held = H.held; H.held = []; held.forEach((f) => f()); }
  };
  const reply = () => {
    const code = 'TEST-' + String(++H.codes).padStart(4, '0');
    const svg = '<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><text x="2" y="34" font-size="10">' + code + '</text></svg>';
    return { qr_base64: 'data:image/svg+xml,' + encodeURIComponent(svg), pairing_code: code,
      server_url: H.status.ip + ':' + H.status.port, scheme: 'https', cert_sha256: '${FP}' };
  };
  async function invoke(cmd, args) {
    switch (cmd) {
      case 'generate_pairing_qr':
        H.calls++;
        await new Promise((r) => setTimeout(r, 20));
        if (H.mode === 'fail') throw ${JSON.stringify(RUST_ERROR)};
        if (H.mode === 'hold') return new Promise((resolve) => H.held.push(() => resolve(reply())));
        return reply();
      case 'get_server_status': return { ...H.status };
      case 'start_server': if (H.failStart) throw 'Port 38444 is already in use'; H.status.running = true; return H.status.port;
      case 'list_paired_devices': return H.devices;
      case 'wait_for_db_ready': return null;
      case 'cancel_pairing_codes': H.cancels = (H.cancels || 0) + 1; return null;
      case 'get_settings': return { server_name: 'Test', server_port: 38444, video_folders: [], auto_start_server: false,
        access_token_expiry_hours: 24, totp_enabled: false, dark_mode: true };
      case 'has_desktop_password': return false;
      case 'get_desktop_profile_name': return null;
      case 'list_watch_sessions': return [];
      case 'plugin:event|listen': {
        const id = nextId++;
        listeners.set(args.event, [...(listeners.get(args.event) || []), { id, cb: args.handler }]);
        return id;
      }
      case 'plugin:event|unlisten': return null;
      case 'plugin:window|show': return null;
      default: throw 'not stubbed: ' + cmd;
    }
  }
  window.__TAURI_INTERNALS__ = {
    metadata: { currentWindow: { label: 'main' }, currentWebview: { label: 'main', windowLabel: 'main' } },
    plugins: { path: { sep: '/', delimiter: ':' } },
    invoke,
    transformCallback(cb, once) { const id = nextId++; cbs.set(id, (d) => { if (once) cbs.delete(id); return cb && cb(d); }); return id; },
    unregisterCallback(id) { cbs.delete(id); },
    convertFileSrc: (p) => 'asset://localhost/' + encodeURIComponent(p)
  };
  window.__TAURI_EVENT_PLUGIN_INTERNALS__ = { unregisterListener() {} };
  try { sessionStorage.setItem('tw_authed', '1'); } catch {}
})();`;

// Reads the parts of the page the tests look at.
const STATE = `(() => {
  const q = (s) => document.querySelector(s);
  const text = (e) => (e ? e.textContent.replace(/\\s+/g, ' ').trim() : null);
  const code = q('[data-testid=pairing-code]');
  const regen = q('[data-testid=new-code]');
  return {
    calls: __H.calls,
    code: text(code),
    struck: code ? code.className.includes('line-through') : null,
    fp: text(q('[data-testid=cert-fingerprint]')),
    expiry: text(q('[data-testid=pairing-expiry]')),
    error: text(q('[data-testid=pairing-error]')),
    loadingCover: !!q('[data-testid=qr-loading]'),
    spentCover: text(q('[data-testid=qr-spent]')),
    notice: text(q('p[role=status]')),
    regenDisabled: regen ? regen.disabled : null,
    stopped: !!q('[data-testid=sharing-off]'),
    subscribed: __H.listening('devices-changed') && __H.listening('server-status-changed')
  };
})()`;

let vite, chrome, userDir, cdp, base;

async function connect(wsUrl) {
  const ws = new WebSocket(wsUrl);
  await new Promise((resolve, reject) => {
    ws.onopen = resolve;
    ws.onerror = reject;
  });
  let n = 0;
  const waiting = new Map();
  const handlers = new Set();
  ws.onmessage = (m) => {
    const d = JSON.parse(m.data);
    if (d.id) {
      const w = waiting.get(d.id);
      waiting.delete(d.id);
      d.error ? w.reject(new Error(JSON.stringify(d.error))) : w.resolve(d.result);
    } else {
      handlers.forEach((h) => h(d));
    }
  };
  // A closed connection fails every open request instead of leaving it hanging.
  ws.onclose = () => {
    for (const w of waiting.values()) w.reject(new Error('DevTools connection closed'));
    waiting.clear();
  };
  const send = (method, params = {}, sessionId) =>
    new Promise((resolve, reject) => {
      if (ws.readyState !== WebSocket.OPEN) return reject(new Error('DevTools connection closed'));
      const id = ++n;
      waiting.set(id, { resolve, reject });
      ws.send(JSON.stringify({ id, method, params, sessionId }));
    });
  return { send, handlers, close: () => ws.close() };
}

// With phones paired the page lists them, so tests of the code open the add view.
async function openPair({ devices = [], mode = 'ok', url = devices.length ? '/pair?add' : '/pair' } = {}) {
  const { send, handlers } = cdp;
  const { browserContextId } = await send('Target.createBrowserContext');
  await send('Browser.grantPermissions', {
    origin: new URL(base).origin,
    permissions: ['clipboardReadWrite', 'clipboardSanitizedWrite'],
    browserContextId
  });
  const { targetId } = await send('Target.createTarget', { url: 'about:blank', browserContextId });
  const { sessionId } = await send('Target.attachToTarget', { targetId, flatten: true });
  const S = (method, params) => send(method, params, sessionId);
  const exceptions = [];
  const onEvent = (d) => {
    if (d.sessionId === sessionId && d.method === 'Runtime.exceptionThrown') {
      exceptions.push(d.params.exceptionDetails.exception?.description ?? d.params.exceptionDetails.text);
    }
  };
  handlers.add(onEvent);
  await S('Page.enable');
  await S('Runtime.enable');
  await S('Emulation.setFocusEmulationEnabled', { enabled: true });
  await S('Emulation.setDeviceMetricsOverride', { width: 1280, height: 900, deviceScaleFactor: 1, mobile: false });
  await S('Page.addScriptToEvaluateOnNewDocument', { source: STUB(devices) + `\n__H.mode = ${JSON.stringify(mode)};` });
  await S('Page.navigate', { url: `${base}${url}` });

  const ev = async (expression) => {
    const r = await S('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? r.exceptionDetails.text);
    return r.result.value;
  };
  const state = () => ev(STATE);
  const until = async (check, what, ms = 10_000) => {
    const end = Date.now() + ms;
    let s;
    while (Date.now() < end) {
      s = await state().catch(() => null);
      if (s && check(s)) return s;
      await sleep(50);
    }
    assert.fail(`timed out waiting for ${what}: ${JSON.stringify(s)}`);
  };
  const click = async (selector) => {
    const [x, y] = await ev(`(() => { const e = document.querySelector(${JSON.stringify(selector)});
      e.scrollIntoView({ block: 'center' }); const r = e.getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]; })()`);
    for (const type of ['mouseMoved', 'mousePressed', 'mouseReleased']) {
      await S('Input.dispatchMouseEvent', { type, x, y, button: 'left', clickCount: 1 });
    }
  };
  const regenerate = () => ev(`document.querySelector('[data-testid=new-code]').click()`);
  const emitDevices = (list) => ev(`__H.emit('devices-changed', { devices: ${JSON.stringify(list)} })`);
  const close = async () => {
    handlers.delete(onEvent);
    await send('Target.closeTarget', { targetId });
    await send('Target.disposeBrowserContext', { browserContextId }).catch(() => {});
  };
  // Events are only heard once the page has subscribed.
  await until((s) => s.subscribed, 'the page to subscribe to events', 30_000);
  return { ev, state, until, click, regenerate, emitDevices, exceptions, close };
}

const shown = (s) => /^TEST-\d{4}$/.test(s.code ?? '') && s.fp === GROUPED;
const now = new Date().toISOString().replace('T', ' ').slice(0, 19);
const device = (n, extra = {}) => ({
  id: n, device_id: `dev-${n}`, device_name: `Phone ${n}`, ip_address: `192.168.0.1${n}`, manufacturer: 'Google',
  model: 'Pixel', android_version: '15', sdk_int: 35, paired_at: now, last_seen_at: now, is_revoked: false, ...extra
});

before(async () => {
  if (skip) return;
  const port = await freePort();
  vite = spawn(process.execPath, [path.join(ROOT, 'node_modules/vite/bin/vite.js'), 'dev', '--port', String(port), '--strictPort'], {
    cwd: ROOT,
    stdio: ['ignore', 'pipe', 'pipe']
  });
  vite.stderr.resume();
  base = (await waitForOutput(vite, 'stdout', /Local:\s+(http:\/\/\S+?)\/?\s/, 60_000, 'vite dev')).replace(/\/$/, '');

  userDir = fs.mkdtempSync(path.join(os.tmpdir(), 'tw-pair-page-'));
  chrome = spawn(chromePath, [
    '--headless=new', '--remote-debugging-port=0', `--user-data-dir=${userDir}`, '--no-first-run',
    '--no-default-browser-check', '--disable-background-networking', '--disable-sync', 'about:blank'
  ], { stdio: ['ignore', 'ignore', 'pipe'] });
  cdp = await connect(await waitForOutput(chrome, 'stderr', /DevTools listening on (ws:\S+)/, 30_000, 'Chrome'));

  // The first visit compiles the page and may reload once; get that out of the way.
  const warm = await openPair();
  await warm.until(shown, 'a first code', 60_000);
  await sleep(1_000);
  await warm.close();
});

// Should the run be cut short, leave no browser or dev server behind.
process.on('exit', () => {
  chrome?.kill();
  vite?.kill();
});

const exited = (child) =>
  child && child.exitCode === null && child.signalCode === null
    ? Promise.race([new Promise((r) => child.once('exit', r)), sleep(5_000)])
    : Promise.resolve();

after(async () => {
  const chromeGone = exited(chrome);
  await Promise.race([cdp?.send('Browser.close').catch(() => {}), sleep(5_000)]);
  cdp?.close();
  // Chrome writes to its profile until it exits, so remove the folder after.
  await chromeGone;
  chrome?.kill('SIGKILL');
  vite?.kill();
  await exited(vite);
  vite?.kill('SIGKILL');
  if (userDir) fs.rmSync(userDir, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 });
});

test('a failing generate_pairing_qr shows the error once, keeps Regenerate enabled and does not loop', { skip }, async () => {
  const page = await openPair({ mode: 'fail' });
  await page.until((s) => s.error, 'the error');
  await sleep(3_000);
  const s = await page.state();
  assert.equal(s.calls, 1, 'one request in 3 s, not a retry loop');
  assert.match(s.error, /^Couldn't create a pairing code\. Trying again in 0:0\d\.$/, 'no repeated sentence');
  assert.equal(s.regenDisabled, false);
  assert.equal(s.loadingCover, false, 'no endless spinner');

  await page.ev('__H.mode = "ok"');
  await page.regenerate();
  const ok = await page.until(shown, 'a code after Regenerate');
  assert.equal(ok.calls, 2);
  assert.equal(ok.error, null);
  assert.deepEqual(page.exceptions, []);
  await page.close();
});

test('the code shows a countdown and the grouped fingerprint, which Copy copies', { skip }, async () => {
  const page = await openPair();
  const s = await page.until(shown, 'a code');
  assert.match(s.expiry, /^Code expires in (5:00|4:5\d), then a new one appears$/);
  const help = await page.ev(`document.querySelector('[data-testid=manual-pair-help]').textContent`);
  assert.match(help, /server address/);
  assert.match(help, /pairing code/);
  assert.match(help, /certificate fingerprint/);

  const label = `document.querySelector('[data-testid=copy-fingerprint]').textContent.trim()`;
  await page.click('[data-testid=type-instead]');
  await page.click('[data-testid=copy-fingerprint]');
  const end = Date.now() + 3_000;
  while ((await page.ev(label)) !== 'Copied' && Date.now() < end) await sleep(50);
  assert.equal(await page.ev(label), 'Copied');
  assert.equal(await page.ev('navigator.clipboard.readText()'), GROUPED);

  // A refused clipboard selects the fingerprint instead.
  await page.ev(`navigator.clipboard.writeText = () => Promise.reject(new Error('denied')); getSelection().removeAllRanges()`);
  await page.click('[data-testid=copy-fingerprint]');
  await sleep(300);
  const alert = await page.ev(`[...document.querySelectorAll('[role=alert]')].map((e) => e.textContent).join(' ')`);
  assert.match(alert, /Couldn't copy/);
  assert.equal((await page.ev('getSelection().toString()')).replace(/\s/g, '').toLowerCase(), FP);
  assert.deepEqual(page.exceptions, []);
  await page.close();
});

test('an expired code is replaced by itself', { skip }, async () => {
  const page = await openPair();
  const first = await page.until(shown, 'a code');
  await page.ev('window.__shift = 300_500');
  const next = await page.until((s) => shown(s) && s.code !== first.code, 'a new code', 5_000);
  assert.equal(next.calls, 2);
  assert.match(next.expiry, /^Code expires in (5:00|4:5\d)/);
  assert.equal(next.spentCover, null);
  await page.close();
});

test('a code that expires while a retry runs is covered and struck through at once', { skip }, async () => {
  const page = await openPair();
  const first = await page.until(shown, 'a code');
  await page.ev('window.__shift = 290_000; __H.mode = "fail"');
  await page.regenerate();
  const failed = await page.until((s) => s.error && s.calls === 2, 'Regenerate to fail');
  assert.equal(failed.code, first.code, 'the still-valid code stays');
  assert.equal(failed.struck, false);

  // The planned retry starts and hangs; then the code expires under it.
  await page.ev('__H.mode = "hold"; window.__shift += 5_500');
  await page.until((s) => s.calls === 3, 'the retry to start');
  await page.ev('window.__shift += 5_000');
  const expired = await page.until((s) => s.loadingCover, 'the QR to be covered', 3_000);
  assert.equal(expired.struck, true);
  assert.equal(expired.expiry, 'Getting a new code…');
  assert.equal(expired.calls, 3);

  await page.ev('__H.release()');
  const next = await page.until((s) => shown(s) && !s.struck && !s.loadingCover, 'the new code');
  assert.notEqual(next.code, first.code);
  assert.equal(next.error, null);
  await page.close();
});

test('a pairing replaces the code, and only says so when the new code arrived', { skip }, async () => {
  const page = await openPair({ devices: [device(1)] });
  const first = await page.until(shown, 'a code');

  await page.emitDevices([device(1), device(2)]);
  const paired = await page.until((s) => /A new device paired/.test(s.notice ?? '') && s.code !== first.code, 'the notice');
  assert.equal(paired.calls, 2);

  // Android keeps its device id across reinstalls, so a re-pair changes no id.
  await page.emitDevices([device(1, { ip_address: '192.168.0.99' }), device(2)]);
  const again = await page.until((s) => /A device paired again/.test(s.notice ?? '') && s.code !== paired.code, 'the re-pair notice');
  assert.equal(again.calls, 3);

  await page.emitDevices([device(1, { device_name: 'Kitchen' }), device(2)]);
  await page.emitDevices([device(1, { device_name: 'Kitchen' }), device(2, { is_revoked: true })]);
  await sleep(600);
  assert.equal((await page.state()).calls, 3, 'a rename or a revoke keeps the code');
  await page.close();

  const failing = await openPair({ devices: [device(1)] });
  await failing.until(shown, 'a code');
  await failing.ev('__H.mode = "fail"');
  await failing.emitDevices([device(1), device(2)]);
  const s = await failing.until((x) => x.error && x.calls === 2, 'the error');
  assert.equal(s.notice, null, 'no "refreshed" notice after a failed refresh');
  assert.equal(s.spentCover, 'This code was just used');
  assert.equal(s.struck, true);
  assert.equal(s.regenDisabled, false);
  await failing.close();
});

test('a stopped server clears the code and a restarted one gets a fresh code', { skip }, async () => {
  const page = await openPair();
  const first = await page.until(shown, 'a code');
  await page.ev(`__H.status.running = false; __H.emit('server-status-changed', {})`);
  await page.until((s) => s.stopped && s.code === null, 'the stopped banner');
  await page.ev(`__H.status = { ...__H.status, running: true, ip: '192.168.0.200' }; __H.emit('server-status-changed', {})`);
  const next = await page.until(shown, 'a fresh code');
  assert.notEqual(next.code, first.code);
  assert.equal(next.calls, 2);
  assert.equal(await page.ev(`document.querySelector('[data-testid=server-address]').textContent`), '192.168.0.200:38444');
  await page.close();
});

test('the phone list makes no code; Add a phone makes one and Close cancels it', { skip }, async () => {
  const page = await openPair({ devices: [device(1)], url: '/pair' });
  await sleep(1_000);
  assert.equal((await page.state()).calls, 0, 'no code while only the list is shown');
  await page.click('[data-testid=add-phone]');
  await page.until(shown, 'a code in the add view');
  await page.click('[data-testid=close-add]');
  const s = await page.until((x) => x.code === null, 'the add view to close');
  await page.ev('window.__shift = 600_000');
  await sleep(1_500);
  assert.equal((await page.state()).calls, s.calls, 'no new code after Close');
  assert.equal(await page.ev('__H.cancels > 0'), true);
  assert.deepEqual(page.exceptions, []);
  await page.close();
});

test('when sharing cannot start, the reason shows inside the Add a phone view', { skip }, async () => {
  const page = await openPair();
  try {
    await page.until(shown, 'a code');
    await page.ev(`__H.failStart = true; __H.status.running = false; __H.emit('server-status-changed', {})`);
    await page.until((s) => s.stopped, 'the stopped view');
    await page.ev(`[...document.querySelectorAll('[data-testid=add-view] button')].find((b) => b.textContent.trim() === 'Start sharing').click()`);
    let visible;
    for (let i = 0; i < 100 && !visible; i++) {
      // The element on top at the message's own position must be the message.
      visible = await page.ev(`(() => { const e = document.querySelector('[data-testid=add-view] [data-testid=start-error]');
        if (!e) return false; e.scrollIntoView({ block: 'center' }); const r = e.getBoundingClientRect();
        return e.contains(document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2)); })()`);
      if (!visible) await sleep(50);
    }
    assert.ok(visible, 'the start error is on screen');
    assert.deepEqual(page.exceptions, []);
  } finally {
    await page.close();
  }
});
