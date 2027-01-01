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
  import { videoTitle, videoLength, playerHref } from '$lib/components/libraryShared.svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';
  import { playerMediaType } from '$lib/utils/mediaType';
  import { Heart } from 'lucide-svelte';
  import {
    listFavorites, removeFavorite, getThumbnail,
    type FavoriteEntry
  } from '$lib/api/tauri';

  let loading = $state(true);
  let favorites = $state<FavoriteEntry[]>([]);
  let sortBy = $state('Date Added');

  // Thumbnail cache: thumbnail_path -> base64 data URL
  let thumbCache = $state<Record<string, string>>({});

  // Remove confirm
  let confirmRemoveId = $state<number | null>(null);
  let confirming = $derived(favorites.find((f) => f.id === confirmRemoveId));
  let ctxMenu = $state<{ x: number; y: number; item: FavoriteEntry } | null>(null);
  let loadError = $state('');
  const sortOptions = [
    { value: 'Date Added', label: 'Date added' },
    { value: 'Title', label: 'Title' },
    { value: 'Duration', label: 'Length' },
  ];
  const focusOnMount = (node: HTMLElement) => node.focus();

  let sorted = $derived(() => {
    const copy = [...favorites];
    switch (sortBy) {
      case 'Title':
        copy.sort((a, b) => a.video_name.localeCompare(b.video_name));
        break;
      case 'Duration':
        copy.sort((a, b) => (b.duration_secs ?? 0) - (a.duration_secs ?? 0));
        break;
      case 'Date Added':
      default:
        copy.sort((a, b) => parseUtc(b.created_at).getTime() - parseUtc(a.created_at).getTime());
        break;
    }
    return copy;
  });


  function formatRelativeDate(iso: string): string {
    const date = parseUtc(iso);
    const now = new Date();
    const diffMs = now.getTime() - date.getTime();
    const diffDays = Math.floor(diffMs / (1000 * 60 * 60 * 24));

    if (diffDays === 0) return 'Added today';
    if (diffDays === 1) return 'Added yesterday';
    if (diffDays < 7) return `Added ${diffDays} days ago`;
    if (diffDays < 30) {
      const weeks = Math.floor(diffDays / 7);
      return `Added ${weeks} week${weeks > 1 ? 's' : ''} ago`;
    }
    if (diffDays < 365) {
      const months = Math.floor(diffDays / 30);
      return `Added ${months} month${months > 1 ? 's' : ''} ago`;
    }
    const years = Math.floor(diffDays / 365);
    return `Added ${years} year${years > 1 ? 's' : ''} ago`;
  }

  async function loadThumbnails(items: FavoriteEntry[]) {
    const toLoad = items.filter(i => i.thumbnail_path && !thumbCache[i.thumbnail_path]);
    if (toLoad.length === 0) return;
    const results = await Promise.allSettled(
      toLoad.map(async (item) => {
        const dataUrl = await getThumbnail(item.thumbnail_path!);
        return { key: item.thumbnail_path!, dataUrl };
      })
    );
    const newCache: Record<string, string> = { ...thumbCache };
    for (const r of results) {
      if (r.status === 'fulfilled') {
        newCache[r.value.key] = r.value.dataUrl;
      }
    }
    thumbCache = newCache;
  }

  function playVideo(item: FavoriteEntry) {
    goto(playerHref(item.video_path, item.video_name));
  }

  async function unfavorite(item: FavoriteEntry) {
    try {
      await removeFavorite(item.video_id);
      favorites = favorites.filter(f => f.id !== item.id);
      toast.show('Removed from favorites.');
    } catch (e) {
      console.error('Failed to remove favorite:', e);
      toast.show("Couldn't remove the favorite.", 'error');
    } finally {
      confirmRemoveId = null;
    }
  }

  async function load() {
    loading = true;
    loadError = '';
    try {
      favorites = await listFavorites();
    } catch (e) {
      loadError = friendlyError(e);
    } finally {
      loading = false;
    }
    await loadThumbnails(favorites);
  }

  onMount(load);
</script>

<svelte:window onkeydown={(e) => e.key === 'Escape' && (confirmRemoveId = null)} />

<PageShell title="Favorites">
  {#snippet top()}
    <LibrarySearch />
  {/snippet}
  {#snippet toolbar()}
    {#if favorites.length > 0}
      <LibraryDropdown name="Sort" testid="favorites-sort" align="right" value={sortBy} options={sortOptions} onchange={(v) => (sortBy = v)} />
    {/if}
  {/snippet}

  {#if loading}
    <div class="grid shrink-0 grid-cols-[repeat(auto-fill,minmax(230px,1fr))] gap-x-5 gap-y-[22px]" aria-busy="true" aria-label="Loading">
      {#each Array(8) as _}<div class="aspect-[5/3] rounded-[18px] bg-bg-surface"></div>{/each}
    </div>
  {:else if loadError}
    <div class="card flex items-center gap-3" role="alert">
      <p class="min-w-0 flex-1 text-sm text-error">{loadError}</p>
      <button type="button" class="btn" onclick={load}>Try again</button>
    </div>
  {:else if sorted().length === 0}
    <div data-testid="favorites-empty" class="flex flex-1 flex-col">
      <EmptyState title="No favorites yet" body="Videos you favorite show up here." icon={Heart}>
        <a class="btn-primary" href="/library">Browse videos</a>
      </EmptyState>
    </div>
  {:else}
    <div data-testid="favorites-list" class="grid shrink-0 grid-cols-[repeat(auto-fill,minmax(230px,1fr))] gap-x-5 gap-y-[22px]">
      {#each sorted() as item (item.id)}
        <VideoCard
          testid="favorite-item-{item.id}"
          playTestid="favorite-play-{item.id}"
          heartTestid="favorite-remove-{item.id}"
          title={videoTitle(item.video_name)}
          details={formatRelativeDate(item.created_at)}
          thumb={item.thumbnail_path ? thumbCache[item.thumbnail_path] : undefined}
          duration={videoLength(item.duration_secs)}
          favorite
          heartBelow
          onfavorite={() => (confirmRemoveId = item.id)}
          onopen={() => playVideo(item)}
          onmore={(x, y) => (ctxMenu = { x, y, item })}
        />
      {/each}
    </div>
  {/if}
</PageShell>

{#if confirming}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (confirmRemoveId = null)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="remove-favorite-title">
      <h2 id="remove-favorite-title" class="text-lg font-medium">Remove from favorites?</h2>
      <p class="mt-3 break-words text-sm text-text-secondary">{videoTitle(confirming.video_name)} leaves this list. The video stays in your library.</p>
      <div class="mt-6 flex gap-3">
        <button type="button" data-testid="confirm-remove-favorite-{confirming.id}" class="btn-danger" onclick={() => unfavorite(confirming!)}>Remove</button>
        <button type="button" data-testid="cancel-remove-favorite-{confirming.id}" class="btn" use:focusOnMount onclick={() => (confirmRemoveId = null)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}

{#if ctxMenu}
  {@const item = ctxMenu.item}
  <VideoMenu
    x={ctxMenu.x}
    y={ctxMenu.y}
    video={{ id: item.video_id, path: item.video_path, name: item.video_name, mediaType: playerMediaType(item.video_name) }}
    onplay={() => playVideo(item)}
    onclose={() => (ctxMenu = null)}
    extra={{ label: 'Remove from favorites', run: () => (confirmRemoveId = item.id) }}
  />
{/if}
