import { invoke } from '@tauri-apps/api/core';

export interface FavoriteEntry {
  id: number;
  video_id: number;
  video_name: string;
  video_path: string;
  size: number;
  mime_type: string | null;
  thumbnail_path: string | null;
  duration_secs: number | null;
  created_at: string;
}

export async function listFavorites(): Promise<FavoriteEntry[]> {
  return invoke('list_favorites');
}

export async function addFavorite(videoId: number): Promise<void> {
  return invoke('add_favorite', { videoId });
}

export async function removeFavorite(videoId: number): Promise<void> {
  return invoke('remove_favorite', { videoId });
}

export async function isFavorite(videoId: number): Promise<boolean> {
  return invoke('is_favorite', { videoId });
}

export async function clearFavorites(): Promise<void> {
  return invoke('clear_favorites');
}
