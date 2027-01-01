import {
  changeWatchVideo,
  createWatchSession,
  joinSessionByCode,
  leaveSession,
  listWatchSessions,
  type WatchSession
} from '$lib/api/tauri';

/** Device id the desktop registers itself under when it hosts or joins. */
export const DESKTOP_DEVICE_ID = 'desktop';

/**
 * The one session this desktop is currently in.
 *
 * A watch session is a room with people in it, not a video that happens to
 * have viewers — so it has to outlive any single page. Keeping it here rather
 * than in `/watchtogether`'s local state is what lets the session pill follow
 * the user around the app and lets any video anywhere be sent into the room.
 */
class ActiveWatchSession {
  /** `null` when this desktop is not in a room. */
  current = $state<WatchSession | null>(null);
  /** Set while a mutation is in flight, so callers can disable their controls. */
  busy = $state(false);
  error = $state<string | null>(null);

  get active(): boolean {
    return this.current !== null;
  }

  get hasVideo(): boolean {
    return !!this.current?.video_path;
  }

  /** Whether this desktop may drive the room, rather than follow it. */
  get isHost(): boolean {
    return !!this.current?.participants.some(
      (p) => p.device_id === DESKTOP_DEVICE_ID && p.is_host
    );
  }

  /** Re-read the session from the backend, dropping it if it has gone away. */
  async refresh(): Promise<void> {
    const id = this.current?.id;
    if (!id) return;
    try {
      const sessions = await listWatchSessions();
      const found = sessions.find((s) => s.id === id) ?? null;
      this.current = found && found.status !== 'ended' ? found : null;
    } catch {
      // A failed poll is not proof the session ended — keep what we have.
    }
  }

  async host(videoPath?: string | null, name?: string | null): Promise<WatchSession | null> {
    return this.run(() => createWatchSession(name, videoPath));
  }

  async join(code: string): Promise<WatchSession | null> {
    return this.run(() => joinSessionByCode(code, DESKTOP_DEVICE_ID, 'Desktop'));
  }

  /**
   * Point the room at a different video. This is the action behind "watch
   * together" on a library item while a session is already running.
   */
  async playInSession(
    videoPath: string,
    videoName?: string | null,
    durationSecs?: number | null
  ): Promise<WatchSession | null> {
    const id = this.current?.id;
    if (!id) return null;
    return this.run(() => changeWatchVideo(id, videoPath, videoName, durationSecs));
  }

  /**
   * Send a video into the room, hosting a new one if there isn't a room yet.
   * The single entry point for every "watch together" affordance in the app.
   */
  async watchTogether(
    videoPath: string,
    videoName?: string | null,
    durationSecs?: number | null
  ): Promise<WatchSession | null> {
    if (this.active) return this.playInSession(videoPath, videoName, durationSecs);
    return this.host(videoPath, videoName);
  }

  async leave(): Promise<void> {
    const id = this.current?.id;
    if (!id) return;
    this.busy = true;
    try {
      await leaveSession(id, DESKTOP_DEVICE_ID);
    } catch (e) {
      // Leaving is one-way from the user's point of view: even if the backend
      // call fails, they asked to be out of the room.
      console.error('Failed to leave session:', e);
    } finally {
      this.current = null;
      this.error = null;
      this.busy = false;
    }
  }

  /**
   * Adopt a session fetched elsewhere (e.g. the Watch Together page list).
   *
   * Only rooms this desktop has actually joined are adopted: the page lists
   * every session on the machine for discovery, and merely looking at one is
   * not being in it — the pill would otherwise offer to leave a room the user
   * was never in.
   */
  adopt(session: WatchSession | null): void {
    if (!session) {
      this.current = null;
      return;
    }
    const joined = session.participants.some((p) => p.device_id === DESKTOP_DEVICE_ID);
    if (joined) {
      this.current = session;
    } else if (this.current?.id === session.id) {
      this.current = null;
    }
  }

  clearError(): void {
    this.error = null;
  }

  private async run(action: () => Promise<WatchSession>): Promise<WatchSession | null> {
    this.busy = true;
    this.error = null;
    try {
      const session = await action();
      this.current = session;
      return session;
    } catch (e) {
      this.error = e instanceof Error ? e.message : String(e);
      return null;
    } finally {
      this.busy = false;
    }
  }
}

export const watchSession = new ActiveWatchSession();
