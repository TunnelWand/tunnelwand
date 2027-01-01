import { Activity, SquarePlay, House, SlidersHorizontal, Smartphone } from 'lucide-svelte';

export interface Tab { path: string; label: string }
export interface Section { path: string; label: string; icon: any; tabs: Tab[]; also?: string[] }

/** Five places. Everything else is a tab inside one of them. */
export const SECTIONS: Section[] = [
  { path: '/', label: 'Home', icon: House, tabs: [] },
  {
    path: '/library', label: 'Library', icon: SquarePlay, also: ['/player', '/search'],
    tabs: [
      { path: '/library', label: 'All' },
      { path: '/favorites', label: 'Favorites' },
      { path: '/history', label: 'History' },
      { path: '/playlists', label: 'Playlists' },
      { path: '/watchtogether', label: 'Watch together' },
      { path: '/browser', label: 'Folders' },
    ],
  },
  {
    path: '/pair', label: 'Devices', icon: Smartphone,
    tabs: [
      { path: '/pair', label: 'Phones' },
      { path: '/chat', label: 'Messages' },
      { path: '/fileshare', label: 'Shared files' },
      { path: '/downloads', label: 'Downloads' },
    ],
  },
  {
    path: '/auditlog', label: 'Activity', icon: Activity,
    tabs: [
      { path: '/auditlog', label: 'What happened' },
      { path: '/notifications', label: 'Notifications' },
      { path: '/clips', label: 'Clips' },
    ],
  },
  {
    path: '/settings', label: 'Settings', icon: SlidersHorizontal,
    tabs: [
      { path: '/settings', label: 'This computer' },
      { path: '/profile', label: 'Account' },
    ],
  },
];

const under = (path: string, base: string) => path === base || (base !== '/' && path.startsWith(base + '/'));

export function sectionFor(path: string): Section | undefined {
  return SECTIONS.find((s) => [s.path, ...s.tabs.map((t) => t.path), ...(s.also ?? [])].some((p) => under(path, p)));
}

export const isCurrent = under;
