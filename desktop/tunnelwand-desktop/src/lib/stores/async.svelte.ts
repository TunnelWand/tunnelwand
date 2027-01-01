import { onMount } from 'svelte';

export interface AsyncState<T> {
  readonly loading: boolean;
  readonly data: T | null;
  readonly error: string | null;
  refresh: () => Promise<void>;
}

/**
 * Reactive async data loader for Svelte 5.
 *
 * Usage:
 *   const favs = useAsyncData(() => listFavorites());
 *   favs.loading  // true while fetching
 *   favs.data     // FavoriteEntry[] | null
 *   favs.error    // string | null
 *   favs.refresh() // re-fetch manually
 *
 * Options:
 *   immediate (default true)  — fetch on mount
 *   onError                   — optional callback on failure
 */
export function useAsyncData<T>(
  fetcher: () => Promise<T>,
  options?: { immediate?: boolean; onError?: (e: string) => void }
): AsyncState<T> {
  const immediate = options?.immediate ?? true;

  let loading = $state(true);
  let data = $state<T | null>(null);
  let error = $state<string | null>(null);

  async function refresh() {
    loading = true;
    error = null;
    try {
      data = await fetcher();
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
      options?.onError?.(error);
    } finally {
      loading = false;
    }
  }

  if (immediate) {
    onMount(() => { refresh(); });
  } else {
    loading = false;
  }

  return {
    get loading() { return loading; },
    get data() { return data; },
    get error() { return error; },
    refresh,
  };
}

/**
 * Like useAsyncData but starts with an empty array instead of null.
 * Saves the `data ?? []` dance everywhere.
 */
export function useAsyncList<T>(
  fetcher: () => Promise<T[]>,
  options?: { immediate?: boolean; onError?: (e: string) => void }
) {
  const immediate = options?.immediate ?? true;

  let loading = $state(true);
  let items = $state<T[]>([]);
  let error = $state<string | null>(null);

  async function refresh() {
    loading = true;
    error = null;
    try {
      items = await fetcher();
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
      options?.onError?.(error);
    } finally {
      loading = false;
    }
  }

  if (immediate) {
    onMount(() => { refresh(); });
  } else {
    loading = false;
  }

  return {
    get loading() { return loading; },
    get items() { return items; },
    get error() { return error; },
    refresh,
    /** Optimistically add an item without re-fetching */
    push: (item: T) => { items = [...items, item]; },
    /** Optimistically remove an item by predicate */
    remove: (pred: (item: T) => boolean) => { items = items.filter(i => !pred(i)); },
  };
}
