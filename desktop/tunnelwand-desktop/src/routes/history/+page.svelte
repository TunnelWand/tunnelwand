<script lang="ts">
  import { parseUtc } from '$lib/utils/format';
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import VideoCard from '$lib/components/VideoCard.svelte';
  import VideoMenu from '$lib/components/VideoMenu.svelte';
  import LibraryDropdown from '$lib/components/LibraryDropdown.svelte';
  import LibrarySearch from '$lib/components/LibrarySearch.svelte';
  import { createFavorites, videoTitle, videoLength, shortDate, playerHref } from '$lib/components/libraryShared.svelte';
  import { friendlyError } from '$lib/utils/errors';
  import { playerMediaType } from '$lib/utils/mediaType';
  import { Clock, Film, X } from 'lucide-svelte';
  import {
    getFullHistory,
    getContinueWatching,
    clearHistory,
    deleteHistoryEntry,
    getThumbnail,
    type HistoryEntry
  } from '$lib/api/tauri';
  import { toast } from '$lib/stores/toast';

  type TimeFilterLabel = 'All Time' | 'This Week' | 'This Month';
  interface HistoryGroup {
    label: string;
    items: HistoryEntry[];
  }

  let loading = $state(true);
  let timeFilter = $state<TimeFilterLabel>('All Time');
  let continueWatching = $state<HistoryEntry[]>([]);
  let fullHistory = $state<HistoryEntry[]>([]);
  let thumbnailCache = $state<Record<string, string>>({});

  // Delete confirm (single entry)
  let confirmDeleteId = $state<number | null>(null);
  // Removal from the right-click menu asks in a dialog: the entry may have no row
  let menuDelete = $state<HistoryEntry | null>(null);
  // "Clear all history" asks in a dialog
  let confirmClearHistory = $state(false);
  let loadError = $state('');
  let ctxMenu = $state<{ x: number; y: number; entry: HistoryEntry } | null>(null);
  const favorites = createFavorites();
  const focusOnMount = (node: HTMLElement) => node.focus();
  const timeOptions = [
    { value: 'All Time', label: 'All time' },
    { value: 'This Week', label: 'This week' },
    { value: 'This Month', label: 'This month' },
  ];

  const filterMap: Record<TimeFilterLabel, string | undefined> = {
    'All Time': undefined,
    'This Week': 'week',
    'This Month': 'month'
  };

  function formatWatchedAt(watchedAt: string): string {
    const then = parseUtc(watchedAt);
    const todayStart = new Date().setHours(0, 0, 0, 0);
    const min = Math.floor((Date.now() - then.getTime()) / 60000);
    if (then.getTime() >= todayStart) {
      if (min < 1) return 'Just now';
      if (min < 60) return `${min} min ago`;
      const hours = Math.floor(min / 60);
      return `${hours} hour${hours === 1 ? '' : 's'} ago`;
    }
    if (then.getTime() >= todayStart - 86400000) {
      return then.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
    }
    return shortDate(watchedAt);
  }

  function progressPercent(entry: HistoryEntry): number {
    if (!entry.duration_secs || entry.duration_secs === 0) return 0;
    return Math.min(100, Math.round((entry.progress_secs / entry.duration_secs) * 100));
  }

  function groupByDate(entries: HistoryEntry[]): HistoryGroup[] {
    const now = new Date();
    const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const yesterdayStart = todayStart - 86400000;
    const weekStart = todayStart - 6 * 86400000;

    const groups: Record<string, HistoryEntry[]> = {
      'Today': [],
      'Yesterday': [],
      'Earlier this week': [],
      'Older': []
    };

    for (const entry of entries) {
      const t = parseUtc(entry.watched_at).getTime();
      if (t >= todayStart) groups['Today'].push(entry);
      else if (t >= yesterdayStart) groups['Yesterday'].push(entry);
      else if (t >= weekStart) groups['Earlier this week'].push(entry);
      else groups['Older'].push(entry);
    }

    return Object.entries(groups)
      .filter(([, items]) => items.length > 0)
      .map(([label, items]) => ({ label, items }));
  }

  async function loadThumbnail(path: string | null): Promise<void> {
    if (!path || thumbnailCache[path]) return;
    try {
      const data = await getThumbnail(path);
      thumbnailCache[path] = data;
      thumbnailCache = thumbnailCache;
    } catch {
      // ignore
    }
  }

  async function fetchHistory(): Promise<void> {
    const filter = filterMap[timeFilter];
    try {
      fullHistory = await getFullHistory(filter);
      loadError = '';
      for (const entry of fullHistory) {
        loadThumbnail(entry.thumbnail_path);
      }
    } catch (e) {
      fullHistory = [];
      loadError = friendlyError(e);
    }
  }

  async function fetchAll(): Promise<void> {
    loading = true;
    loadError = '';
    try {
      const [cw] = await Promise.all([
        getContinueWatching(),
        fetchHistory()
      ]);
      continueWatching = cw;
      for (const entry of continueWatching) {
        loadThumbnail(entry.thumbnail_path);
      }
    } catch (e) {
      continueWatching = [];
      fullHistory = [];
      loadError = friendlyError(e);
    } finally {
      loading = false;
    }
  }

  async function handleFilterChange(filter: TimeFilterLabel): Promise<void> {
    timeFilter = filter;
    await fetchHistory();
  }

  async function handleClearHistory(): Promise<void> {
    try {
      await clearHistory();
      continueWatching = [];
      fullHistory = [];
      toast.show('History cleared.');
    } catch {
      toast.show("Couldn't clear history.", 'error');
    } finally {
      confirmClearHistory = false;
    }
  }

  async function handleDeleteEntry(entryId: number): Promise<void> {
    try {
      await deleteHistoryEntry(entryId);
      fullHistory = fullHistory.filter(e => e.id !== entryId);
      continueWatching = continueWatching.filter(e => e.id !== entryId);
      toast.show('Removed from history.');
    } catch (e) {
      console.error('Failed to remove history entry:', e);
      toast.show("Couldn't remove it.", 'error');
    } finally {
      confirmDeleteId = null;
      menuDelete = null;
    }
  }

  function navigateToPlayer(entry: HistoryEntry): void {
    goto(playerHref(entry.video_path, entry.video_name));
  }

  let historyGroups = $derived(groupByDate(fullHistory));
  let isEmpty = $derived(!loading && continueWatching.length === 0 && fullHistory.length === 0);

  onMount(() => {
    fetchAll();
    favorites.load();
  });
</script>

<svelte:window onkeydown={(e) => e.key === 'Escape' && ((confirmClearHistory = false), (menuDelete = null))} />

<PageShell title="Watch history">
  {#snippet top()}
    <LibrarySearch />
  {/snippet}
  {#snippet toolbar()}
    <div class="flex items-center gap-4">
      <LibraryDropdown name="Time" align="right" value={timeFilter} options={timeOptions} onchange={(v) => handleFilterChange(v as TimeFilterLabel)} />
      <button type="button" data-testid="clear-history-btn" class="btn-quiet" disabled={isEmpty || loading} onclick={() => (confirmClearHistory = true)}>Clear</button>
    </div>
  {/snippet}

  {#if loading}
    <div class="grid shrink-0 grid-cols-[repeat(auto-fill,minmax(230px,1fr))] gap-5" aria-busy="true" aria-label="Loading">
      {#each Array(4) as _}<div class="aspect-[5/3] rounded-[18px] bg-bg-surface"></div>{/each}
    </div>

  {:else if loadError}
    <div class="card flex items-center gap-3" role="alert">
      <p class="min-w-0 flex-1 text-sm text-error">{loadError}</p>
      <button type="button" class="btn" onclick={fetchAll}>Try again</button>
    </div>

  {:else if isEmpty}
    <div data-testid="history-empty" class="flex flex-1 flex-col">
      <EmptyState title={timeFilter === 'All Time' ? 'Nothing watched yet' : 'Nothing watched in this time'} body="Videos you watch show up here." icon={Clock}>
        <a class="btn-primary" href="/library">Browse videos</a>
      </EmptyState>
    </div>

  {:else}
    {#if continueWatching.length > 0}
      <section data-testid="continue-watching-section" class="shrink-0">
        <h2 class="mb-3 text-lg font-medium">Continue watching</h2>
        <div class="grid grid-cols-[repeat(auto-fill,minmax(230px,1fr))] gap-x-5 gap-y-[22px]">
          {#each continueWatching as entry (entry.id)}
            <VideoCard
              testid="history-continue-{entry.id}"
              title={videoTitle(entry.video_name)}
              details={entry.duration_secs ? `${progressPercent(entry)}% of ${videoLength(entry.duration_secs)}` : undefined}
              thumb={entry.thumbnail_path ? thumbnailCache[entry.thumbnail_path] : undefined}
              progress={progressPercent(entry)}
              favorite={favorites.has(entry.video_id)}
              onfavorite={() => favorites.toggle(entry.video_id)}
              onopen={() => navigateToPlayer(entry)}
              onmore={(x, y) => (ctxMenu = { x, y, entry })}
            />
          {/each}
        </div>
      </section>
    {/if}

    {#each historyGroups as group (group.label)}
      <section class="shrink-0">
        <h2 class="mb-3 text-lg font-medium">{group.label}</h2>
        <div class="rows" data-testid="history-list">
          {#each group.items as entry (entry.id)}
            {@const pct = progressPercent(entry)}
            {@const title = videoTitle(entry.video_name)}
            <div data-testid="history-entry-{entry.id}" class="row">
              <button type="button" class="flex min-w-0 flex-1 cursor-pointer items-center gap-5 border-0 bg-transparent text-left" onclick={() => navigateToPlayer(entry)}
                oncontextmenu={(e) => { e.preventDefault(); ctxMenu = { x: e.clientX, y: e.clientY, entry }; }}>
                <span class="grid h-14 w-[92px] shrink-0 place-items-center overflow-hidden rounded-md bg-bg-hover text-text-secondary">
                  {#if entry.thumbnail_path && thumbnailCache[entry.thumbnail_path]}
                    <img src={thumbnailCache[entry.thumbnail_path]} alt="" class="h-full w-full object-cover" />
                  {:else}
                    <Film size={18} strokeWidth={1.75} />
                  {/if}
                </span>
                <span class="min-w-0 flex-1">
                  <span class="block truncate text-base font-medium" {title}>{title}</span>
                  <span class="block text-sm text-text-secondary">{videoLength(entry.duration_secs)}</span>
                </span>
              </button>
              {#if entry.duration_secs}
                <span class="hidden w-24 shrink-0 text-right sm:block">
                  <span class="block text-sm text-text-secondary">{pct}%</span>
                  <span class="bar mt-1 block"><span style="width: {pct}%"></span></span>
                </span>
              {/if}
              <span class="w-24 shrink-0 text-right text-sm text-text-secondary">{formatWatchedAt(entry.watched_at)}</span>
              {#if confirmDeleteId === entry.id}
                <button type="button" data-testid="confirm-delete-history-{entry.id}" class="btn-danger" onclick={() => handleDeleteEntry(entry.id)}>Remove</button>
                <button type="button" data-testid="cancel-delete-history-{entry.id}" class="btn-quiet" use:focusOnMount onclick={() => (confirmDeleteId = null)}>Keep</button>
              {:else}
                <button type="button" data-testid="history-delete-{entry.id}" class="btn-icon" aria-label="Remove {title} from history" title="Remove from history" onclick={() => (confirmDeleteId = entry.id)}>
                  <X size={18} strokeWidth={1.75} />
                </button>
              {/if}
            </div>
          {/each}
        </div>
      </section>
    {/each}
  {/if}
</PageShell>

{#if confirmClearHistory}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (confirmClearHistory = false)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="clear-history-title">
      <h2 id="clear-history-title" class="text-lg font-medium">Clear watch history?</h2>
      <p class="mt-3 text-sm text-text-secondary">Every entry goes. This can't be undone.</p>
      <div class="mt-6 flex gap-3">
        <button type="button" data-testid="confirm-clear-history-btn" class="btn-danger" onclick={handleClearHistory}>Clear history</button>
        <button type="button" data-testid="cancel-clear-history-btn" class="btn" use:focusOnMount onclick={() => (confirmClearHistory = false)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}

{#if menuDelete}
  {@const entry = menuDelete}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (menuDelete = null)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="remove-history-title">
      <h2 id="remove-history-title" class="text-lg font-medium">Remove from history?</h2>
      <p class="mt-3 break-words text-sm text-text-secondary">{videoTitle(entry.video_name)} and where you left off are removed. This can't be undone.</p>
      <div class="mt-6 flex gap-3">
        <button type="button" data-testid="confirm-menu-delete-history" class="btn-danger" onclick={() => handleDeleteEntry(entry.id)}>Remove</button>
        <button type="button" data-testid="cancel-menu-delete-history" class="btn" use:focusOnMount onclick={() => (menuDelete = null)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}

{#if ctxMenu}
  {@const entry = ctxMenu.entry}
  <VideoMenu
    x={ctxMenu.x}
    y={ctxMenu.y}
    video={{ id: entry.video_id, path: entry.video_path, name: entry.video_name, mediaType: playerMediaType(entry.video_name) }}
    onplay={() => navigateToPlayer(entry)}
    onclose={() => (ctxMenu = null)}
    extra={{ label: 'Remove from history', run: () => (menuDelete = entry) }}
  />
{/if}
