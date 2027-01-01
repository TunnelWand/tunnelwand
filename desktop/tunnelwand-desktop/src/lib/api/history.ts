import { invoke } from '@tauri-apps/api/core';

export interface HistoryEntry {
  id: number;
  video_id: number;
  video_name: string;
  video_path: string;
  progress_secs: number;
  duration_secs: number | null;
  thumbnail_path: string | null;
  watched_at: string;
}

export async function getFullHistory(timeFilter?: string, limit?: number, offset?: number): Promise<HistoryEntry[]> {
  const params: Record<string, unknown> = {};
  if (timeFilter != null) params.timeFilter = timeFilter;
  if (limit != null) params.limit = limit;
  if (offset != null) params.offset = offset;
  return invoke('get_full_history', params);
}

export async function getContinueWatching(): Promise<HistoryEntry[]> {
  return invoke('get_continue_watching');
}

export async function clearHistory(): Promise<void> {
  return invoke('clear_history');
}

export async function deleteHistoryEntry(entryId: number): Promise<void> {
  return invoke('delete_history_entry', { entryId });
}

export async function recordWatchProgress(videoId: number, progressSecs: number): Promise<void> {
  return invoke('record_watch_progress', { videoId, progressSecs });
}
