<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/stores';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import LibrarySearch from '$lib/components/LibrarySearch.svelte';
  import { videoTitle, playerHref } from '$lib/components/libraryShared.svelte';
  import { Search as SearchIcon, Film, Music, Image, FileText, Clock, Play, Eye } from 'lucide-svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';
  import { queryIndexedLibrary, getMostViewedVideos, openWithPlayer, getThumbnail, type IndexedMedia, type MostViewedMedia } from '$lib/api/tauri';
  import { formatBytes } from '$lib/utils/format';
  import { latestOnly } from '$lib/utils/latest';

  let query = $state('');
  let activeTab = $state('All');
  let sortByViews = $state(false);
  let loading = $state(false);
  let results = $state<IndexedMedia[]>([]);
  let recentSearches = $state<string[]>([]);
  let mostViewed = $state<MostViewedMedia[]>([]);
  let searchTimeout: ReturnType<typeof setTimeout>;
  let searchError = $state('');
  let thumbs = $state<Record<string, string>>({});

  function loadThumbs(items: { thumbnail_path?: string | null }[]) {
    for (const { thumbnail_path: path } of items) {
      if (path && !thumbs[path]) getThumbnail(path).then((url) => (thumbs[path] = url)).catch(() => {});
    }
  }

  /** The title split around what was typed, so the match can be marked. */
  function parts(title: string): [string, string, string] {
    const q = query.trim();
    const at = q ? title.toLowerCase().indexOf(q.toLowerCase()) : -1;
    return at < 0 ? [title, '', ''] : [title.slice(0, at), title.slice(at, at + q.length), title.slice(at + q.length)];
  }

  const tabs = ['All', 'Videos', 'Audio', 'Images', 'Other'];

  function loadRecentSearches() {
    try {
      const stored = localStorage.getItem('tunnelwand_recent_searches');
      if (stored) recentSearches = JSON.parse(stored);
    } catch {}
  }

  async function loadMostViewed() {
    try {
      mostViewed = await getMostViewedVideos(8);
      loadThumbs(mostViewed);
    } catch (e) {
      console.error('Failed to load most viewed:', e);
      mostViewed = [];
    }
  }

  function openMostViewed(item: MostViewedMedia) {
    if (item.media_type === 'video' || item.media_type === 'audio') {
      goto(playerHref(item.path, item.name));
    } else {
      openWithPlayer(item.path).catch((e) => { console.error('Open failed:', e); toast.show("Couldn't open the file.", 'error'); });
    }
  }

  function saveRecentSearch(term: string) {
    if (!term.trim()) return;
    recentSearches = [term, ...recentSearches.filter(s => s !== term)].slice(0, 8);
    localStorage.setItem('tunnelwand_recent_searches', JSON.stringify(recentSearches));
  }

  function clearRecentSearches() {
    recentSearches = [];
    localStorage.removeItem('tunnelwand_recent_searches');
  }

  const startSearch = latestOnly();

  /** Drops the results, and any search still waiting or running. */
  function resetSearch() {
    clearTimeout(searchTimeout);
    startSearch();
    results = [];
    loading = false;
    searchError = '';
  }

  async function doSearch() {
    const q = query.trim();
    if (!q) { resetSearch(); return; }
    const isLatest = startSearch();

    loading = true;
    searchError = '';
    try {
      const filter = activeTab === 'All' ? undefined : activeTab;
      const res = await queryIndexedLibrary({
        search: q,
        filter,
        sort_by: sortByViews ? 'Most Viewed' : undefined,
        page_size: 50,
      });
      if (!isLatest()) return;
      results = res.items;
      loadThumbs(results);
      saveRecentSearch(q);
    } catch (e) {
      if (!isLatest()) return;
      searchError = friendlyError(e);
      results = [];
    } finally {
      if (isLatest()) loading = false;
    }
  }

  function onInput(value: string) {
    query = value;
    clearTimeout(searchTimeout);
    if (!value.trim()) { resetSearch(); return; }
    searchTimeout = setTimeout(doSearch, 300);
  }

  function onTabChange(tab: string) {
    activeTab = tab;
    if (query.trim()) doSearch();
  }

  function toggleSortByViews() {
    sortByViews = !sortByViews;
    if (query.trim()) doSearch();
  }

  function openResult(item: IndexedMedia) {
    if (item.media_type === 'video' || item.media_type === 'audio') {
      goto(playerHref(item.path, item.name));
    } else {
      openWithPlayer(item.path).catch((e) => { console.error('Open failed:', e); toast.show("Couldn't open the file.", 'error'); });
    }
  }

  function getIcon(mediaType: string | null) {
    if (mediaType === 'video') return Film;
    if (mediaType === 'audio') return Music;
    if (mediaType === 'image') return Image;
    return FileText;
  }

  onMount(() => {
    loadRecentSearches();
    loadMostViewed();
    query = $page.url.searchParams.get('q') ?? '';
    if (query.trim()) doSearch();
  });
</script>

{#snippet thumb(path: string | null | undefined, type: string | null)}
  {@const Icon = getIcon(type)}
  <span class="grid h-14 w-[92px] shrink-0 place-items-center overflow-hidden rounded-md bg-bg-hover text-text-secondary">
    {#if path && thumbs[path]}
      <img src={thumbs[path]} alt="" class="h-full w-full object-cover" />
    {:else}
      <Icon size={18} strokeWidth={1.75} />
    {/if}
  </span>
{/snippet}

<PageShell title="Search">
  {#snippet top()}
    <LibrarySearch testid="search-input" autofocus bind:value={query} oninput={onInput} onclear={() => { query = ''; resetSearch(); }} />
  {/snippet}

  <div class="flex shrink-0 flex-wrap items-center gap-1.5">
    {#each tabs as tab}
      <button type="button" onclick={() => onTabChange(tab)} aria-pressed={activeTab === tab}
        class="min-h-10 cursor-pointer rounded-md border bg-transparent px-4 text-base {activeTab === tab ? 'border-text-primary font-medium text-text-primary' : 'border-border text-text-secondary hover:text-text-primary'}">
        {tab}
      </button>
    {/each}
    <button type="button" data-testid="search-sort-most-viewed" onclick={toggleSortByViews} aria-pressed={sortByViews}
      class="ml-auto flex min-h-10 cursor-pointer items-center gap-2 rounded-md border bg-transparent px-4 text-base {sortByViews ? 'border-text-primary font-medium text-text-primary' : 'border-border text-text-secondary hover:text-text-primary'}">
      <Eye size={18} strokeWidth={1.75} /> Most viewed
    </button>
  </div>

  {#if loading}
    <div class="h-[252px] shrink-0 rounded-xl bg-bg-surface" aria-busy="true" aria-label="Searching"></div>
  {:else if !query}
    {#if mostViewed.length > 0}
      <section data-testid="most-viewed-section" class="shrink-0">
        <h2 class="mb-3 text-lg font-medium">Most viewed</h2>
        <div class="rows">
          {#each mostViewed as item (item.id)}
            <button type="button" data-testid="most-viewed-item" onclick={() => openMostViewed(item)} class="row w-full cursor-pointer border-x-0 border-t-0 bg-transparent !gap-5 text-left">
              {@render thumb(item.thumbnail_path, item.media_type)}
              <span class="min-w-0 flex-1 truncate text-base font-medium" title={item.name}>{videoTitle(item.name)}</span>
              <span data-testid="most-viewed-count" class="flex shrink-0 items-center gap-1.5 text-sm text-text-secondary">
                <Eye size={18} strokeWidth={1.75} /> {item.view_count}
              </span>
            </button>
          {/each}
        </div>
      </section>
    {/if}

    {#if recentSearches.length > 0}
      <section data-testid="recent-searches" class="shrink-0">
        <div class="mb-1 flex items-center justify-between">
          <h2 class="text-lg font-medium">Recent searches</h2>
          <button type="button" data-testid="clear-recent-searches-btn" class="btn-quiet" onclick={() => { clearRecentSearches(); toast.show('Recent searches cleared.'); }}>Clear</button>
        </div>
        <div class="rows">
          {#each recentSearches as recent (recent)}
            <button type="button" data-testid="recent-search-item" onclick={() => { query = recent; doSearch(); }} class="row w-full cursor-pointer border-x-0 border-t-0 bg-transparent !min-h-14 text-left">
              <Clock size={18} strokeWidth={1.75} class="shrink-0 text-text-secondary" />
              <span class="min-w-0 truncate text-sm" title={recent}>{recent}</span>
            </button>
          {/each}
        </div>
      </section>
    {:else if mostViewed.length === 0}
      <div data-testid="search-empty-state" class="flex flex-1 flex-col">
        <EmptyState title="Search your library" body="Type a name in the box above." icon={SearchIcon} />
      </div>
    {/if}
  {:else if searchError}
    <div class="card flex items-center gap-3" role="alert">
      <p class="min-w-0 flex-1 text-sm text-error">{searchError}</p>
      <button type="button" class="btn" onclick={doSearch}>Try again</button>
    </div>
  {:else if results.length === 0}
    <div data-testid="search-no-results" class="py-16 text-center">
      <p class="break-words text-sm text-text-secondary">Nothing matches "{query}".</p>
    </div>
  {:else}
    <section data-testid="search-results" class="shrink-0">
      <h2 class="mb-3 text-lg font-medium">{results.length} result{results.length === 1 ? '' : 's'}</h2>
      <div class="rows">
        {#each results as item (item.id)}
          {@const [before, hit, after] = parts(videoTitle(item.name))}
          <button type="button" data-testid="search-result-item" onclick={() => openResult(item)} class="row w-full cursor-pointer border-x-0 border-t-0 bg-transparent !gap-5 text-left">
            {@render thumb(item.thumbnail_path, item.media_type)}
            <span class="min-w-0 flex-1">
              <span class="block truncate text-base font-medium" title={item.name}>{before}{#if hit}<mark class="rounded-sm bg-copper/30 text-inherit">{hit}</mark>{/if}{after}</span>
              <span class="block truncate text-sm text-text-secondary">
                {[formatBytes(item.size), item.library_folder?.split('/').filter(Boolean).pop(), item.media_type && item.media_type[0].toUpperCase() + item.media_type.slice(1)].filter(Boolean).join(' · ')}
              </span>
            </span>
            {#if item.media_type === 'video' || item.media_type === 'audio'}
              <Play size={18} strokeWidth={1.75} class="mr-2 shrink-0" />
            {/if}
          </button>
        {/each}
      </div>
    </section>
  {/if}
</PageShell>
