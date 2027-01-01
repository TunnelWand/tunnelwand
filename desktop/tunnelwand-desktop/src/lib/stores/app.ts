import { writable } from 'svelte/store';
import type { PairedDevice } from '$lib/api/tauri';

export const sidebarCollapsed = writable(false);
export const currentRoute = writable('/');

export interface ServerStatus {
  running: boolean;
  ip: string;
  port: number;
  uptime: number;
}

// `null` means "not yet known" -- before the first status fetch/event
// resolves, there is no real server status to show. Callers must render a
// loading placeholder for `null` rather than inventing a fake IP/port.
export const serverStatus = writable<ServerStatus | null>(null);

export const connectedDevices = writable<number>(0);
export const pairedDevices = writable<PairedDevice[]>([]);
