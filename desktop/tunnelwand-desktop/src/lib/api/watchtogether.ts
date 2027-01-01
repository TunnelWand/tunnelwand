import { invoke } from '@tauri-apps/api/core';

export interface SessionParticipant {
  device_id: string;
  device_name: string;
  is_host: boolean;
}

export interface WatchSession {
  id: string;
  name: string;
  invite_code: string;
  host_name: string;
  /** `null` while the room is idle — a room outlives any one video. */
  video_path: string | null;
  video_name: string | null;
  status: string;
  host_only_control: boolean;
  position_secs: number;
  duration_secs: number;
  participants: SessionParticipant[];
  created_at: string;
}

export async function listWatchSessions(): Promise<WatchSession[]> {
  return invoke('list_watch_sessions');
}

/**
 * Both `name` and `videoPath` are optional: a room can be opened empty and
 * pointed at a video later. An unnamed room is named after its video or host.
 */
export async function createWatchSession(
  name?: string | null,
  videoPath?: string | null,
  hostOnlyControl = false
): Promise<WatchSession> {
  return invoke('create_watch_session', {
    name: name ?? null,
    videoPath: videoPath ?? null,
    hostOnlyControl
  });
}

/** Host-only. Repoints the session and pushes it to every connected device. */
export async function changeWatchVideo(
  sessionId: string,
  videoPath: string,
  videoName?: string | null,
  durationSecs?: number | null
): Promise<WatchSession> {
  return invoke('change_watch_video', {
    sessionId,
    videoPath,
    videoName: videoName ?? null,
    durationSecs: durationSecs ?? null
  });
}

export async function joinSessionByCode(code: string, deviceId: string, deviceName: string): Promise<WatchSession> {
  return invoke('join_session_by_code', { code, deviceId, deviceName });
}

export async function leaveSession(sessionId: string, deviceId: string): Promise<void> {
  return invoke('leave_session', { sessionId, deviceId });
}

export async function endSession(sessionId: string): Promise<void> {
  return invoke('end_session', { sessionId });
}

/** Updates playback and pushes it to every device connected to the session. */
export async function updateWatchPlayback(
  sessionId: string,
  status: 'playing' | 'paused',
  positionSecs: number
): Promise<WatchSession> {
  return invoke('update_watch_playback', { sessionId, status, positionSecs });
}
