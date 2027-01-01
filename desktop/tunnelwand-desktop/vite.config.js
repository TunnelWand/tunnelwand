import { defineConfig, loadEnv } from "vite";
import { sveltekit } from "@sveltejs/kit/vite";
import tailwindcss from "@tailwindcss/vite";
import tauriConfig from "./src-tauri/tauri.conf.json";

// @ts-expect-error process is a nodejs global
const host = process.env.TAURI_DEV_HOST;

/**
 * The packaged app's Content-Security-Policy blocks requests to any origin it
 * does not list, which shows up only as "backend is not reachable". Fail the
 * build instead when VITE_BACKEND_URL is not listed.
 *
 * @param {string} mode
 */
function checkBackendAllowed(mode) {
  // @ts-expect-error process is a nodejs global
  const url = loadEnv(mode, process.cwd(), "VITE_").VITE_BACKEND_URL?.trim();
  if (!url) return;
  const connect = tauriConfig.app.security.csp
    .split(";")
    .map((directive) => directive.trim().split(/\s+/))
    .find(([name]) => name === "connect-src");
  const { origin } = new URL(url);
  if (!connect?.includes(origin)) {
    throw new Error(
      `VITE_BACKEND_URL: add ${origin} to connect-src in src-tauri/tauri.conf.json, or the packaged app cannot reach it`
    );
  }
}

export default defineConfig(async ({ command, mode }) => {
  if (command === "build") checkBackendAllowed(mode);
  return {
    plugins: [tailwindcss(), sveltekit()],
    clearScreen: false,
    server: {
      port: 1420,
      strictPort: true,
      host: host || false,
      hmr: host
        ? {
            protocol: "ws",
            host,
            port: 1421,
          }
        : undefined,
      watch: {
        ignored: ["**/src-tauri/**"],
      },
    },
    // Disable Vite's error/warning overlay in the app window
    customLogger: undefined,
  };
});
