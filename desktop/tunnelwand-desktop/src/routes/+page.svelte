<script lang="ts">
  import { onMount } from 'svelte';
  import { listen, type UnlistenFn } from '@tauri-apps/api/event';
  import { goto } from '$app/navigation';
  import { open } from '@tauri-apps/plugin-dialog';
  import PageShell from '$lib/components/PageShell.svelte';
  import HomePhones from '$lib/components/HomePhones.svelte';
  import { serverStatus } from '$lib/stores/app';
  import {
    listPairedDevices, getServerStatus, startServer, stopServer,
    getDashboardStats, getRecentHistory,
    getSystemStats, addVideoFolder, scanLibrary, queryIndexedLibrary, getThumbnail,
    type PairedDevice, type DashboardStats, type RecentHistoryEntry, type SystemStats
  } from '$lib/api/tauri';
  import { isDeviceOnline } from '$lib/utils/deviceStatus';
  import { friendlyError } from '$lib/utils/errors';
  import { formatBytes } from '$lib/utils/format';
  import { ArrowUpRight, Play } from 'lucide-svelte';

  // `serverStatus` is null until the first status arrives -- render a
  // loading placeholder rather than a fake IP/port until then.
  let status = $derived($serverStatus);
  let devices = $state<PairedDevice[]>([]);
  let onlineDeviceCount = $derived(devices.filter(isDeviceOnline).length);
  let loading = $state(true);
  let serverActionLoading = $state(false);

  let dashStats = $state<DashboardStats | null>(null);
  let recentHistory = $state<RecentHistoryEntry[]>([]);
  let systemStats = $state<SystemStats | null>(null);

  // First-run guidance waits for both initial loads, so it doesn't flash on
  // screen for a returning user while data is still in flight.
  let dashTried = $state(false);
  let dashFailed = $state(false);
  let devicesFailed = $state(false);
  let toggleError = $state('');
  let ready = $derived(dashTried && !loading);
  let libraryEmpty = $derived(dashStats !== null && dashStats.total_media === 0);
  let latest = $derived(recentHistory[0]);
  let earlier = $derived(recentHistory.slice(1, 5));

  // Recently-played thumbnails: the history entries only carry a path/name,
  // so look each one up in the indexed library (by filename, then confirm
  // by exact path) to reuse the same thumbnail_path + getThumbnail() pair
  // that library/+page.svelte uses for its grid.
  let historyThumbs = $state<Record<string, string>>({});

  async function loadHistoryThumbnails(history: RecentHistoryEntry[]) {
    const toLoad = history.filter(item => !(item.video_path in historyThumbs));
    if (toLoad.length === 0) return;
    const results = await Promise.allSettled(
      toLoad.map(async (item) => {
        const found = await queryIndexedLibrary({ search: item.video_name, page_size: 5 });
        const match = found.items.find(m => m.path === item.video_path);
        if (!match?.thumbnail_path) return null;
        const dataUrl = await getThumbnail(match.thumbnail_path);
        return { path: item.video_path, dataUrl };
      })
    );
    const next = { ...historyThumbs };
    for (const r of results) {
      if (r.status === 'fulfilled' && r.value) next[r.value.path] = r.value.dataUrl;
    }
    historyThumbs = next;
  }

  // Open the native folder picker, add the chosen folder to the library
  // (same add_video_folder command library/+page.svelte's empty-state
  // "Add a Folder" button calls), then auto-scan so the checklist and
  // stats reflect it right away.
  let addingFolder = $state(false);
  let folderPickError = $state('');

  async function pickAndAddFolder() {
    addingFolder = true;
    folderPickError = '';
    try {
      const selected = await open({ directory: true, multiple: false, title: 'Choose a folder to add to your library' });
      const path = Array.isArray(selected) ? (selected[0] ?? null) : selected;
      if (!path) return; // user cancelled
      await addVideoFolder(path);
      await scanLibrary();
      await loadDashboardData();
    } catch (e) {
      folderPickError = friendlyError(e);
    } finally {
      addingFolder = false;
    }
  }

  const count = (n: number) => n.toLocaleString('en-US');
  let tiles = $derived([
    {
      href: '/library', label: 'Videos',
      value: dashStats ? count(dashStats.total_videos) : '—',
      note: dashStats ? `${count(dashStats.total_media)} files in all` : '',
    },
    {
      href: '/favorites', label: 'Favorites',
      value: dashStats ? count(dashStats.total_favorites) : '—',
      note: dashStats ? (dashStats.total_favorites > 0 ? 'Saved' : 'None saved yet') : '',
    },
    {
      href: '/browser', label: 'Library size',
      value: dashStats ? formatBytes(dashStats.total_size_bytes) : '—',
      note: systemStats?.disk_total ? `${Math.round((systemStats.disk_used / systemStats.disk_total) * 100)}% of disk used` : '',
    },
    {
      href: '/pair', label: 'Connected now',
      value: String(status?.running === false ? 0 : onlineDeviceCount),
      note: status?.running === false ? 'Sharing is off' : onlineDeviceCount === 1 ? '1 phone' : `${onlineDeviceCount} phones`,
    },
  ]);

  async function loadDevices() {
    try {
      const list = await listPairedDevices();
      devices = list.filter(d => !d.is_revoked);
      devicesFailed = false;
    } catch (e) {
      devicesFailed = true;
      console.error('Failed to load devices:', e);
    } finally {
      loading = false;
    }
  }

  async function loadDashboardData() {
    try {
      const [stats, history, sys] = await Promise.allSettled([
        getDashboardStats(),
        getRecentHistory(5),
        getSystemStats(),
      ]);
      if (stats.status === 'fulfilled') dashStats = stats.value;
      if (history.status === 'fulfilled') {
        recentHistory = history.value;
        loadHistoryThumbnails(history.value);
      }
      if (sys.status === 'fulfilled') systemStats = sys.value;
      dashFailed = stats.status === 'rejected' || history.status === 'rejected';
    } catch (e) {
      dashFailed = true;
      console.error('Failed to load dashboard data:', e);
    } finally {
      dashTried = true;
    }
  }

  async function refreshServerStatus() {
    try {
      const serverStatusData = await getServerStatus();
      serverStatus.set({
        running: serverStatusData.running,
        ip: serverStatusData.ip,
        port: serverStatusData.port,
        uptime: serverStatusData.uptime_secs
      });
    } catch (e) {
      console.error('Failed to get server status:', e);
      // Leave the store as-is (null on first load) rather than inventing a
      // fake status -- the UI renders a loading placeholder for null.
    }
  }

  async function toggleServer() {
    if (serverActionLoading || !status) return;

    serverActionLoading = true;
    toggleError = '';
    try {
      if (status.running) {
        await stopServer();
      } else {
        await startServer();
      }
      await refreshServerStatus();
    } catch (e) {
      console.error('Failed to toggle server:', e);
      toggleError = friendlyError(e);
    } finally {
      serverActionLoading = false;
    }
  }

  const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? '' : 's'}`;
  const length = (secs: number) => {
    const h = Math.floor(secs / 3600);
    const m = Math.floor((secs % 3600) / 60);
    if (h > 0) return `${h} h ${m} min`;
    return m > 0 ? `${m} min` : 'under a minute';
  };
  // Video titles are shown without the file extension.
  const title = (name: string) => name.replace(/\.[^./]+$/, '');

  // Timestamps from the backend are naive UTC.
  function ago(value: string): string {
    const d = new Date(value + 'Z');
    const diff = (Date.now() - d.getTime()) / 1000;
    if (diff < 60) return 'just now';
    if (diff < 3600) return `${plural(Math.floor(diff / 60), 'minute')} ago`;
    if (diff < 86400) return `${plural(Math.floor(diff / 3600), 'hour')} ago`;
    if (diff < 172800) return 'yesterday';
    if (diff < 604800) return `${Math.floor(diff / 86400)} days ago`;
    return d.toLocaleDateString();
  }

  const play = (path: string) => `/player?path=${encodeURIComponent(path)}`;

  function retry() {
    loadDevices();
    refreshServerStatus();
    loadDashboardData();
  }

  function progressPercent(progress: number, duration: number | null): number {
    if (!duration || duration <= 0) return 0;
    return Math.min(100, Math.round((progress / duration) * 100));
  }

  onMount(() => {
    // Initial fetch for first paint -- the events below only fire on
    // change, not on mount.
    loadDevices();
    refreshServerStatus();
    loadDashboardData();

    let unlistenStatus: UnlistenFn | null = null;
    let unlistenDevices: UnlistenFn | null = null;

    // The event payload doesn't carry ip/uptime, so re-fetch the full
    // status via the existing command rather than guessing at those fields.
    listen('server-status-changed', () => {
      refreshServerStatus();
    }).then((fn) => (unlistenStatus = fn));

    listen<{ devices: PairedDevice[] }>('devices-changed', (event) => {
      devices = event.payload.devices.filter((d) => !d.is_revoked);
      loading = false;
    }).then((fn) => (unlistenDevices = fn));

    return () => {
      unlistenStatus?.();
      unlistenDevices?.();
    };
  });
</script>

{#snippet actions()}
  {#if status}
    <div class="flex items-center gap-3">
      {#if status.running}
        <button class="btn-quiet" onclick={toggleServer} disabled={serverActionLoading}>
          {serverActionLoading ? 'Turning off…' : 'Turn off'}
        </button>
        {#if ready && !libraryEmpty}
          <a class="btn-primary" href="/pair">Add a phone</a>
        {/if}
      {:else}
        <button class={ready && libraryEmpty ? 'btn' : 'btn-primary'} onclick={toggleServer} disabled={serverActionLoading}>
          {serverActionLoading ? 'Turning on…' : 'Turn on'}
        </button>
      {/if}
    </div>
  {/if}
{/snippet}

{#snippet nothingPlayed()}
  <span class="mb-4 h-13 w-19 rounded-sm border-2 border-dashed border-text-primary" aria-hidden="true"></span>
  <h2 class="text-lg font-medium">Nothing played yet</h2>
  <p class="text-sm text-text-secondary">What you watch here shows up here.</p>
{/snippet}

{#snippet earlierList()}
  <section class="card flex min-w-0 flex-col">
    <div class="flex items-center justify-between gap-3">
      <h2 class="text-base text-text-secondary">Earlier</h2>
      <a href="/history" class="text-base font-medium text-text-primary no-underline">See all</a>
    </div>
    {#if earlier.length === 0}
      <p class="flex flex-1 items-center justify-center py-8 text-sm text-text-secondary">Nothing else yet.</p>
    {:else}
      <ul class="mt-1 flex flex-col divide-y divide-border-subtle">
        {#each earlier as item (item.video_path)}
          {@const pct = progressPercent(item.progress_secs, item.duration_secs)}
          <li>
            <a href={play(item.video_path)} class="flex min-w-0 items-center gap-4 py-2.5 text-text-primary no-underline hover:bg-bg-hover">
              <span class="h-11 w-18 shrink-0 overflow-hidden rounded-sm bg-text-primary">
                {#if historyThumbs[item.video_path]}
                  <img src={historyThumbs[item.video_path]} alt="" class="h-full w-full object-cover" />
                {/if}
              </span>
              <span class="min-w-0 flex-1">
                <span class="block truncate text-base font-medium" title={title(item.video_name)}>{title(item.video_name)}</span>
                <span class="block truncate text-sm text-text-secondary">
                  {item.duration_secs ? `${length(item.duration_secs)}, ` : ''}{ago(item.watched_at)}
                </span>
              </span>
              <span class="w-24 shrink-0 text-right text-sm text-text-secondary">
                {pct}%
                <span class="bar mt-1 block"><span style="width: {pct}%"></span></span>
              </span>
            </a>
          </li>
        {/each}
      </ul>
    {/if}
  </section>
{/snippet}

<div class="home" class:on={status?.running === true} class:off={status?.running === false}>
<PageShell title={status === null ? 'Home' : status.running ? 'Sharing is on' : 'Sharing is off'} top={actions}>
  <div class="-mt-4 flex min-w-0 flex-col gap-1">
    {#if status}
      <p class="text-base text-text-secondary">
        {#if status.running}
          <a href="/settings" class="text-text-secondary no-underline hover:underline" title="Sharing settings">
            {status.ip}, port {status.port}. On for {length(status.uptime)}.
          </a>
        {:else}
          Phones can’t play anything until you turn it on.
        {/if}
      </p>
    {/if}
    {#if toggleError}
      <p class="text-sm text-error" role="alert">Couldn’t change sharing. {toggleError}</p>
    {/if}
  </div>

  {#if dashFailed || devicesFailed}
    <div class="card flex flex-wrap items-center justify-between gap-3" role="alert">
      <p class="text-sm text-error">Some of this page couldn’t load.</p>
      <button class="btn" onclick={retry}>Try again</button>
    </div>
  {/if}

  {#if !ready}
    <div class="grid flex-1 grid-cols-[minmax(0,656fr)_minmax(0,432fr)] grid-rows-[272px_minmax(320px,1fr)] gap-5" aria-hidden="true">
      <div class="rounded-xl bg-bg-surface"></div>
      <div class="rounded-xl bg-bg-surface"></div>
      <div class="rounded-xl bg-bg-surface"></div>
      <div class="rounded-xl bg-bg-surface"></div>
    </div>
  {:else}
    <div class="grid flex-1 grid-cols-[minmax(0,656fr)_minmax(0,432fr)] grid-rows-[minmax(272px,auto)_minmax(320px,1fr)] gap-5">
      {#if libraryEmpty}
        <section class="card flex min-w-0 flex-col items-start justify-end gap-2">
          <h2 class="text-lg font-medium">Start with a folder</h2>
          <p class="text-sm text-text-secondary">Its videos show up here and on every phone you add.</p>
          <button class="btn-primary mt-3" onclick={pickAndAddFolder} disabled={addingFolder}>
            {addingFolder ? 'Adding…' : 'Add a folder'}
          </button>
          {#if folderPickError}
            <p class="text-sm text-error" role="alert">{folderPickError}</p>
          {/if}
        </section>
        <div class="row-span-2 flex min-w-0 flex-col">
          <HomePhones {devices} sharing={status?.running ?? true} hint="Add one after your first folder." />
        </div>
        {#if recentHistory.length === 0}
          <section class="card flex min-w-0 flex-col items-center justify-center gap-2 text-center">
            {@render nothingPlayed()}
          </section>
        {:else}
          {@render earlierList()}
        {/if}
      {:else}
        {#if latest}
          <section class="relative flex min-w-0 flex-col justify-between gap-6 overflow-hidden rounded-xl bg-text-primary p-7 text-bg-raised {status?.running === false ? 'grayscale' : ''}">
            {#if historyThumbs[latest.video_path]}
              <img src={historyThumbs[latest.video_path]} alt="" class="absolute inset-0 h-full w-full object-cover" />
              <div class="absolute inset-0 bg-text-primary/50"></div>
            {/if}
            <h2 class="relative text-base">Recently played</h2>
            <div class="relative flex items-end gap-5">
              <div class="min-w-0 flex-1">
                <p class="line-clamp-2 text-xl font-medium tracking-tight break-words" title={title(latest.video_name)}>{title(latest.video_name)}</p>
                <p class="mt-2 text-base">
                  {latest.duration_secs ? `${length(latest.duration_secs)}, ${progressPercent(latest.progress_secs, latest.duration_secs)}% watched. ` : ''}{ago(latest.watched_at)}
                </p>
              </div>
              <a class="btn hero-play" href={play(latest.video_path)} aria-label="Play {title(latest.video_name)}"><Play size={18} strokeWidth={1.75} />Play</a>
            </div>
          </section>
        {:else}
          <section class="card row-span-2 flex min-w-0 flex-col items-center justify-center gap-2 text-center">
            {@render nothingPlayed()}
            <a class="btn mt-3" href="/library">Open library</a>
          </section>
        {/if}

        <HomePhones {devices} sharing={status?.running ?? true} hint="Add one to watch on it." />

        {#if latest}
          {@render earlierList()}
        {/if}

        <div class="grid min-w-0 grid-cols-2 grid-rows-2 gap-5">
          {#each tiles as tile (tile.label)}
            <a href={tile.href} class="card flex min-w-0 flex-col justify-between gap-3 text-text-primary no-underline hover:bg-bg-hover">
              <span class="flex items-start justify-between gap-2 text-sm text-text-secondary">
                {tile.label}<ArrowUpRight size={18} strokeWidth={1.75} class="shrink-0" />
              </span>
              <span class="min-w-0">
                <span class="block truncate text-lg font-medium tracking-tight min-[1200px]:text-xl">{tile.value}</span>
                <span class="block truncate text-sm text-text-secondary" title={tile.note}>{tile.note}</span>
              </span>
            </a>
          {/each}
        </div>
      {/if}
    </div>
  {/if}
</PageShell>
</div>

<style>
  .home {
    display: contents;
  }
  /* The heading already says whether sharing is on. */
  .home :global(header a[href='/']) {
    display: none;
  }
  .home :global(header h1) {
    font-weight: 500;
  }
  .home.on :global(header h1)::after,
  .home.off :global(header h1)::after {
    content: '';
    display: inline-block;
    width: 12px;
    height: 12px;
    margin-left: 16px;
    border-radius: 50%;
    vertical-align: 4px;
  }
  .home.on :global(header h1)::after {
    background: var(--color-copper);
  }
  .home.off :global(header h1)::after {
    border: 1.5px solid var(--color-text-secondary);
  }
  .hero-play,
  .hero-play:hover {
    background: rgb(255 255 255 / 0.2);
    box-shadow: inset 0 0 0 1px rgb(255 255 255 / 0.42);
    backdrop-filter: blur(18px);
    color: var(--color-bg-raised);
  }
  .hero-play:hover {
    background: rgb(255 255 255 / 0.32);
  }
</style>
