import { invoke } from '@tauri-apps/api/core';

export interface DownloadEntry {
  id: number;
  url: string;
  file_name: string;
  file_size: number;
  downloaded_bytes: number;
  status: string;
  speed_bps: number;
  output_path: string | null;
  error: string | null;
  created_at: string;
  completed_at: string | null;
}

export async function listDownloads(status?: string): Promise<DownloadEntry[]> {
  const params: Record<string, unknown> = {};
  if (status != null) params.status = status;
  return invoke('list_downloads', params);
}

export async function deleteDownload(downloadId: number): Promise<void> {
  return invoke('delete_download', { downloadId });
}
