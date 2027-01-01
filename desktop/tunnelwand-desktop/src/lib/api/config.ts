const envBackendUrl = import.meta.env.VITE_BACKEND_URL?.trim();

export const BACKEND_URL = envBackendUrl || (import.meta.env.DEV ? 'http://localhost:8188' : '');
