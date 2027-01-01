<script lang="ts">
  import { latestOnly } from '$lib/utils/latest';
  import { onMount } from 'svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import VideoCard from '$lib/components/VideoCard.svelte';
  import VideoMenu from '$lib/components/VideoMenu.svelte';
  import LibraryDropdown from '$lib/components/LibraryDropdown.svelte';
  import LibrarySearch from '$lib/components/LibrarySearch.svelte';
  import { createFavorites, videoTitle, shortDate, playerHref } from '$lib/components/libraryShared.svelte';
  import { ChevronLeft, ChevronRight, Folder, FolderPlus, Film, X } from 'lucide-svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/stores';
  import { formatBytes } from '$lib/utils/format';
  import { open } from '@tauri-apps/plugin-dialog';
  import {
    scanLibrary, queryIndexedLibrary, getThumbnail, openWithPlayer,
    getLibraryFolders, getSubfolders, listDrives, mountDrive, addVideoFolder,
    type IndexedMedia, type PaginatedIndexedLibrary, type ScanResult, type LibraryFolderInfo, type LibrarySubfolder, type DriveInfo
  } from '$lib/api/tauri';
  import { watchSession } from '$lib/stores/watchSession.svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';

  /**
   * Picker mode: the user arrived here via Watch Together's "Choose from
   * library" button, sent to pick a video for a specific session. The
   * session id/name ride in the query string — the same cross-page pattern
   * `/player` uses for `path`/`name` — while the session itself (and the
   * attach action below) stays in the shared `watchSession` store.
   */
  let pickForSessionId = $derived($page.url.searchParams.get('pickForSession'));
  let pickSessionName = $derived(
    $page.url.searchParams.get('pickSessionName') || watchSession.current?.name || 'the session'
  );
  let pickerMode = $derived(!!pickForSessionId);

  function exitPickerMode() {
    goto('/library');
  }

  function openMedia(entry: IndexedMedia) {
    // Check if the file's library folder is inaccessible
    const folder = folders.find(f => f.path === entry.library_folder);
    if (folder && !folder.accessible) {
      tryMountFolder(folder);
      return;
    }

    // In picker mode, a plain left-click attaches the video to the session
    // instead of playing it locally — the exact same action the right-click
    // "Watch together" context-menu item performs.
    if (pickerMode && entry.media_type === 'video') {
      watchTogether(entry);
      return;
    }

    if (entry.media_type === 'video' || entry.media_type === 'audio') {
      goto(playerHref(entry.path, entry.name));
    } else {
      openWithPlayer(entry.path).catch((e) => { console.error('Open failed:', e); toast.show("Couldn't open the file.", 'error'); });
    }
  }

  // Right-click and "More" menu
  let ctxMenu = $state<{ x: number; y: number; entry: IndexedMedia } | null>(null);
  const favorites = createFavorites();

  /** Picker mode and the menu both send a video into the party. */
  async function watchTogether(entry: IndexedMedia) {
    const session = await watchSession.watchTogether(entry.path, entry.name);
    if (session) goto('/watchtogether');
    else toast.show(friendlyError(watchSession.error, "Couldn't start the party."), 'error');
  }

  // State
  let loading = $state(true);
  let scanning = $state(false);
  let scanResult = $state<ScanResult | null>(null);
  let scans = $state(0);
  let errorMsg = $state('');
  let result = $state<PaginatedIndexedLibrary>({ items: [], total: 0, page: 1, page_size: 12, total_pages: 1 });
  let searchQuery = $state('');
  let sortBy = $state('Name');
  let activeFilter = $state('All');
  let currentPage = $state(1);
  const pageSize = 12;

  // Folder browsing state
  let folders = $state<LibraryFolderInfo[]>([]);
  let selectedFolder = $state<string | null>(null);
  let foldersLoading = $state(false);

  // Subfolder browsing
  let browsingPath = $state<string | null>(null); // current path we're browsing into
  let subfolders = $state<LibrarySubfolder[]>([]);
  let subfolderLoading = $state(false);

  // Breadcrumb segments derived from browsingPath relative to selectedFolder
  let breadcrumbs = $derived.by(() => {
    if (!browsingPath || !selectedFolder) return [];
    const rel = browsingPath.startsWith(selectedFolder)
      ? browsingPath.slice(selectedFolder.length).replace(/^\//, '')
      : '';
    if (!rel) return [];
    const parts = rel.split('/').filter(Boolean);
    const crumbs: { name: string; path: string }[] = [];
    let accum = selectedFolder;
    for (const part of parts) {
      accum = accum + '/' + part;
      crumbs.push({ name: part, path: accum });
    }
    return crumbs;
  });

  // Mount state
  let drives = $state<DriveInfo[]>([]);
  let mountDialog = $state<{ folderPath: string; device: DriveInfo; step: 'confirm' } | null>(null);
  let mountError = $state('');
  let mounting = $state(false);

  async function tryMountFolder(folder: LibraryFolderInfo) {
    // Find which drive this folder is on
    if (drives.length === 0) {
      try { drives = await listDrives(); } catch { return; }
    }

    // Find an unmounted drive whose device path could contain this folder
    const unmounted = drives.filter(d => !d.is_mounted);
    if (unmounted.length === 1) {
      // Only one unmounted drive — try mounting it directly
      await doMount(folder.path, unmounted[0]);
    } else if (unmounted.length > 1) {
      // Multiple unmounted — show confirm dialog with first candidate
      // Try to match by checking if any previously-mounted path prefix matches
      const candidate = unmounted[0];
      mountDialog = { folderPath: folder.path, device: candidate, step: 'confirm' };
    } else {
      mountError = 'No drive is waiting to be connected. Plug it in and try again.';
    }
  }

  async function doMount(folderPath: string, drive: DriveInfo) {
    mounting = true;
    mountError = '';
    try {
      await mountDrive(drive.device);
      // Refresh everything
      drives = await listDrives();
      await loadFolders();
      mountDialog = null;
      // If we were viewing this folder, refresh
      if (selectedFolder === folderPath) {
        await fetchPage();
      }
    } catch (e) {
      mountError = "Couldn't connect the drive. Open it in your file manager, then it shows up here.";
    } finally {
      mounting = false;
    }
  }

  const sortOptions = [
    { value: 'Name', label: 'By name' },
    { value: 'Size', label: 'By size' },
    { value: 'Date Modified', label: 'By date changed' },
    { value: 'Type', label: 'By type' },
  ];
  const filters = [
    { value: 'All', label: 'All types' },
    ...['Videos', 'Audio', 'Images', 'Other'].map((f) => ({ value: f, label: f })),
  ];

  // Thumbnail cache: path -> data URL (capped to prevent memory bloat)
  const MAX_THUMB_CACHE = 100;
  let thumbCache = $state<Record<string, string>>({});
  let thumbCacheKeys = $state<string[]>([]);

  async function loadThumbnails(items: IndexedMedia[]) {
    const toLoad = items.filter(i => i.thumbnail_path && !thumbCache[i.thumbnail_path]);
    if (toLoad.length === 0) return;
    const results = await Promise.allSettled(
      toLoad.map(async (item) => {
        const dataUrl = await getThumbnail(item.thumbnail_path!);
        return { key: item.thumbnail_path!, dataUrl };
      })
    );
    const newCache: Record<string, string> = { ...thumbCache };
    const newKeys = [...thumbCacheKeys];
    for (const r of results) {
      if (r.status === 'fulfilled') {
        newCache[r.value.key] = r.value.dataUrl;
        newKeys.push(r.value.key);
      }
    }
    // Evict oldest entries if cache exceeds limit
    while (newKeys.length > MAX_THUMB_CACHE) {
      const evicted = newKeys.shift()!;
      delete newCache[evicted];
    }
    thumbCache = newCache;
    thumbCacheKeys = newKeys;
  }

  // Debounce search
  let searchTimeout: ReturnType<typeof setTimeout>;
  function onSearchInput(value: string) {
    searchQuery = value;
    clearTimeout(searchTimeout);
    searchTimeout = setTimeout(() => {
      currentPage = 1;
      fetchPage();
    }, 300);
  }

  // Load folders
  async function loadFolders() {
    foldersLoading = true;
    try {
      folders = await getLibraryFolders();
    } catch (e) {
      console.error('Failed to load folders:', e);
      folders = [];
    } finally {
      foldersLoading = false;
    }
  }

  // Select a root library folder
  function selectFolder(folderPath: string | null) {
    selectedFolder = folderPath;
    browsingPath = folderPath;
    currentPage = 1;
    if (folderPath) {
      loadSubfolders(folderPath);
    } else {
      subfolders = [];
    }
    fetchPage();
  }

  // Browse into a subfolder
  function browseTo(path: string) {
    browsingPath = path;
    currentPage = 1;
    loadSubfolders(path);
    fetchPage();
  }

  async function loadSubfolders(path: string) {
    subfolderLoading = true;
    try {
      subfolders = await getSubfolders(path);
    } catch {
      subfolders = [];
    } finally {
      subfolderLoading = false;
    }
  }

  // Fetch from indexed DB
  const startFetch = latestOnly();

  async function fetchPage() {
    const isLatest = startFetch();
    loading = true;
    errorMsg = '';
    try {
      const fetched = await queryIndexedLibrary({
        page: currentPage,
        page_size: pageSize,
        sort_by: sortBy,
        filter: activeFilter === 'All' ? undefined : activeFilter,
        search: searchQuery.trim() || undefined,
        folder: browsingPath || selectedFolder || undefined,
      });
      if (!isLatest()) return;
      result = fetched;
    } catch (e) {
      if (!isLatest()) return;
      errorMsg = friendlyError(e);
      result = { items: [], total: 0, page: 1, page_size: pageSize, total_pages: 1 };
    } finally {
      if (isLatest()) loading = false;
    }
    // Load thumbnails in background
    if (result.items.length > 0) {
      loadThumbnails(result.items);
    }
  }

  // Scan library folders into DB
  async function doScan() {
    scanning = true;
    scanResult = null;
    errorMsg = '';
    try {
      scanResult = await scanLibrary();
      scans += 1;
      // Refresh folders and current view
      await loadFolders();
      currentPage = 1;
      await fetchPage();
    } catch (e) {
      errorMsg = friendlyError(e);
    } finally {
      scanning = false;
    }
  }

  // Open the OS folder picker, add the chosen folder to the library (the
  // same add_video_folder command browser/+page.svelte calls), then run the
  // same scan it triggers on add — so the empty state alone can get a
  // library going without a trip to the Browser or Settings pages.
  let addingFolder = $state(false);

  async function pickFolder(): Promise<string | null> {
    const result = await open({ directory: true, multiple: false, title: 'Choose a folder to add to your library' });
    return Array.isArray(result) ? (result[0] ?? null) : result;
  }

  async function pickAndAddFolder() {
    addingFolder = true;
    errorMsg = '';
    try {
      const selected = await pickFolder();
      if (!selected) return; // user cancelled
      await addVideoFolder(selected);
      await doScan();
    } catch (e) {
      errorMsg = friendlyError(e);
    } finally {
      addingFolder = false;
    }
  }

  function setFilter(f: string) {
    activeFilter = f;
    currentPage = 1;
    fetchPage();
  }

  function setSort(s: string) {
    sortBy = s;
    currentPage = 1;
    fetchPage();
  }

  function goToPage(p: number) {
    if (p < 1 || p > result.total_pages) return;
    currentPage = p;
    fetchPage();
  }

  function details(entry: IndexedMedia): string {
    const folder = entry.library_folder?.split('/').filter(Boolean).pop();
    const ext = entry.name.includes('.') ? entry.name.split('.').pop()!.toUpperCase() : '';
    return [[folder, shortDate(entry.modified_at)].filter(Boolean).join(', '), formatBytes(entry.size), ext].filter(Boolean).join(' · ');
  }

  let folderOptions = $derived([
    { value: '', label: 'All folders' },
    ...folders.map((f) => ({
      value: f.path,
      label: f.name,
      note: f.file_count.toLocaleString('en-US'),
      warning: f.accessible ? undefined : 'Drive not connected',
    })),
  ]);
  let unavailable = $derived(folders.filter((f) => !f.accessible));

  let emptyLibrary = $derived(!loading && result.total === 0 && activeFilter === 'All' && !searchQuery && !selectedFolder && !errorMsg);

  function chooseFolder(path: string) {
    const folder = folders.find((f) => f.path === path);
    if (folder && !folder.accessible) tryMountFolder(folder);
    else selectFolder(path || null);
  }

  function closeMountDialog() {
    mountDialog = null;
    mountError = '';
  }

  const focusOnMount = (node: HTMLElement) => node.focus();

  function pageNumbers(current: number, total: number): (number | '...')[] {
    if (total <= 7) return Array.from({ length: total }, (_, i) => i + 1);
    const pages: (number | '...')[] = [1];
    if (current > 3) pages.push('...');
    for (let i = Math.max(2, current - 1); i <= Math.min(total - 1, current + 1); i++) {
      pages.push(i);
    }
    if (current < total - 2) pages.push('...');
    pages.push(total);
    return pages;
  }

  onMount(() => {
    loadFolders();
    fetchPage();
    favorites.load();
  });
</script>

<svelte:window onkeydown={(e) => e.key === 'Escape' && mountDialog && closeMountDialog()} />

<PageShell title="Library">
  {#snippet top()}
    <LibrarySearch value={searchQuery} oninput={onSearchInput} version={scans} />
  {/snippet}

  <!-- Picker mode banner: sent here from Watch together to pick a video -->
  {#if pickerMode}
    <div data-testid="library-picker-banner" class="card flex items-center gap-3 !py-3">
      <span class="dot"></span>
      <span class="min-w-0 flex-1 text-sm">Pick a video for <strong class="font-medium">{pickSessionName}</strong>. Click any video to add it.</span>
      <button type="button" data-testid="library-picker-cancel-btn" class="btn-quiet" onclick={exitPickerMode}>Cancel</button>
    </div>
  {/if}

  <!-- Filters, count and folder actions -->
  <div class="flex shrink-0 flex-wrap items-center gap-x-6 gap-y-2">
    {#if folders.length > 0}
      <LibraryDropdown name="Folder" value={selectedFolder ?? ''} options={folderOptions} onchange={chooseFolder} />
    {/if}
    <LibraryDropdown name="Type" value={activeFilter} options={filters} onchange={setFilter} />
    <LibraryDropdown name="Sort" value={sortBy} options={sortOptions} onchange={setSort} />
    {#if !loading}
      <span class="text-base text-text-secondary">{result.total.toLocaleString('en-US')} item{result.total !== 1 ? 's' : ''}</span>
    {/if}
    <div class="ml-auto flex items-center gap-3">
      <button type="button" class="btn-quiet" onclick={doScan} disabled={scanning}>{scanning ? 'Scanning' : 'Scan'}</button>
      {#if !emptyLibrary}
        <button type="button" class="btn" onclick={pickAndAddFolder} disabled={addingFolder || scanning}>Add a folder</button>
      {/if}
    </div>
  </div>

  {#if scanResult}
    <div class="card flex items-center gap-3 !py-3" role="status">
      <span class="min-w-0 flex-1 text-sm">
        Scan finished. {scanResult.scanned.toLocaleString('en-US')} files: {scanResult.added} new, {scanResult.updated} changed, {scanResult.removed} removed.
      </span>
      <button type="button" class="btn-quiet" onclick={() => (scanResult = null)}>Dismiss</button>
    </div>
  {/if}

  {#if errorMsg}
    <div class="card flex items-center gap-3 !py-3" role="alert">
      <p class="min-w-0 flex-1 text-sm text-error">{errorMsg}</p>
      <button type="button" class="btn" onclick={fetchPage}>Try again</button>
    </div>
  {/if}

  {#each unavailable as folder (folder.path)}
    <div class="card flex items-center gap-3 !py-3">
      <p class="min-w-0 flex-1 truncate text-sm text-warning" title={folder.path}>{folder.name} is on a drive that isn't connected.</p>
      <button type="button" class="btn" onclick={() => tryMountFolder(folder)} disabled={mounting}>Connect drive</button>
    </div>
  {/each}

  {#if mountError && !mountDialog}
    <div class="card flex items-center gap-3 !py-3" role="alert">
      <span class="min-w-0 flex-1 text-sm text-error">{mountError}</span>
      <button type="button" class="btn-quiet" onclick={() => (mountError = '')}>Dismiss</button>
    </div>
  {/if}

  <!-- Where you are inside a folder -->
  {#if selectedFolder && breadcrumbs.length > 0}
    <nav aria-label="Folder path" class="flex shrink-0 flex-wrap items-center gap-1 text-sm">
      <button type="button" class="btn-quiet" onclick={() => browseTo(selectedFolder!)}>
        {folders.find((f) => f.path === selectedFolder)?.name || selectedFolder.split('/').pop()}
      </button>
      {#each breadcrumbs as crumb, i (crumb.path)}
        <ChevronRight size={18} strokeWidth={1.75} class="text-text-secondary" />
        {#if i < breadcrumbs.length - 1}
          <button type="button" class="btn-quiet" onclick={() => browseTo(crumb.path)}>{crumb.name}</button>
        {:else}
          <span class="max-w-[280px] truncate px-3 font-medium" title={crumb.name}>{crumb.name}</span>
        {/if}
      {/each}
    </nav>
  {/if}

  {#if subfolders.length > 0 && !searchQuery}
    <div class="grid shrink-0 grid-cols-[repeat(auto-fill,minmax(200px,1fr))] gap-3">
      {#each subfolders as sub (sub.path)}
        <button type="button" onclick={() => browseTo(sub.path)} class="flex min-w-0 cursor-pointer items-center gap-3 rounded-xl border-0 bg-bg-surface px-5 py-3 text-left hover:bg-bg-hover">
          <Folder size={20} strokeWidth={1.75} class="shrink-0 text-text-secondary" />
          <span class="min-w-0 flex-1">
            <span class="block truncate text-sm font-medium" title={sub.name}>{sub.name}</span>
            <span class="block text-xs text-text-secondary">{sub.file_count.toLocaleString('en-US')} file{sub.file_count !== 1 ? 's' : ''}</span>
          </span>
        </button>
      {/each}
    </div>
  {/if}

  {#if loading}
    <div class="grid shrink-0 grid-cols-[repeat(auto-fill,minmax(230px,1fr))] gap-x-5 gap-y-[22px]" aria-busy="true" aria-label="Loading">
      {#each Array(8) as _}<div class="aspect-[5/3] rounded-[18px] bg-bg-surface"></div>{/each}
    </div>

  {:else if emptyLibrary}
    <EmptyState title="Your library is empty" body="Add a folder from this computer to watch its videos here and on your phone." icon={Film}>
      <button type="button" class="btn-primary" onclick={pickAndAddFolder} disabled={addingFolder || scanning}>
        <FolderPlus size={18} strokeWidth={1.75} />{addingFolder ? (scanning ? 'Scanning' : 'Adding folder') : 'Add a folder'}
      </button>
    </EmptyState>

  {:else if result.items.length === 0 && !errorMsg}
    <p class="py-16 text-center text-sm text-text-secondary">{selectedFolder ? 'Nothing matches in this folder.' : 'Nothing matches.'}</p>

  {:else}
    <div class="grid shrink-0 grid-cols-[repeat(auto-fill,minmax(230px,1fr))] gap-x-5 gap-y-[22px]">
      {#each result.items as entry (entry.id)}
        {@const entryFolder = folders.find((f) => f.path === entry.library_folder)}
        {@const playable = entry.media_type === 'video' || entry.media_type === 'audio'}
        <VideoCard
          title={videoTitle(entry.name)}
          details={details(entry)}
          thumb={entry.thumbnail_path ? thumbCache[entry.thumbnail_path] : undefined}
          mediaType={entry.media_type}
          warning={entryFolder && !entryFolder.accessible ? 'Drive not connected' : undefined}
          favorite={favorites.has(entry.id)}
          onfavorite={playable ? () => favorites.toggle(entry.id) : undefined}
          onopen={() => openMedia(entry)}
          onmore={(x, y) => (ctxMenu = { x, y, entry })}
        />
      {/each}
    </div>

    {#if result.total_pages > 1}
      <nav aria-label="Pages" class="flex shrink-0 flex-wrap items-center justify-center gap-1 pb-2">
        <button type="button" class="btn-icon disabled:cursor-default disabled:opacity-30" aria-label="Previous page" disabled={currentPage <= 1} onclick={() => goToPage(currentPage - 1)}>
          <ChevronLeft size={18} strokeWidth={1.75} />
        </button>
        {#each pageNumbers(currentPage, result.total_pages) as pg}
          {#if pg === '...'}
            <span class="px-2 text-sm text-text-secondary">...</span>
          {:else}
            <button type="button" class="btn-icon text-sm {pg === currentPage ? 'bg-bg-raised !text-text-primary font-medium' : ''}" aria-current={pg === currentPage ? 'page' : undefined} onclick={() => goToPage(pg as number)}>{pg}</button>
          {/if}
        {/each}
        <button type="button" class="btn-icon disabled:cursor-default disabled:opacity-30" aria-label="Next page" disabled={currentPage >= result.total_pages} onclick={() => goToPage(currentPage + 1)}>
          <ChevronRight size={18} strokeWidth={1.75} />
        </button>
        <span class="ml-3 text-xs text-text-secondary">
          {(result.page - 1) * result.page_size + 1} to {Math.min(result.page * result.page_size, result.total)} of {result.total.toLocaleString('en-US')}
        </span>
      </nav>
    {/if}
  {/if}
</PageShell>

{#if mountDialog}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && closeMountDialog()}>
    <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="mount-title">
      <div class="flex items-center justify-between gap-3">
        <h2 id="mount-title" class="text-lg font-medium">Connect this drive?</h2>
        <button type="button" class="btn-icon" aria-label="Close dialog" onclick={closeMountDialog}><X size={18} strokeWidth={1.75} /></button>
      </div>
      <p class="mt-3 text-sm text-text-secondary">
        {mountDialog.folderPath.split('/').filter(Boolean).pop()} is on a drive that isn't connected.
        This connects {mountDialog.device.name} ({mountDialog.device.device}).
      </p>
      {#if mountError}<p class="mt-3 text-sm text-error" role="alert">{mountError}</p>{/if}
      <div class="mt-6 flex gap-3">
        <button type="button" class="btn-primary" disabled={mounting} onclick={() => doMount(mountDialog!.folderPath, mountDialog!.device)}>{mounting ? 'Connecting' : 'Connect drive'}</button>
        <button type="button" class="btn" use:focusOnMount onclick={closeMountDialog}>Not now</button>
      </div>
    </div>
  </div>
{/if}

{#if ctxMenu}
  {@const entry = ctxMenu.entry}
  <VideoMenu
    x={ctxMenu.x}
    y={ctxMenu.y}
    video={{ id: entry.id, path: entry.path, name: entry.name, mediaType: entry.media_type }}
    onplay={() => openMedia(entry)}
    onclose={() => (ctxMenu = null)}
  />
{/if}
