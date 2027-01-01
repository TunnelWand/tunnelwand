/** Small helpers shared by Library, Favorites, History and Search. */
import { parseUtc } from '$lib/utils/format';
import { listFavorites, addFavorite, removeFavorite } from '$lib/api/favorites';
import { toast } from '$lib/stores/toast';

/** A video's title: the file name without its extension. */
export function videoTitle(name: string): string {
  const bare = name.replace(/\.[a-z0-9]{2,5}$/i, '');
  return (bare.includes(' ') ? bare.replace(/_+/g, ' ') : bare.replace(/[._]+/g, ' ')).trim() || name;
}

/** "1 h 12 min", "23 min" or "40 sec". Empty when the length is unknown. */
export function videoLength(secs: number | null | undefined): string {
  if (!secs || !Number.isFinite(secs) || secs < 0) return '';
  const h = Math.floor(secs / 3600);
  const m = Math.floor((secs % 3600) / 60);
  if (h) return `${h} h ${m} min`;
  return m ? `${m} min` : `${Math.floor(secs)} sec`;
}

/** "28 Dec", with the year when it is not this one. */
export function shortDate(value: string | null | undefined): string {
  const d = parseUtc(value ?? '');
  if (!value || Number.isNaN(d.getTime())) return '';
  const year = d.getFullYear() === new Date().getFullYear() ? undefined : 'numeric';
  return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year });
}

export function playerHref(path: string, name: string): string {
  return `/player?path=${encodeURIComponent(path)}&name=${encodeURIComponent(name)}`;
}

/** Arrow keys and Escape inside a popup menu. Focuses the first item. */
export function menuKeys(node: HTMLElement, close: () => void) {
  const items = () => [...node.querySelectorAll<HTMLElement>('[role^="menuitem"]:not(:disabled)')];
  const onKey = (e: KeyboardEvent) => {
    const all = items();
    const at = all.indexOf(document.activeElement as HTMLElement);
    if (e.key === 'Escape' || e.key === 'Tab') close();
    else if (e.key === 'ArrowDown') all[(at + 1) % all.length]?.focus();
    else if (e.key === 'ArrowUp') all[(at - 1 + all.length) % all.length]?.focus();
    else return;
    e.preventDefault();
    e.stopPropagation();
  };
  node.addEventListener('keydown', onKey);
  items()[0]?.focus({ preventScroll: true });
  return { destroy: () => node.removeEventListener('keydown', onKey) };
}

/** Which videos are favorites, for the heart on each card. */
export function createFavorites() {
  let ids = $state<number[]>([]);
  return {
    has: (id: number) => ids.includes(id),
    async load() {
      try {
        ids = (await listFavorites()).map((f) => f.video_id);
      } catch (e) {
        console.error('Failed to load favorites:', e);
      }
    },
    async toggle(id: number) {
      const on = ids.includes(id);
      try {
        await (on ? removeFavorite(id) : addFavorite(id));
        ids = on ? ids.filter((i) => i !== id) : [...ids, id];
        toast.show(on ? 'Removed from favorites.' : 'Added to favorites.');
      } catch (e) {
        console.error('Failed to change favorite:', e);
        toast.show("Couldn't change favorites.", 'error');
      }
    },
  };
}
