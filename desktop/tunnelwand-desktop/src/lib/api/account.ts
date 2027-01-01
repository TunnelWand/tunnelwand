import { invoke } from '@tauri-apps/api/core';
import { writable } from 'svelte/store';
import { BACKEND_URL } from './config';

// The cloud account session. Access tokens are short lived, so the refresh
// token is kept beside the access token and exchanged when the latter expires.
// The server rotates it on every use and revokes the session if an old one is
// presented again, which is why refreshes are never run in parallel.

const TOKEN_KEY = 'tw_account_token';
const REFRESH_KEY = 'tw_refresh_token';
const EMAIL_KEY = 'tw_email';
const NOTICE_KEY = 'tw_account_notice';
const CANCELLED = 'Google sign-in was cancelled.';

export interface AccountSession {
  token: string;
  refreshToken: string;
  email: string;
  /** What signing in did to an account that already had the address. */
  notice?: string;
}

/**
 * Counts the sign-ins and connections made, so that an open page also follows
 * one that it did not start itself.
 */
export const accountChanges = writable(0);

/**
 * The Google sign-in or connection under way, whichever page started it. It is
 * kept here so that it outlives the page.
 */
export const googleFlow = writable({ waiting: false, cancellable: false, error: '' });

export function saveAccountSession(session: AccountSession): void {
  sessionStorage.setItem(TOKEN_KEY, session.token);
  sessionStorage.setItem(REFRESH_KEY, session.refreshToken);
  sessionStorage.setItem(EMAIL_KEY, session.email);
  if (session.notice) sessionStorage.setItem(NOTICE_KEY, session.notice);
}

function accountChanged(): void {
  accountChanges.update((n) => n + 1);
}

/** Stores the session of a new sign-in. */
function startAccountSession(session: AccountSession): void {
  forgetAccountSession();
  saveAccountSession(session);
  accountChanged();
}

export function hasAccountSession(): boolean {
  return sessionStorage.getItem(TOKEN_KEY) !== null;
}

/** Forgets the session on this device without telling the server. */
export function forgetAccountSession(): void {
  sessionStorage.removeItem(TOKEN_KEY);
  sessionStorage.removeItem(REFRESH_KEY);
  sessionStorage.removeItem(EMAIL_KEY);
  sessionStorage.removeItem(NOTICE_KEY);
}

function toSession(data: {
  token: string;
  refresh_token: string;
  user: { email: string };
  notice?: string;
}): AccountSession {
  return { token: data.token, refreshToken: data.refresh_token, email: data.user.email, notice: data.notice };
}

/** Posts to the account server while signed out and returns its answer. */
async function post(path: string, body: object, action: string, signal?: AbortSignal) {
  if (!BACKEND_URL) throw new Error('Backend URL not configured (VITE_BACKEND_URL)');
  let res: Response;
  try {
    res = await fetch(`${BACKEND_URL}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      signal,
    });
  } catch {
    throw new Error(
      "Can't reach the TunnelWand account server. Check your internet and try again."
    );
  }
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(json.message ?? `${action} failed (${res.status})`);
  return json;
}

async function authenticate(
  path: string,
  body: object,
  action: string,
  signal?: AbortSignal
): Promise<AccountSession> {
  return toSession((await post(path, body, action, signal)).data);
}

/**
 * Asks for a password reset link by email. The server answers the same whether
 * or not an account has the address; the returned message says so.
 */
export async function requestPasswordReset(email: string): Promise<string> {
  return (await post('/api/v1/auth/forgot-password', { email }, 'Password reset')).message;
}

export async function backendLogin(email: string, password: string): Promise<void> {
  startAccountSession(
    await authenticate('/api/v1/auth/login', { email, password, platform: 'desktop' }, 'Login')
  );
}

export async function backendSignup(email: string, username: string, password: string): Promise<void> {
  startAccountSession(
    await authenticate('/api/v1/auth/signup', { email, username, password, platform: 'desktop' }, 'Sign-up')
  );
}

let attempt: AbortController | null = null;

/**
 * Runs one Google flow at a time and reports it in `googleFlow`. Cancelling does
 * not wait for a request that is under way: `discard` undoes what it still
 * brings. Never rejects.
 */
async function runGoogleFlow<T>(
  flow: (signal: AbortSignal) => Promise<T>,
  keep: (result: T) => void,
  discard: (result: T) => void = () => {}
): Promise<void> {
  attempt?.abort();
  const current = new AbortController();
  attempt = current;
  googleFlow.set({ waiting: true, cancellable: true, error: '' });
  const cancelled = new Promise<never>((_, reject) =>
    current.signal.addEventListener('abort', () => reject(new Error(CANCELLED)))
  );
  const result = flow(current.signal);
  result.then(
    (value) => current.signal.aborted && discard(value),
    () => {}
  );
  let error = '';
  try {
    keep(await Promise.race([result, cancelled]));
  } catch (e) {
    error = e instanceof Error ? e.message : String(e);
  }
  // A newer flow reports for itself.
  if (attempt !== current) return;
  attempt = null;
  googleFlow.set({ waiting: false, cancellable: false, error });
}

/**
 * Signs in with Google in the system browser. The account server supplies the
 * client ID and nonce; this app only carries the answer from the browser to the
 * server (see `src-tauri/src/features/auth/google.rs`).
 */
async function authorizeWithGoogle(signal: AbortSignal) {
  const { data: challenge } = await post(
    '/api/v1/auth/social/google/nonce',
    { platform: 'desktop' },
    'Google sign-in',
    AbortSignal.timeout(15_000)
  );
  // Cancelled while asking: the browser must not open now.
  if (signal.aborted) throw new Error(CANCELLED);
  const authorization = await invoke<{ code: string; code_verifier: string; redirect_uri: string }>(
    'google_authorize',
    { clientId: challenge.client_id, nonce: challenge.nonce }
  );
  if (signal.aborted) throw new Error(CANCELLED);
  return { ...authorization, nonce: challenge.nonce as string };
}

/**
 * Signs in to the TunnelWand account with Google. The server redeems the code
 * and checks the ID token; the session that comes back is the same kind as a
 * password login's.
 */
export function backendGoogleLogin(): Promise<void> {
  return runGoogleFlow(
    async (signal) => {
      const proof = await authorizeWithGoogle(signal);
      return authenticate(
        '/api/v1/auth/social/google',
        { ...proof, platform: 'desktop' },
        'Google sign-in',
        AbortSignal.timeout(30_000)
      );
    },
    startAccountSession,
    // The server signed this device in after the person cancelled.
    (session) => void endSession(session.refreshToken)
  );
}

/** Connects Google sign-in to the signed-in account. */
export function connectGoogle(password: string): Promise<void> {
  return runGoogleFlow(
    async (signal) => {
      const proof = await authorizeWithGoogle(signal);
      // The server connects as soon as it has this, so it is too late to cancel.
      googleFlow.update((flow) => ({ ...flow, cancellable: false }));
      const res = await accountFetch('/api/v1/me/google', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ ...proof, password }),
        signal: AbortSignal.timeout(30_000),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json.message ?? `Connecting Google failed (${res.status})`);
    },
    () => {
      sessionStorage.setItem(NOTICE_KEY, 'Google sign-in is now connected to this account.');
      accountChanged();
    }
  );
}

/** Stops the Google flow under way, if there is one. */
export async function cancelGoogleLogin(): Promise<void> {
  attempt?.abort();
  await invoke('cancel_google_authorize');
}

export function clearGoogleError(): void {
  googleFlow.update((flow) => ({ ...flow, error: '' }));
}

let refreshing: Promise<boolean> | null = null;

function refreshAccountSession(): Promise<boolean> {
  refreshing ??= (async () => {
    const refreshToken = sessionStorage.getItem(REFRESH_KEY);
    if (!refreshToken) {
      forgetAccountSession();
      return false;
    }
    try {
      const res = await fetch(`${BACKEND_URL}/api/v1/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refresh_token: refreshToken }),
        // Not the caller's signal: giving up after the server has rotated the
        // token would lose the new one.
        signal: AbortSignal.timeout(10_000),
      });
      // Signed out, or in again, while the request was in flight.
      if (sessionStorage.getItem(REFRESH_KEY) !== refreshToken) return false;
      // Only a 401 ends the session. A rate limit or server error does not.
      if (res.status === 401) forgetAccountSession();
      if (!res.ok) return false;
      const { data } = await res.json();
      saveAccountSession(toSession(data));
      return true;
    } catch {
      return false;
    }
  })().finally(() => {
    refreshing = null;
  });
  return refreshing;
}

/** Calls the account backend as the signed-in user, refreshing once on 401. */
export async function accountFetch(path: string, init: RequestInit = {}): Promise<Response> {
  const send = () =>
    fetch(`${BACKEND_URL}${path}`, {
      ...init,
      headers: { ...init.headers, Authorization: `Bearer ${sessionStorage.getItem(TOKEN_KEY)}` },
    });
  const res = await send();
  if (res.status === 401 && (await refreshAccountSession())) return send();
  return res;
}

/** Ends the session on the server and on this device. */
export async function logoutAccount(): Promise<void> {
  // A sign-in still under way must not sign this device back in.
  if (attempt) void cancelGoogleLogin().catch(() => {});
  const refreshToken = sessionStorage.getItem(REFRESH_KEY);
  forgetAccountSession();
  if (refreshToken) await endSession(refreshToken);
}

async function endSession(refreshToken: string): Promise<void> {
  if (!BACKEND_URL) return;
  try {
    await fetch(`${BACKEND_URL}/api/v1/auth/logout`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refresh_token: refreshToken }),
      signal: AbortSignal.timeout(3_000),
    });
  } catch {
    // Unreachable backend: the session expires on its own.
  }
}
