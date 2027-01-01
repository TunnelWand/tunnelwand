// Pairing-code lifetime, refresh and retry logic for the Pair page.
// Plain TypeScript with no Svelte or Tauri imports, so `npm test` runs it in Node.

import type { PairingInfo } from '$lib/api/auth';

/** Matches PAIRING_CODE_TTL_SECONDS in src-tauri/src/features/auth/domain.rs. */
export const PAIRING_CODE_TTL_MS = 300_000;

/** Waits between automatic retries after a failure; the last one repeats. */
export const RETRY_DELAYS_MS = [5_000, 10_000, 20_000, 30_000, 60_000];

/** A request that takes longer than this counts as failed. */
export const LOAD_TIMEOUT_MS = 15_000;

/** Uppercase groups of four characters, e.g. ['734B', '7D1D', ...]. */
export function fingerprintGroups(hex: string): string[] {
  return hex.replace(/[\s:]/g, '').toUpperCase().match(/.{1,4}/g) ?? [];
}

/** The fingerprint as shown and copied: 16 groups of 4, separated by spaces. */
export function formatFingerprint(hex: string): string {
  return fingerprintGroups(hex).join(' ');
}

/** m:ss, rounded up so the last second shows 0:01 rather than 0:00. */
export function formatCountdown(ms: number): string {
  const total = Math.max(0, Math.ceil(ms / 1000));
  const minutes = Math.floor(total / 60);
  const seconds = total % 60;
  return `${minutes}:${String(seconds).padStart(2, '0')}`;
}

export function retryDelayMs(failures: number): number {
  const i = Math.min(Math.max(failures, 1), RETRY_DELAYS_MS.length) - 1;
  return RETRY_DELAYS_MS[i];
}

/** The error line under the QR. `reason` is empty when nothing more useful is known. */
export function pairingErrorText(reason: string): string {
  const r = reason.trim();
  if (!r) return "Couldn't create a pairing code.";
  return `Couldn't create a pairing code: ${/[.!?]$/.test(r) ? r : `${r}.`}`;
}

interface DeviceLike {
  device_id: string;
  device_name: string;
  is_revoked: boolean;
}

/** 'paired': a device that was not active is now; 'paired-again': see below. */
export type DevicesChange = 'paired' | 'paired-again' | 'other';

/**
 * What a devices-changed event most likely was, compared with the list from
 * the previous event. The server sends one after a pairing, a rename or a
 * revoke. A phone that pairs again under an id that is still active (Android
 * keeps its id across reinstalls) changes no id or name, so an event with
 * active devices that is neither a revoke nor a rename counts as that.
 */
export function classifyDevicesChange(before: DeviceLike[], after: DeviceLike[]): DevicesChange {
  const was = new Map(before.filter((d) => !d.is_revoked).map((d) => [d.device_id, d.device_name]));
  const now = after.filter((d) => !d.is_revoked);
  if (now.some((d) => !was.has(d.device_id))) return 'paired';
  if (now.length === 0 || now.length < was.size) return 'other';
  if (now.some((d) => was.get(d.device_id) !== d.device_name)) return 'other';
  return 'paired-again';
}

export type RefreshReason = 'start' | 'manual' | 'expired' | 'paired' | 'retry';

export interface PairingCodeState {
  info: PairingInfo | null;
  /** When the shown code stops working, in ms since the epoch. */
  expiresAt: number;
  /** Why the shown code can no longer be used, or null while it can. */
  spent: 'expired' | 'used' | null;
  /** Why a request is in flight, or null when none is. */
  loading: RefreshReason | null;
  /** The last failure, cleared by the next success. */
  error: string;
  /** When the next automatic retry runs, or 0 when none is planned. */
  retryAt: number;
}

export interface PairingCodeOptions {
  fetch: () => Promise<PairingInfo>;
  describeError: (e: unknown) => string;
  onChange: (state: PairingCodeState) => void;
  now?: () => number;
  ttlMs?: number;
  timeoutMs?: number;
}

const EMPTY: PairingCodeState = {
  info: null,
  expiresAt: 0,
  spent: null,
  loading: null,
  error: '',
  retryAt: 0
};

/**
 * Keeps one pairing code on screen while the server runs. At most one request
 * is in flight. A failure ends the request, records the error and plans a
 * retry with back-off; nothing retries in a loop. Expiry and retries are
 * driven by tick(), which the page calls once a second.
 */
export class PairingCodeController {
  state: PairingCodeState = { ...EMPTY };

  private readonly opts: PairingCodeOptions;
  private readonly now: () => number;
  private active = false;
  private serverKey: string | null = null;
  private generation = 0;
  private inflight: Promise<boolean> | null = null;
  private failures = 0;

  constructor(opts: PairingCodeOptions) {
    this.opts = opts;
    this.now = opts.now ?? Date.now;
  }

  /**
   * The server's ip:port while it runs, or null when it is stopped. A new
   * address means a restarted server, so the old code and certificate go.
   */
  setServer(key: string | null): void {
    if (key === this.serverKey) return;
    this.stop();
    this.serverKey = key;
    if (key !== null) this.start();
  }

  /** The server is running: fetch a fresh code. */
  start(): void {
    if (this.active) return;
    this.active = true;
    void this.refresh('start');
  }

  /** The server stopped or the page closed: forget the code and any request. */
  stop(): void {
    this.serverKey = null;
    this.active = false;
    this.generation++;
    this.inflight = null;
    this.failures = 0;
    this.set({ ...EMPTY });
  }

  /**
   * A phone just paired, most likely with the code on screen: mark it used and
   * fetch a new one. Resolves true only when a new code is on screen.
   */
  replaceUsedCode(): Promise<boolean> {
    if (this.state.info && !this.state.spent) this.set({ spent: 'used' });
    return this.refresh('paired');
  }

  /** Resolves true only when a new code is on screen. */
  refresh(reason: RefreshReason): Promise<boolean> {
    if (!this.active) return Promise.resolve(false);
    if (this.inflight) return this.inflight;

    const generation = this.generation;
    const startedAt = this.now();
    this.inflight = this.load().then(
      (info) => {
        if (generation !== this.generation) return false;
        this.inflight = null;
        this.failures = 0;
        // Counted from the request start, so it never runs past the server's TTL.
        const expiresAt = startedAt + (this.opts.ttlMs ?? PAIRING_CODE_TTL_MS);
        this.set({ info, expiresAt, spent: null, loading: null, error: '', retryAt: 0 });
        return true;
      },
      (e) => {
        if (generation !== this.generation) return false;
        this.inflight = null;
        this.failures++;
        const retryAt = this.now() + retryDelayMs(this.failures);
        this.set({ loading: null, error: this.opts.describeError(e), retryAt });
        return false;
      }
    );
    this.set({ loading: reason, retryAt: 0 });
    return this.inflight;
  }

  /**
   * Marks the code expired as soon as it is, even while a request runs, then
   * runs a planned retry or replaces the expired code.
   */
  tick(): void {
    if (!this.active) return;
    const t = this.now();
    const { info, spent, expiresAt, loading, retryAt } = this.state;
    const justExpired = info !== null && spent === null && t >= expiresAt;
    if (justExpired) this.set({ spent: 'expired' });
    if (loading) return;
    if (retryAt) {
      // A planned retry keeps its back-off, even if the code expired meanwhile.
      if (t >= retryAt) void this.refresh('retry');
    } else if (justExpired) {
      void this.refresh('expired');
    }
  }

  private async load(): Promise<PairingInfo> {
    const ms = this.opts.timeoutMs ?? LOAD_TIMEOUT_MS;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const timeout = new Promise<never>((_, reject) => {
      timer = setTimeout(() => reject(new Error('Timed out')), ms);
    });
    try {
      return await Promise.race([this.opts.fetch(), timeout]);
    } finally {
      clearTimeout(timer);
    }
  }

  private set(patch: Partial<PairingCodeState>): void {
    this.state = { ...this.state, ...patch };
    this.opts.onChange(this.state);
  }
}
