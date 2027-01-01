<script lang="ts">
  import { driveForPath } from '$lib/utils/drives';
  import { onMount } from 'svelte';
  import {
    Folder, FolderOpen, File, SquarePlay, Image, Music, FileText, FileCode, FileArchive,
    ChevronRight, ChevronLeft, ChevronDown, ChevronUp, House, LayoutGrid, AlignLeft, ArrowUp,
    Database, Download, RotateCw, Check, X, CircleAlert
  } from 'lucide-svelte';
  import { listFolderContents, listDrives, mountDrive, getSettings, addVideoFolder, removeVideoFolder, scanLibrary, listLibraryContents, getLibraryFolders, type FileEntry, type DriveInfo, type LibraryEntry } from '$lib/api/tauri';
  import PageShell from '$lib/components/PageShell.svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';
  import { formatBytes, formatChanged } from '$lib/utils/format';

  // =============================================================================
  // State
  // =============================================================================

  let viewMode: 'grid' | 'list' = $state('list');
  let searchQuery = $state('');
  let sideError = $state('');
  let libraryError = $state('');
  // Shared folders the computer cannot read right now.
  let missing = $state(new Set<string>());
  let loading = $state(false);
  let error = $state('');
  let selectedPath = $state<string | null>(null);

  let currentPath = $state('');
  let homePath = $state('/home');
  let entries = $state<FileEntry[]>([]);
  let backStack = $state<string[]>([]);
  let forwardStack = $state<string[]>([]);
  let videoFolders = $state<string[]>([]);
  let drives = $state<DriveInfo[]>([]);

  // Library view state
  let libraryMode = $state(false);
  let libraryEntries = $state<LibraryEntry[]>([]);
  let libraryLoading = $state(false);
  let librarySearch = $state('');
  let libraryFilteredEntries = $derived(
    librarySearch
      ? libraryEntries.filter(e => e.name.toLowerCase().includes(librarySearch.toLowerCase()))
      : libraryEntries
  );

  async function loadLibrary() {
    libraryMode = true;
    libraryLoading = true;
    librarySearch = '';
    libraryError = '';
    try {
      libraryEntries = await listLibraryContents();
    } catch (e) {
      libraryError = friendlyError(e, 'The shared files could not be loaded.');
      libraryEntries = [];
    } finally {
      libraryLoading = false;
    }
  }

  function exitLibraryMode() {
    libraryMode = false;
  }

  // Mount dialog state
  let mountDialog = $state<{ device: DriveInfo; step: 'confirm' | 'mounting' } | null>(null);
  let mountError = $state('');

  // Context menu state
  let contextMenu = $state<{ x: number; y: number; entry: FileEntry } | null>(null);

  // Derived: set of video folder paths for quick lookup
  let videoFolderSet = $derived(new Set(videoFolders));

  function isInLibrary(path: string): boolean {
    return videoFolderSet.has(path);
  }

  function libraryFolderFor(entry: FileEntry): string {
    return entry.is_dir ? entry.path : currentPath;
  }

  // Sort state
  let sortBy = $state<'name' | 'size' | 'modified'>('name');
  let sortAsc = $state(true);

  let breadcrumbs = $derived(buildBreadcrumbs(currentPath));
  let filteredEntries = $derived(sortEntries(
    searchQuery
      ? entries.filter(e => e.name.toLowerCase().includes(searchQuery.toLowerCase()))
      : entries
  ));
  let statusText = $derived(buildStatusText(filteredEntries));

  // =============================================================================
  // Navigation
  // =============================================================================

  async function navigateTo(path: string, pushHistory = true) {
    libraryMode = false;
    loading = true;
    error = '';
    selectedPath = null;
    try {
      const list = await listFolderContents(path);
      if (pushHistory && currentPath && currentPath !== path) {
        backStack = [...backStack, currentPath];
        forwardStack = [];
      }
      currentPath = path;
      entries = list;
      searchQuery = '';
    } catch (e) {
      const err = String(e);
      if (err.includes('PATH_NOT_FOUND')) {
        // Path doesn't exist — likely on an unmounted drive
        // Try to find matching unmounted drive and offer to mount
        const matchingDrive = driveForPath(drives, path);
        if (matchingDrive) {
          handleDriveClick(matchingDrive);
        } else {
          // Refresh drives and try to find the right one
          try { drives = await listDrives(); } catch {}
          error = `${path.split('/').filter(Boolean).pop() || path} can’t be opened. Its drive may not be connected. Check Drives on the left.`;
        }
        entries = [];
      } else {
        error = friendlyError(e, 'This folder could not be opened.');
        entries = [];
      }
    } finally {
      loading = false;
    }
  }

  function handleEntryClick(entry: FileEntry) {
    if (entry.is_dir) {
      navigateTo(entry.path);
    } else {
      selectedPath = entry.path;
    }
  }

  function handleEntryDblClick(entry: FileEntry) {
    if (entry.is_dir) {
      navigateTo(entry.path);
    }
  }

  function goUp() {
    if (!currentPath || currentPath === '/') return;
    const parent = currentPath.replace(/\/[^/]+\/?$/, '') || '/';
    navigateTo(parent);
  }

  function goBack() {
    if (backStack.length === 0) return;
    const prev = backStack[backStack.length - 1];
    backStack = backStack.slice(0, -1);
    forwardStack = [...forwardStack, currentPath];
    navigateTo(prev, false);
  }

  function goForward() {
    if (forwardStack.length === 0) return;
    const next = forwardStack[forwardStack.length - 1];
    forwardStack = forwardStack.slice(0, -1);
    backStack = [...backStack, currentPath];
    navigateTo(next, false);
  }

  function goToBreadcrumb(index: number) {
    if (index === 0) {
      navigateTo('/');
    } else {
      const parts = splitPathSegments(currentPath);
      const targetPath = '/' + parts.slice(0, index).join('/');
      navigateTo(targetPath);
    }
  }

  // =============================================================================
  // Library management
  // =============================================================================

  async function addToLibrary(folderPath: string) {
    try {
      videoFolders = await addVideoFolder(folderPath);
      if (libraryMode) libraryEntries = await listLibraryContents();
      // Index the new folder in background
      scanLibrary().catch(e => console.error('Scan after add failed:', e));
      toast.show('Folder shared with your phones');
      loadAccess();
    } catch (e) {
      toast.show(friendlyError(e, 'The folder could not be shared.'), 'error');
    }
    contextMenu = null;
  }

  async function removeFromLibrary(folderPath: string) {
    contextMenu = null;
    try {
      videoFolders = await removeVideoFolder(folderPath);
      if (libraryMode) libraryEntries = await listLibraryContents();
      // Re-index to remove stale entries
      scanLibrary().catch(e => console.error('Scan after remove failed:', e));
      toast.show('Stopped sharing the folder');
    } catch (e) {
      toast.show(friendlyError(e, 'The folder could not be removed.'), 'error');
    }
  }

  async function loadAccess() {
    try {
      const list = await getLibraryFolders();
      missing = new Set(list.filter(f => !f.accessible).map(f => f.path));
    } catch {
      missing = new Set();
    }
  }

  function openContextMenu(e: MouseEvent, entry: FileEntry) {
    e.preventDefault();
    selectedPath = entry.path;
    // Keep the menu inside the window.
    contextMenu = { x: Math.min(e.clientX, innerWidth - 270), y: Math.min(e.clientY, innerHeight - 180), entry };
  }

  function closeContextMenu() {
    contextMenu = null;
  }

  // =============================================================================
  // Drive mounting
  // =============================================================================

  function handleDriveClick(drive: DriveInfo) {
    if (drive.is_mounted && drive.mount_point) {
      navigateTo(drive.mount_point);
    } else {
      // Open mount dialog
      mountDialog = { device: drive, step: 'confirm' };
      mountError = '';
    }
  }

  async function attemptMount() {
    if (!mountDialog) return;
    const drive = mountDialog.device;
    mountDialog = { device: drive, step: 'mounting' };
    mountError = '';
    try {
      const mp = await mountDrive(drive.device);
      // Refresh drives list
      drives = await listDrives();
      mountDialog = null;
      // Navigate to the newly mounted drive
      await navigateTo(mp);
    } catch (e) {
      mountDialog = { device: drive, step: 'confirm' };
      mountError = 'This drive could not be connected here. Connect it in your file manager and it will show up.';
    }
  }

  function toggleSort(column: 'name' | 'size' | 'modified') {
    if (sortBy === column) {
      sortAsc = !sortAsc;
    } else {
      sortBy = column;
      sortAsc = true;
    }
  }

  // =============================================================================
  // Helpers
  // =============================================================================

  function sortEntries(items: FileEntry[]): FileEntry[] {
    const dirs = items.filter(e => e.is_dir);
    const files = items.filter(e => !e.is_dir);

    const compare = (a: FileEntry, b: FileEntry) => {
      let result = 0;
      if (sortBy === 'name') {
        result = a.name.toLowerCase().localeCompare(b.name.toLowerCase());
      } else if (sortBy === 'size') {
        result = a.size - b.size;
      } else if (sortBy === 'modified') {
        result = (a.modified || '').localeCompare(b.modified || '');
      }
      return sortAsc ? result : -result;
    };

    dirs.sort(compare);
    files.sort(compare);
    return [...dirs, ...files];
  }

  // Windows-safe path splitting: handles both `/` and `\` separators and
  // strips a leading `\\?\` long-path prefix before the path is shown to
  // the user (breadcrumbs). `path.split('/')` alone breaks on Windows paths.
  function splitPathSegments(path: string): string[] {
    const stripped = path.replace(/^\\\\\?\\/, '');
    return stripped.split(/[\\/]/).filter(Boolean);
  }

  function buildBreadcrumbs(path: string): string[] {
    if (!path) return ['/'];
    const parts = splitPathSegments(path);
    return ['/', ...parts];
  }

  function buildStatusText(items: FileEntry[]): string {
    const dirs = items.filter(e => e.is_dir).length;
    const files = items.filter(e => !e.is_dir).length;
    const totalSize = items.filter(e => !e.is_dir).reduce((sum, e) => sum + e.size, 0);
    const parts = [];
    if (dirs > 0) parts.push(`${dirs} folder${dirs !== 1 ? 's' : ''}`);
    if (files > 0) parts.push(`${files} file${files !== 1 ? 's' : ''}`);
    if (totalSize > 0) parts.push(formatBytes(totalSize));
    return parts.join(', ') || 'Empty folder';
  }

  const folderName = (path: string) => splitPathSegments(path).pop() || path;
  const focusMe = (node: HTMLElement) => node.focus();

  function getFileIcon(entry: FileEntry) {
    if (entry.is_dir) return Folder;
    const mime = entry.mime_type || '';
    const name = entry.name.toLowerCase();
    if (mime.startsWith('video/')) return SquarePlay;
    if (mime.startsWith('image/')) return Image;
    if (mime.startsWith('audio/')) return Music;
    if (mime.startsWith('text/')) return FileText;
    if (name.endsWith('.zip') || name.endsWith('.tar') || name.endsWith('.gz') || name.endsWith('.7z') || name.endsWith('.rar')) return FileArchive;
    if (name.endsWith('.js') || name.endsWith('.ts') || name.endsWith('.py') || name.endsWith('.rs') || name.endsWith('.json') || name.endsWith('.html') || name.endsWith('.css') || name.endsWith('.sh')) return FileCode;
    if (mime.includes('pdf') || mime.includes('document')) return FileText;
    return File;
  }

  function getFileType(entry: FileEntry): string {
    if (entry.is_dir) return 'Folder';
    const mime = entry.mime_type || '';
    if (mime.startsWith('video/')) return 'Video';
    if (mime.startsWith('image/')) return 'Image';
    if (mime.startsWith('audio/')) return 'Audio';
    if (mime.startsWith('text/')) return 'Text';
    if (mime.includes('pdf')) return 'PDF';
    const ext = entry.name.split('.').pop()?.toUpperCase();
    return ext ? `${ext} File` : 'File';
  }

  function isHidden(name: string): boolean {
    return name.startsWith('.');
  }

  // =============================================================================
  // Lifecycle
  // =============================================================================

  async function loadSide() {
    sideError = '';
    try {
      const [settings, driveList] = await Promise.all([getSettings(), listDrives()]);
      videoFolders = settings.video_folders;
      drives = driveList;
    } catch (e) {
      sideError = friendlyError(e, 'Folders and drives could not be loaded.');
    }
    loadAccess();
  }

  onMount(async () => {
    await loadSide();

    homePath = await import('@tauri-apps/api/path').then(p => p.homeDir()).catch(() => '/home');
    // Try video folders in order; skip unmounted ones, fall back to home
    let startPath = homePath;
    for (const folder of videoFolders) {
      try {
        await listFolderContents(folder);
        startPath = folder;
        break;
      } catch {
        // Folder inaccessible (unmounted), try next
      }
    }
    await navigateTo(startPath);
  });
</script>

<svelte:window
  onkeydown={(e) => {
    if (e.key !== 'Escape') return;
    closeContextMenu();
    if (mountDialog && mountDialog.step !== 'mounting') mountDialog = null;
  }}
/>

{#snippet place(label: string, Icon: any, active: boolean, onclick: () => void, sub: string = '', hint: string = '')}
  <button class="flex min-h-[44px] w-full min-w-0 cursor-pointer items-center gap-3 rounded-md border-0 px-3 py-1 text-left text-base text-text-primary {active ? 'bg-bg-raised font-medium' : 'bg-transparent hover:bg-bg-hover'}"
    aria-current={active ? 'true' : undefined} title={hint || label} {onclick}>
    <Icon size={18} strokeWidth={1.75} class="shrink-0" />
    <span class="min-w-0">
      <span class="block truncate">{label}</span>
      {#if sub}<span class="block truncate text-sm font-normal text-text-secondary">{sub}</span>{/if}
    </span>
  </button>
{/snippet}

{#snippet sortHead(column: 'name' | 'size' | 'modified', label: string, cls: string)}
  <button class="flex shrink-0 cursor-pointer items-center gap-1 border-0 bg-transparent text-sm text-text-secondary hover:text-text-primary {cls}" onclick={() => toggleSort(column)}>
    {label}
    {#if sortBy === column}{#if sortAsc}<ChevronDown size={14} />{:else}<ChevronUp size={14} />{/if}{/if}
  </button>
{/snippet}

<PageShell title="Folders">
  <div class="flex min-h-[420px] flex-1 gap-5">
    <!-- Side column -->
    <aside class="w-[220px] shrink-0 overflow-y-auto rounded-xl bg-bg-surface p-3 min-[1100px]:w-[264px]">
      {#if sideError}
        <div class="px-3 pb-3">
          <p class="text-sm text-error">{sideError}</p>
          <button class="btn mt-2" onclick={loadSide}>Try again</button>
        </div>
      {/if}

      <h2 class="px-3 py-2 text-sm text-text-secondary">Shared with your phones</h2>
      {#each videoFolders as folder (folder)}
        {@const active = !libraryMode && currentPath === folder}
        <div class="flex min-w-0 items-center rounded-md pr-1 {active ? 'bg-bg-raised' : 'hover:bg-bg-hover'}">
          <div class="min-w-0 flex-1">
            <button class="flex min-h-[44px] w-full min-w-0 cursor-pointer items-center gap-3 border-0 bg-transparent px-3 py-1 text-left text-base text-text-primary {active ? 'font-medium' : ''}" title={folder} onclick={() => navigateTo(folder)}>
              {#if missing.has(folder)}<CircleAlert size={18} strokeWidth={1.75} class="shrink-0" />{:else}<Folder size={18} strokeWidth={1.75} class="shrink-0" />{/if}
              <span class="min-w-0">
                <span class="block truncate">{folderName(folder)}</span>
                {#if missing.has(folder)}<span class="block text-sm font-normal text-text-secondary">Not available</span>{/if}
              </span>
            </button>
          </div>
          <button class="btn-icon !h-9 !w-9" title="Stop sharing" aria-label="Stop sharing {folderName(folder)}" onclick={() => removeFromLibrary(folder)}>
            <X size={18} strokeWidth={1.75} />
          </button>
        </div>
      {/each}
      {@render place('Every shared file', AlignLeft, libraryMode, loadLibrary)}

      <h2 class="mt-3 px-3 py-2 text-sm text-text-secondary">Places</h2>
      {@render place('Home', House, !libraryMode && currentPath === homePath, () => navigateTo(homePath))}
      {@render place('Downloads', Download, !libraryMode && currentPath === '/tmp', () => navigateTo('/tmp'))}
      {@render place('File system', Database, !libraryMode && currentPath === '/', () => navigateTo('/'))}

      {#if drives.length > 0}
        <h2 class="mt-3 px-3 py-2 text-sm text-text-secondary">Drives</h2>
        {#each drives as drive (drive.device)}
          {@render place(
            drive.name,
            Database,
            !libraryMode && drive.is_mounted && currentPath === drive.mount_point,
            () => handleDriveClick(drive),
            drive.is_mounted ? `${formatBytes(drive.available_space)} free` : `Not connected. ${formatBytes(drive.total_space)}`,
            `${drive.name}, ${drive.device} (${drive.fs_type})`
          )}
        {/each}
      {/if}
    </aside>

    <!-- Main card -->
    <section class="flex min-w-0 flex-1 flex-col overflow-hidden rounded-xl bg-bg-surface">
      {#if libraryMode}
        <div class="flex shrink-0 flex-wrap items-center gap-2 p-4">
          <h2 class="min-w-0 flex-1 truncate px-4 text-base font-medium">Every shared file</h2>
          <input class="field !w-[132px]" placeholder="Filter" aria-label="Filter shared files" bind:value={librarySearch} />
          <button class="btn-icon" title="Refresh" aria-label="Refresh shared files" onclick={loadLibrary}><RotateCw size={18} strokeWidth={1.75} /></button>
        </div>

        <div class="min-h-0 flex-1 overflow-y-auto px-4">
          {#if libraryLoading}
            {#each [0, 1, 2, 3] as i (i)}<div class="mb-2 h-12 rounded-md bg-bg-hover"></div>{/each}
          {:else if libraryError}
            <div class="p-4">
              <p class="text-sm text-error">{libraryError}</p>
              <button class="btn mt-3" onclick={loadLibrary}>Try again</button>
            </div>
          {:else if libraryFilteredEntries.length === 0}
            <p class="p-4 text-sm text-text-secondary">
              {videoFolders.length === 0 ? 'Nothing is shared yet. Right-click a folder and choose Share this folder.' : 'No files found.'}
            </p>
          {:else}
            {#each libraryFilteredEntries as entry (entry.path)}
              {@const Icon = getFileIcon(entry as unknown as FileEntry)}
              <button class="flex h-[54px] w-full cursor-pointer items-center gap-3 rounded-md border-0 px-4 text-left {selectedPath === entry.path ? 'bg-bg-raised' : 'bg-transparent hover:bg-bg-hover'}"
                onclick={() => (selectedPath = entry.path)} ondblclick={() => { if (entry.is_dir) navigateTo(entry.path); }}>
                <Icon size={18} strokeWidth={1.75} class="shrink-0" />
                <span class="min-w-0 flex-1 truncate text-base" title={entry.name}>{entry.name}</span>
                <span class="w-24 shrink-0 truncate text-sm text-text-secondary">{folderName(entry.library_folder)}</span>
                <span class="w-[72px] shrink-0 text-sm text-text-secondary tabular-nums">{entry.is_dir ? '' : formatBytes(entry.size)}</span>
                <span class="hidden w-20 shrink-0 text-right text-sm text-text-secondary min-[1100px]:block">{formatChanged(entry.modified)}</span>
              </button>
            {/each}
          {/if}
        </div>

        <div class="flex shrink-0 items-center justify-between gap-4 px-8 py-4 text-sm text-text-secondary">
          <span class="shrink-0">{libraryFilteredEntries.length} item{libraryFilteredEntries.length !== 1 ? 's' : ''} in {videoFolders.length} folder{videoFolders.length !== 1 ? 's' : ''}</span>
          {#if selectedPath}<span class="min-w-0 truncate" title={selectedPath}>{selectedPath}</span>{/if}
        </div>
      {:else}
        <div class="flex shrink-0 flex-wrap items-center gap-1 p-4">
          <button class="btn-icon disabled:cursor-default disabled:opacity-40" onclick={goBack} disabled={backStack.length === 0} aria-label="Go back"><ChevronLeft size={20} strokeWidth={1.75} /></button>
          <button class="btn-icon disabled:cursor-default disabled:opacity-40" onclick={goForward} disabled={forwardStack.length === 0} aria-label="Go forward"><ChevronRight size={20} strokeWidth={1.75} /></button>
          <button class="btn-icon" onclick={goUp} aria-label="Go up one folder"><ArrowUp size={20} strokeWidth={1.75} /></button>
          <button class="btn-icon" onclick={() => navigateTo(currentPath)} aria-label="Refresh folder"><RotateCw size={18} strokeWidth={1.75} /></button>

          <nav aria-label="Path" class="flex min-w-[140px] flex-1 max-[1099px]:order-last max-[1099px]:basis-full max-[1099px]:py-1 items-center gap-1 overflow-x-auto px-2 text-base whitespace-nowrap">
            {#each breadcrumbs as crumb, i}
              {#if i > 1}<ChevronRight size={14} class="shrink-0 text-text-secondary" />{/if}
              <button class="shrink-0 cursor-pointer border-0 bg-transparent px-1 {i === breadcrumbs.length - 1 ? 'font-medium text-text-primary' : 'text-text-secondary hover:text-text-primary'}" onclick={() => goToBreadcrumb(i)}>{crumb}</button>
            {/each}
          </nav>

          <input class="field !w-[132px] max-[1099px]:ml-auto max-[1099px]:!w-[92px]" placeholder="Filter" aria-label="Filter this folder" bind:value={searchQuery} />
          <button class="btn-icon {viewMode === 'list' ? '!bg-bg-raised !text-text-primary' : ''}" aria-pressed={viewMode === 'list'} aria-label="List view" onclick={() => (viewMode = 'list')}><AlignLeft size={18} strokeWidth={1.75} /></button>
          <button class="btn-icon {viewMode === 'grid' ? '!bg-bg-raised !text-text-primary' : ''}" aria-pressed={viewMode === 'grid'} aria-label="Grid view" onclick={() => (viewMode = 'grid')}><LayoutGrid size={18} strokeWidth={1.75} /></button>
          {#if currentPath}
            {#if isInLibrary(currentPath)}
              <button class="btn" onclick={() => removeFromLibrary(currentPath)}>Stop sharing</button>
            {:else}
              <button class="btn-primary" title="Share this folder with your phones" onclick={() => addToLibrary(currentPath)}>Share</button>
            {/if}
          {/if}
        </div>

        {#if !loading && !error && filteredEntries.length > 0 && viewMode === 'list'}
          <div class="flex shrink-0 items-center gap-3 px-8 pb-2 text-sm text-text-secondary select-none">
            {@render sortHead('name', 'Name', 'min-w-0 flex-1')}
            {@render sortHead('size', 'Size', 'w-[78px]')}
            <span class="hidden w-[78px] shrink-0 min-[1100px]:block">Type</span>
            {@render sortHead('modified', 'Changed', 'w-24 justify-end')}
          </div>
        {/if}

        <div class="min-h-0 flex-1 overflow-y-auto px-4">
          {#if loading}
            {#each [0, 1, 2, 3] as i (i)}<div class="mb-2 h-12 rounded-md bg-bg-hover"></div>{/each}
          {:else if error}
            <div class="p-4">
              <p class="text-sm text-error">{error}</p>
              <button class="btn mt-3" onclick={() => navigateTo(currentPath)}>Try again</button>
            </div>
          {:else if filteredEntries.length === 0}
            <p class="p-4 text-sm text-text-secondary">{searchQuery ? 'No matching files.' : 'This folder is empty.'}</p>
          {:else if viewMode === 'list'}
            {#each filteredEntries as entry (entry.path)}
              {@const Icon = getFileIcon(entry)}
              <button class="flex h-[54px] w-full cursor-pointer items-center gap-3 rounded-md border-0 px-4 text-left {selectedPath === entry.path ? 'bg-bg-raised' : 'bg-transparent hover:bg-bg-hover'} {isHidden(entry.name) ? 'opacity-60' : ''}"
                onclick={() => (selectedPath = entry.path)} ondblclick={() => handleEntryClick(entry)} oncontextmenu={(e) => openContextMenu(e, entry)}>
                <Icon size={18} strokeWidth={1.75} class="shrink-0" />
                <span class="min-w-0 flex-1 truncate text-base" title={entry.name}>{entry.name}</span>
                <span class="w-[78px] shrink-0 text-sm text-text-secondary tabular-nums">{entry.is_dir ? '' : formatBytes(entry.size)}</span>
                <span class="hidden w-[78px] shrink-0 truncate text-sm text-text-secondary min-[1100px]:block">
                  {#if entry.is_dir && isInLibrary(entry.path)}
                    <span class="flex items-center gap-2 font-medium text-text-primary"><span class="dot !h-[7px] !w-[7px]"></span>Shared</span>
                  {:else}{getFileType(entry)}{/if}
                </span>
                <span class="w-24 shrink-0 text-right text-sm text-text-secondary tabular-nums">{formatChanged(entry.modified)}</span>
              </button>
            {/each}
          {:else}
            <div class="grid grid-cols-[repeat(auto-fill,minmax(150px,1fr))] gap-2 pt-2">
              {#each filteredEntries as entry (entry.path)}
                {@const Icon = getFileIcon(entry)}
                <button class="flex h-32 min-w-0 cursor-pointer flex-col items-center justify-center gap-1 rounded-lg border-0 p-3 text-center {selectedPath === entry.path ? 'bg-bg-raised' : 'bg-transparent hover:bg-bg-hover'} {isHidden(entry.name) ? 'opacity-60' : ''}"
                  onclick={() => (selectedPath = entry.path)} ondblclick={() => handleEntryClick(entry)} oncontextmenu={(e) => openContextMenu(e, entry)}>
                  <Icon size={30} strokeWidth={1.5} class="mb-3 shrink-0" />
                  <span class="w-full truncate text-sm" title={entry.name}>{entry.name}</span>
                  <span class="text-sm text-text-secondary">{entry.is_dir ? (isInLibrary(entry.path) ? 'Shared folder' : 'Folder') : formatBytes(entry.size)}</span>
                </button>
              {/each}
            </div>
          {/if}
        </div>

        <div class="flex shrink-0 items-center justify-between gap-4 px-8 py-4 text-sm text-text-secondary">
          <span class="shrink-0">{statusText}</span>
          <span class="min-w-0 truncate" title={selectedPath ?? currentPath}>{selectedPath ?? currentPath}</span>
        </div>
      {/if}
    </section>
  </div>
</PageShell>

<!-- Connect drive dialog -->
{#if mountDialog}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => { if (e.target === e.currentTarget && mountDialog?.step !== 'mounting') mountDialog = null; }}>
    <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="mount-title">
      <h2 id="mount-title" class="truncate text-lg font-medium" title={mountDialog.device.name}>Connect {mountDialog.device.name}</h2>
      <p class="mt-1 truncate text-xs text-text-secondary">{mountDialog.device.device}, {mountDialog.device.fs_type}, {formatBytes(mountDialog.device.total_space)}</p>
      {#if mountDialog.step === 'confirm'}
        <p class="mt-4 text-sm text-text-secondary">This drive is not connected. Connect it now to look inside?</p>
        {#if mountError}<p class="mt-2 text-sm text-error">{mountError}</p>{/if}
        <div class="mt-6 flex gap-3">
          <button class="btn-primary" onclick={attemptMount}>Connect</button>
          <button class="btn" use:focusMe onclick={() => (mountDialog = null)}>Cancel</button>
        </div>
      {:else}
        <p class="mt-4 text-sm text-text-secondary">Connecting {mountDialog.device.name}…</p>
      {/if}
    </div>
  </div>
{/if}

<!-- Right-click menu -->
{#if contextMenu}
  {@const entry = contextMenu.entry}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="fixed inset-0 z-40" onclick={closeContextMenu} oncontextmenu={(e) => { e.preventDefault(); closeContextMenu(); }}></div>
  {@const item = 'flex min-h-[48px] w-full cursor-pointer items-center gap-4 rounded-md border-0 bg-transparent px-4 text-left text-base text-text-primary hover:bg-bg-hover'}
  <div class="menu fixed z-50 min-w-[260px]" style="left: {contextMenu.x}px; top: {contextMenu.y}px;">
    {#if entry.is_dir}
      <button class={item} onclick={() => { navigateTo(entry.path); closeContextMenu(); }}>
        <FolderOpen size={18} strokeWidth={1.75} /> Open
      </button>
      {#if isInLibrary(entry.path)}
        <button class={item} onclick={() => removeFromLibrary(entry.path)}><X size={18} strokeWidth={1.75} /> Stop sharing this folder</button>
      {:else}
        <button class={item} onclick={() => addToLibrary(entry.path)}><Check size={18} strokeWidth={1.75} /> Share this folder</button>
      {/if}
    {/if}
    {#if currentPath && isInLibrary(currentPath)}
      <button class={item} onclick={() => removeFromLibrary(currentPath)}><X size={18} strokeWidth={1.75} /> Stop sharing the folder it’s in</button>
    {:else if currentPath}
      <button class={item} onclick={() => addToLibrary(currentPath)}><House size={18} strokeWidth={1.75} /> Share the folder it’s in</button>
    {/if}
  </div>
{/if}
