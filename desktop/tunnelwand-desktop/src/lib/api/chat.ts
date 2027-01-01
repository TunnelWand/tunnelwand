import { invoke } from '@tauri-apps/api/core';

export interface ChatMessage {
  id: number;
  device_id: string;
  device_name: string;
  direction: string;
  content: string;
  file_name: string | null;
  file_size: number | null;
  created_at: string;
}

export interface ChatDevice {
  device_id: string;
  device_name: string;
  last_message: string | null;
  unread_count: number;
  is_online: boolean;
}

export async function listChatDevices(): Promise<ChatDevice[]> {
  return invoke('list_chat_devices');
}

export async function getChatMessages(deviceId: string, limit?: number): Promise<ChatMessage[]> {
  const params: Record<string, unknown> = { deviceId };
  if (limit != null) params.limit = limit;
  return invoke('get_chat_messages', params);
}

export async function sendChatMessage(deviceId: string, deviceName: string, content: string): Promise<ChatMessage> {
  return invoke('send_chat_message', { deviceId, deviceName, content });
}
