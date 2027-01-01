import { invoke } from '@tauri-apps/api/core';

export interface Clip {
  id: number;
  video_id: number;
  video_name: string;
  title: string;
  start_secs: number;
  end_secs: number;
  duration_secs: number;
  output_path: string | null;
  status: string;
  created_at: string;
}

export async function listClips(): Promise<Clip[]> {
  return invoke('list_clips');
}

export async function createClip(videoId: number, title: string, startSecs: number, endSecs: number): Promise<Clip> {
  return invoke('create_clip', { videoId, title, startSecs, endSecs });
}

export async function deleteClip(clipId: number): Promise<void> {
  return invoke('delete_clip', { clipId });
}
