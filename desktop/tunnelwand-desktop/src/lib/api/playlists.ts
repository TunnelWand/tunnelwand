import { invoke } from '@tauri-apps/api/core';

export interface Playlist {
  id: number;
  name: string;
  description: string | null;
  video_count: number;
  total_duration_secs: number;
  created_at: string;
  updated_at: string;
}

export interface PlaylistItem {
  id: number;
  video_id: number;
  position: number;
  video_name: string;
  video_path: string;
  duration_secs: number | null;
  thumbnail_path: string | null;
}

export async function listPlaylists(): Promise<Playlist[]> {
  return invoke('list_playlists');
}

export async function createPlaylist(name: string, description?: string): Promise<number> {
  const params: Record<string, unknown> = { name };
  if (description != null) params.description = description;
  return invoke('create_playlist', params);
}

export async function deletePlaylist(playlistId: number): Promise<void> {
  return invoke('delete_playlist', { playlistId });
}

export async function renamePlaylist(playlistId: number, name: string): Promise<void> {
  return invoke('rename_playlist', { playlistId, name });
}

export async function getPlaylistItems(playlistId: number): Promise<PlaylistItem[]> {
  return invoke('get_playlist_items', { playlistId });
}

export async function addToPlaylist(playlistId: number, videoId: number): Promise<void> {
  return invoke('add_to_playlist', { playlistId, videoId });
}

export async function removeFromPlaylist(itemId: number): Promise<void> {
  return invoke('remove_from_playlist', { itemId });
}

export async function reorderPlaylist(playlistId: number, itemIds: number[]): Promise<void> {
  return invoke('reorder_playlist', { playlistId, itemIds });
}
