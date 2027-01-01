<script lang="ts">
  import '../app.css';
  import { onMount } from 'svelte';
  import Sidebar from '$lib/components/Sidebar.svelte';
  import SessionPill from '$lib/components/SessionPill.svelte';
  import Logo from '$lib/components/Logo.svelte';
  import Toast from '$lib/components/Toast.svelte';
  import LoginPage from './login/+page.svelte';
  import { BACKEND_URL } from '$lib/api/config';
  import { accountFetch, hasAccountSession } from '$lib/api/account';
  import { getSettings, hasDesktopPassword, startServer, waitForDbReady } from '$lib/api/tauri';
  import { friendlyError } from '$lib/utils/errors';

  let { children } = $props();

  // Shown over every screen: little works without the database.
  let startupError = $state('');

  // 'loading' → splash, 'login' → login screen, 'app' → main app
  let phase = $state<'loading' | 'login' | 'app'>('loading');

  onMount(() => {
    // Show the window immediately -- the splash screen (phase === 'loading')
    // covers it, so there's no reason to make the user stare at nothing
    // while DB init / server startup / token validation run. Everything
    // below runs without blocking this.
    (async () => {
      try {
        const { getCurrentWindow } = await import('@tauri-apps/api/window');
        await getCurrentWindow().show();
      } catch (_) {}
    })();

    // Wait for DB init (now started once, in Rust, from the Tauri setup
    // hook -- see lib.rs) + auto-start server in the background. This does
    // not gate window visibility or the login/app phase transition below --
    // a slow or failing DB init should never hang the splash screen.
    (async () => {
      try {
        await waitForDbReady();
        const settings = await getSettings();
        if (settings.auto_start_server) {
          await startServer().catch((e) => console.error('Failed to auto-start server:', e));
        }
      } catch (e) {
        startupError = friendlyError(e);
      }
    })();

    // Check auth state. The cloud session check is bounded to ~3s so that a
    // slow or unreachable backend cannot hang the splash screen.
    (async () => {
      let sessionAuthed = sessionStorage.getItem('tw_authed');
      if (hasAccountSession() && BACKEND_URL) {
        await checkAccountSession();
        if (!hasAccountSession() && sessionAuthed === '1') {
          sessionStorage.removeItem('tw_authed');
          sessionAuthed = null;
        }
      }

      // With a PIN set, only a marker written by a PIN check counts.
      const locked = await hasDesktopPassword().catch(() => true);
      if (locked && sessionAuthed !== 'local') sessionAuthed = null;

      phase = sessionAuthed ? 'app' : 'login';
    })();
  });

  function onAuthenticated() {
    phase = 'app';
  }

  function onLockApp() {
    // Drop straight back to the login/unlock screen without a full window
    // reload -- reloading flashes the splash screen and throws away all
    // in-memory page state for no reason. Losing state on navigation back
    // into the app (landing on the default route) is fine.
    phase = 'login';
  }

  // Never hang the splash screen waiting on the cloud backend: stop waiting
  // after 3s. accountFetch forgets a session the server rejects; a slow or
  // unreachable backend leaves it in place for later.
  async function checkAccountSession(): Promise<void> {
    await Promise.race([
      accountFetch('/api/v1/me').catch(() => null),
      new Promise((resolve) => setTimeout(resolve, 3000)),
    ]);
  }
</script>

{#if startupError}
  <p class="fixed inset-x-0 top-0 z-50 bg-bg-raised p-3 text-center text-sm text-error" role="alert" data-testid="startup-error">
    {startupError} Restart TunnelWand. If this keeps happening, check that your disk isn’t full.
  </p>
{/if}

{#if phase === 'loading'}
  <div class="flex h-screen flex-col items-center justify-center gap-8 text-text-primary">
    <div class="splash-entrance"><Logo size={72} /></div>
    <div class="bar w-40" role="progressbar" aria-label="Opening TunnelWand"><span class="loading-bar"></span></div>
  </div>

{:else if phase === 'login'}
  <LoginPage {onAuthenticated} />

{:else}
  <div class="flex h-screen overflow-hidden w-full">
    <Sidebar {onLockApp} />
    <main class="flex-1 flex flex-col min-w-0 overflow-hidden">
      {@render children()}
    </main>
    <!-- Outside <main> so the active room follows the user across every page. -->
    <SessionPill />
    <!-- Outside <main> so toasts float above the current page and survive navigation. -->
    <Toast />
  </div>
{/if}
