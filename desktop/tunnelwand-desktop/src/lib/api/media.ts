import { invoke } from '@tauri-apps/api/core';

export interface FileEntry {
  name: string;
  path: string;
  is_dir: boolean;
  size: number;
  mime_type: string | null;
  modified: string | null;
}

export interface VideoInfo {
  path: string;
  name: string;
  size: number;
  mime_type: string;
}

export interface DriveInfo {
  name: string;
  device: string;
  mount_point: string | null;
  total_space: number;
  available_space: number;
  is_removable: boolean;
  is_mounted: boolean;
  fs_type: string;
}

export interface LibraryEntry {
  library_folder: string;
  name: string;
  path: string;
  is_dir: boolean;
  size: number;
  mime_type: string | null;
  modified: string | null;
}

export interface LibraryQuery {
  page?: number;
  page_size?: number;
  sort_by?: string;
  filter?: string;
  search?: string;
  folder?: string;
}

export interface PaginatedLibrary {
  items: LibraryEntry[];
  total: number;
  page: number;
  page_size: number;
  total_pages: number;
}

export interface IndexedMedia {
  id: number;
  path: string;
  name: string;
  library_folder: string | null;
  size: number;
  mime_type: string | null;
  media_type: string | null;
  thumbnail_path: string | null;
  modified_at: string | null;
  indexed_at: string | null;
}

export interface MostViewedMedia {
  id: number;
  path: string;
  name: string;
  media_type: string | null;
  thumbnail_path: string | null;
  view_count: number;
}

export interface PaginatedIndexedLibrary {
  items: IndexedMedia[];
  total: number;
  page: number;
  page_size: number;
  total_pages: number;
}

export interface ScanResult {
  scanned: number;
  added: number;
  updated: number;
  removed: number;
}

export interface LibraryFolderInfo {
  path: string;
  name: string;
  file_count: number;
  total_size: number;
  accessible: boolean;
}

export interface LibrarySubfolder {
  name: string;
  path: string;
  file_count: number;
  total_size: number;
}

export interface DashboardStats {
  total_videos: number;
  total_audio: number;
  total_images: number;
  total_media: number;
  total_favorites: number;
  total_size_bytes: number;
}

export interface RecentHistoryEntry {
  video_name: string;
  video_path: string;
  progress_secs: number;
  duration_secs: number | null;
  watched_at: string;
}

export async function listFolderContents(folderPath: string): Promise<FileEntry[]> {
  return invoke('list_folder_contents', { folderPath });
}

export async function getVideoInfo(videoPath: string): Promise<VideoInfo> {
  return invoke('get_video_info', { videoPath });
}

export async function listDrives(): Promise<DriveInfo[]> {
  return invoke('list_drives');
}

export async function mountDrive(device: string): Promise<string> {
  return invoke('mount_drive', { device });
}

export async function listLibraryContents(): Promise<LibraryEntry[]> {
  return invoke('list_library_contents');
}

export async function queryLibrary(query: LibraryQuery): Promise<PaginatedLibrary> {
  const params: Record<string, unknown> = {};
  if (query.page != null) params.page = query.page;
  if (query.page_size != null) params.pageSize = query.page_size;
  if (query.sort_by != null) params.sortBy = query.sort_by;
  if (query.filter != null) params.filter = query.filter;
  if (query.search != null) params.search = query.search;
  return invoke('query_library', params);
}

export async function scanLibrary(): Promise<ScanResult> {
  return invoke('scan_library');
}

export async function queryIndexedLibrary(query: LibraryQuery): Promise<PaginatedIndexedLibrary> {
  const params: Record<string, unknown> = {};
  if (query.page != null) params.page = query.page;
  if (query.page_size != null) params.pageSize = query.page_size;
  if (query.sort_by != null) params.sortBy = query.sort_by;
  if (query.filter != null) params.filter = query.filter;
  if (query.search != null) params.search = query.search;
  if (query.folder != null) params.folder = query.folder;
  return invoke('query_indexed_library', params);
}

export async function getMostViewedVideos(limit?: number): Promise<MostViewedMedia[]> {
  return invoke('get_most_viewed_videos', limit != null ? { limit } : {});
}

export async function getLibraryFolders(): Promise<LibraryFolderInfo[]> {
  return invoke('get_library_folders');
}

export async function getSubfolders(parentPath: string): Promise<LibrarySubfolder[]> {
  return invoke('get_subfolders', { parentPath });
}

export async function getThumbnail(path: string): Promise<string> {
  return invoke('get_thumbnail', { path });
}

export async function getLocalVideoUrl(filePath: string): Promise<string> {
  return invoke('get_local_video_url', { filePath });
}

export async function openWithPlayer(filePath: string, player?: string): Promise<void> {
  const params: Record<string, unknown> = { filePath };
  if (player) params.player = player;
  return invoke('open_with_player', params);
}

export async function listVideoPlayers(): Promise<[string, string][]> {
  return invoke('list_video_players');
}

export async function getDashboardStats(): Promise<DashboardStats> {
  return invoke('get_dashboard_stats');
}

export async function getRecentHistory(limit?: number): Promise<RecentHistoryEntry[]> {
  const params: Record<string, unknown> = {};
  if (limit != null) params.limit = limit;
  return invoke('get_recent_history', params);
}
