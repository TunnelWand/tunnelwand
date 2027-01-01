import { writable } from 'svelte/store';

export type ToastType = 'success' | 'error' | 'info';

export interface ToastMessage {
  id: number;
  message: string;
  type: ToastType;
}

const DEFAULT_DURATION_MS = 3500;

function createToastStore() {
  const { subscribe, update } = writable<ToastMessage[]>([]);
  let nextId = 1;

  /** Queue a toast. Returns its id so callers can dismiss it early if needed. */
  function show(message: string, type: ToastType = 'success', duration = DEFAULT_DURATION_MS): number {
    const id = nextId++;
    update((toasts) => [...toasts, { id, message, type }]);
    if (duration > 0) {
      setTimeout(() => dismiss(id), duration);
    }
    return id;
  }

  function dismiss(id: number) {
    update((toasts) => toasts.filter((t) => t.id !== id));
  }

  return { subscribe, show, dismiss };
}

/**
 * Shared toast/snackbar queue. Mount a single <Toast /> (see
 * $lib/components/Toast.svelte) once near the app root and call
 * `toast.show('...')` from anywhere to surface a message.
 */
export const toast = createToastStore();
