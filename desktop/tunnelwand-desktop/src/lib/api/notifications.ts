import { invoke } from '@tauri-apps/api/core';

export interface NotificationEntry {
  id: string;
  icon_type: string;
  title: string;
  body: string;
  read: boolean;
  created_at: string;
}

export async function listNotifications(): Promise<NotificationEntry[]> {
  return invoke('list_notifications');
}

export async function markNotificationsRead(): Promise<void> {
  return invoke('mark_notifications_read');
}

export async function clearNotifications(): Promise<void> {
  return invoke('clear_notifications');
}
