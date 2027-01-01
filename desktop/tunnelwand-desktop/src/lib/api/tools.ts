import { invoke } from '@tauri-apps/api/core';

export interface ToolStatus {
  name: string;
  found: boolean;
  path: string | null;
  version: string | null;
  install_hint: string | null;
}

/// Status of every user-facing external tool the desktop app shells out to
/// (ffmpeg, ffprobe, pdftoppm, LibreOffice, ImageMagick): whether it's
/// installed, where, its version if available, and an install hint when
/// it's missing. Backs Settings → "External tools".
export async function listTools(): Promise<ToolStatus[]> {
  return invoke('list_tools');
}
