import { invoke } from '@tauri-apps/api/core';

export interface AuditEntry {
  id: number;
  event_type: string;
  action: string;
  severity: string;       // 'info' | 'warning' | 'error'
  detail: string | null;
  ip_address: string | null;
  device_id: string | null;
  device_name: string | null;
  created_at: string;
}

export async function listAuditLog(limit?: number, offset?: number): Promise<AuditEntry[]> {
  const params: Record<string, unknown> = {};
  if (limit != null) params.limit = limit;
  if (offset != null) params.offset = offset;
  return invoke('list_audit_log', params);
}

export async function clearAuditLog(): Promise<void> {
  return invoke('clear_audit_log');
}
