import { invoke } from '@tauri-apps/api/core';

export interface ServerStatus {
  running: boolean;
  ip: string;
  port: number;
  uptime_secs: number;
}

export interface PortCheckResult {
  available: boolean;
  port: number;
  message: string;
}

export interface SystemStats {
  cpu_usage: number;
  memory_used: number;
  memory_total: number;
  disk_used: number;
  disk_total: number;
}

export async function startServer(): Promise<number> {
  return invoke('start_server');
}

export async function stopServer(): Promise<void> {
  return invoke('stop_server');
}

export async function getServerStatus(): Promise<ServerStatus> {
  return invoke('get_server_status');
}

export async function checkPortAvailable(port: number): Promise<PortCheckResult> {
  return invoke('check_port_available', { port });
}

export async function findAvailablePort(startPort: number, endPort: number): Promise<number | null> {
  return invoke('find_available_port', { startPort, endPort });
}

export async function getSystemStats(): Promise<SystemStats> {
  return invoke('get_system_stats');
}
