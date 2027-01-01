/**
 * Barrel re-export — all existing imports from '$lib/api/tauri' continue to work unchanged.
 * New code should import directly from the domain module, e.g.:
 *   import { listFavorites } from '$lib/api/favorites';
 */
export * from './server';
export * from './settings';
export * from './auth';
export * from './media';
export * from './favorites';
export * from './history';
export * from './playlists';
export * from './auditlog';
export * from './notifications';
export * from './chat';
export * from './fileshare';
export * from './clips';
export * from './downloads';
export * from './watchtogether';
export * from './tools';
