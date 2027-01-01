import { invoke } from '@tauri-apps/api/core';

export interface SharedFile {
  id: number;
  file_name: string;
  file_path: string;
  file_size: number;
  mime_type: string | null;
  shared_by: string | null;
  created_at: string;
}

export async function listSharedFiles(): Promise<SharedFile[]> {
  return invoke('list_shared_files');
}

export async function shareFile(filePath: string): Promise<SharedFile> {
  return invoke('share_file', { filePath });
}

export async function removeSharedFile(fileId: number): Promise<void> {
  return invoke('remove_shared_file', { fileId });
}
