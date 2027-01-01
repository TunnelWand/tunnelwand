// The account session logic of src/lib/api/account.ts, run by Node with the
// Tauri bridge, the account server and sessionStorage replaced. `npm test`.
import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { beforeEach, test } from 'node:test';

const stub = (source) => ({ url: `data:text/javascript,${encodeURIComponent(source)}`, shortCircuit: true });
registerHooks({
  resolve(specifier, context, next) {
    if (specifier === '@tauri-apps/api/core') {
      return stub('export const invoke = (...a) => globalThis.testInvoke(...a);');
    }
    if (specifier === './config') return stub("export const BACKEND_URL = 'https://accounts.test';");
    return next(specifier, context);
  }
});

const { get } = await import('svelte/store');

const tick = () => new Promise((resolve) => setImmediate(resolve));

/** A promise settled from outside, for holding a request or the browser step. */
function gate() {
  let open;
  const promise = new Promise((resolve) => (open = resolve));
  return { promise, open };
}

const reply = (body, status = 200) => new Response(JSON.stringify(body), { status });
const session = (extra = {}) =>
  reply({ data: { token: 'access-1', refresh_token: 'refresh-1', user: { email: 'a@gmail.com' }, ...extra } });

let account, requests, invoked, server, browser;
let instance = 0;

beforeEach(async () => {
  const stored = new Map();
  globalThis.sessionStorage = {
    getItem: (k) => stored.get(k) ?? null,
    setItem: (k, v) => stored.set(k, String(v)),
    removeItem: (k) => stored.delete(k)
  };
  requests = [];
  invoked = [];
  server = {
    '/api/v1/auth/social/google/nonce': () => reply({ data: { client_id: 'client', nonce: 'nonce-1' } }),
    '/api/v1/auth/social/google': () => session(),
    '/api/v1/me/google': () => reply({ message: 'Google sign-in connected' }),
    '/api/v1/auth/logout': () => reply({})
  };
  browser = async () => ({ code: 'code', code_verifier: 'verifier', redirect_uri: 'http://127.0.0.1:1/callback' });
  globalThis.fetch = async (url, init) => {
    const path = new URL(url).pathname;
    requests.push({ path, body: JSON.parse(init.body ?? 'null'), headers: init.headers });
    return server[path]();
  };
  globalThis.testInvoke = async (command) => {
    invoked.push(command);
    if (command === 'google_authorize') return browser();
  };
  // A fresh copy, so that no attempt is left over from another test.
  account = await import(`../src/lib/api/account.ts?test=${++instance}`);
});

const sent = (path) => requests.filter((r) => r.path === path);
const signedIn = () => account.hasAccountSession();

test('a sign-in is kept and announced by itself, for whichever page is open', async () => {
  const answer = gate();
  browser = () => answer.promise;
  let changes = 0;
  account.accountChanges.subscribe((n) => (changes = n));

  const done = account.backendGoogleLogin();
  await tick();
  // What a page opened now sees.
  assert.deepEqual(get(account.googleFlow), { waiting: true, cancellable: true, error: '' });
  answer.open({ code: 'code', code_verifier: 'v', redirect_uri: 'r' });
  await done;

  assert.equal(signedIn(), true);
  assert.equal(changes, 1);
  // Signing in to an account never unlocks the desktop.
  assert.equal(sessionStorage.getItem('tw_authed'), null);
  assert.equal(sessionStorage.getItem('tw_account_notice'), null);
  assert.deepEqual(get(account.googleFlow), { waiting: false, cancellable: false, error: '' });
  assert.equal(sent('/api/v1/auth/social/google')[0].body.nonce, 'nonce-1');
});

test('the notice of a sign-in is kept until the session ends', async () => {
  server['/api/v1/auth/social/google'] = () => session({ notice: 'An earlier account was removed.' });
  await account.backendGoogleLogin();
  assert.equal(sessionStorage.getItem('tw_account_notice'), 'An earlier account was removed.');
  await account.logoutAccount();
  assert.equal(sessionStorage.getItem('tw_account_notice'), null);
});

test('cancelling while the nonce is asked for keeps the browser shut', async () => {
  const nonce = gate();
  const answer = server['/api/v1/auth/social/google/nonce'];
  server['/api/v1/auth/social/google/nonce'] = () => nonce.promise;
  const done = account.backendGoogleLogin();
  await tick();
  await account.cancelGoogleLogin();
  // Cancel does not wait for the request.
  await done;
  assert.equal(get(account.googleFlow).waiting, false);
  assert.match(get(account.googleFlow).error, /cancelled/);

  nonce.open(answer());
  await tick();
  assert.equal(invoked.includes('google_authorize'), false);
  assert.equal(signedIn(), false);
});

test('cancelling while the browser is open stops the wait', async () => {
  browser = () => new Promise(() => {});
  const done = account.backendGoogleLogin();
  await tick();
  await account.cancelGoogleLogin();
  await done;
  assert.equal(invoked.includes('cancel_google_authorize'), true);
  assert.equal(sent('/api/v1/auth/social/google').length, 0);
  assert.equal(signedIn(), false);
});

test('cancelling while the server signs in leaves this device signed out', async () => {
  const exchange = gate();
  server['/api/v1/auth/social/google'] = () => exchange.promise;
  const done = account.backendGoogleLogin();
  await tick();
  assert.equal(sent('/api/v1/auth/social/google').length, 1);
  await account.cancelGoogleLogin();
  await done;

  exchange.open(session());
  await tick();
  await tick();
  assert.equal(signedIn(), false);
  assert.deepEqual(sent('/api/v1/auth/logout')[0].body, { refresh_token: 'refresh-1' });
});

test('signing out during a sign-in does not let it sign back in', async () => {
  const answer = gate();
  browser = () => answer.promise;
  const done = account.backendGoogleLogin();
  await tick();
  await account.logoutAccount();
  answer.open({ code: 'code', code_verifier: 'v', redirect_uri: 'r' });
  await done;
  await tick();
  assert.equal(signedIn(), false);
  assert.equal(sent('/api/v1/auth/social/google').length, 0);
});

test('a newer attempt is the one reported', async () => {
  browser = () => new Promise(() => {});
  const first = account.backendGoogleLogin();
  await tick();
  const second = account.backendGoogleLogin();
  await first;
  assert.deepEqual(get(account.googleFlow), { waiting: true, cancellable: true, error: '' });
  await account.cancelGoogleLogin();
  await second;
});

test('connecting Google sends the password with the proof and cannot be cancelled once sent', async () => {
  sessionStorage.setItem('tw_account_token', 'access-0');
  const connect = gate();
  server['/api/v1/me/google'] = () => connect.promise;
  const done = account.connectGoogle('password-1');
  await tick();
  assert.equal(get(account.googleFlow).cancellable, false);
  const [request] = sent('/api/v1/me/google');
  assert.equal(request.body.password, 'password-1');
  assert.equal(request.body.code, 'code');
  assert.equal(request.body.nonce, 'nonce-1');
  assert.equal(request.headers.Authorization, 'Bearer access-0');

  connect.open(reply({ message: 'Google sign-in connected' }));
  await done;
  assert.match(sessionStorage.getItem('tw_account_notice'), /connected/);
});

test('a refusal to connect is shown', async () => {
  sessionStorage.setItem('tw_account_token', 'access-0');
  server['/api/v1/me/google'] = () => reply({ message: 'Incorrect password' }, 403);
  await account.connectGoogle('wrong');
  assert.equal(get(account.googleFlow).error, 'Incorrect password');
  assert.equal(sessionStorage.getItem('tw_account_notice'), null);
});
