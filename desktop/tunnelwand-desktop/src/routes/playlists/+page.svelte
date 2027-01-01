<script lang="ts">
  import { latestOnly } from '$lib/utils/latest';
  import { onMount } from 'svelte';
  import {
    listPlaylists,
    createPlaylist,
    deletePlaylist,
    renamePlaylist,
    getPlaylistItems,
    addToPlaylist,
    removeFromPlaylist,
    reorderPlaylist,
    openWithPlayer,
    queryIndexedLibrary,
    getThumbnail,
    type Playlist,
    type PlaylistItem,
    type IndexedMedia,
  } from '$lib/api/tauri';
  import { Play, GripVertical, ListVideo, ChevronLeft, Trash2, X, Pencil, Plus } from 'lucide-svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import PlayLibrarySearch from '$lib/components/PlayLibrarySearch.svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';

  let playlists = $state<Playlist[]>([]);
  let selectedPlaylistId = $state<number | null>(null);
  let items = $state<PlaylistItem[]>([]);
  let loading = $state(true);
  let loadingItems = $state(false);
  let loadError = $state('');
  let itemsError = $state('');

  // Up to three thumbnail paths per playlist, for its cover.
  let covers = $state<Record<number, string[]>>({});
  let thumbs = $state<Record<string, string>>({});

  let showCreateModal = $state(false);
  let newName = $state('');
  let newDescription = $state('');
  let creating = $state(false);

  let renamingId = $state<number | null>(null);
  let renameValue = $state('');
  let confirmDeleteId = $state<number | null>(null);
  let confirmRemoveItemId = $state<number | null>(null);

  // Add videos dialog
  let showAdd = $state(false);
  let addSearch = $state('');
  let addResults = $state<IndexedMedia[]>([]);
  let addError = $state('');

  let dragId = $state<number | null>(null);
  let listEl = $state<HTMLElement>();

  let selectedPlaylist = $derived(playlists.find(p => p.id === selectedPlaylistId) ?? null);
  let addedIds = $derived(new Set(items.map(i => i.video_id)));

  const title = (name: string) => name.replace(/\.[a-z0-9]{2,5}$/i, '');
  const length = (secs: number | null | undefined) => {
    if (secs == null) return '';
    const h = Math.floor(secs / 3600), m = Math.floor((secs % 3600) / 60);
    return h ? `${h} h ${m} min` : `${m} min`;
  };
  const summary = (p: Playlist) =>
    `${p.video_count} video${p.video_count === 1 ? '' : 's'}, ${length(p.total_duration_secs)}`;
  const focusMe = (node: HTMLElement) => node.focus();

  function loadThumbs(paths: (string | null)[]) {
    for (const path of paths) {
      if (!path || thumbs[path] !== undefined) continue;
      thumbs[path] = '';
      getThumbnail(path).then((d) => (thumbs[path] = d)).catch(() => {});
    }
  }

  async function loadCovers() {
    await Promise.all(playlists.map(async (p) => {
      const list = await getPlaylistItems(p.id).catch(() => []);
      covers[p.id] = list.map(i => i.thumbnail_path).filter((t): t is string => !!t).slice(0, 3);
      loadThumbs(covers[p.id]);
    }));
  }

  async function loadPlaylists() {
    loadError = '';
    try {
      playlists = await listPlaylists();
      loadCovers();
    } catch (e) {
      loadError = friendlyError(e, 'Your playlists could not be loaded.');
    } finally {
      loading = false;
    }
  }

  async function loadItems(playlistId: number) {
    loadingItems = true;
    itemsError = '';
    try {
      items = await getPlaylistItems(playlistId);
      loadThumbs(items.map(i => i.thumbnail_path));
    } catch (e) {
      items = [];
      itemsError = friendlyError(e, 'This playlist could not be loaded.');
    } finally {
      loadingItems = false;
    }
  }

  async function selectPlaylist(id: number) {
    selectedPlaylistId = id;
    confirmRemoveItemId = null;
    items = [];
    await loadItems(id);
  }

  function closeDialogs() {
    showCreateModal = false;
    renamingId = null;
    confirmDeleteId = null;
    showAdd = false;
  }

  async function handleCreate() {
    if (!newName.trim()) return;
    creating = true;
    try {
      const id = await createPlaylist(newName.trim(), newDescription.trim() || undefined);
      showCreateModal = false;
      newName = '';
      newDescription = '';
      await loadPlaylists();
      await selectPlaylist(id);
    } catch (e) {
      toast.show(friendlyError(e, 'The playlist could not be created.'), 'error');
    } finally {
      creating = false;
    }
  }

  async function handleDelete(id: number) {
    try {
      await deletePlaylist(id);
      confirmDeleteId = null;
      selectedPlaylistId = null;
      items = [];
      toast.show('Playlist deleted');
      await loadPlaylists();
    } catch (e) {
      toast.show(friendlyError(e, 'The playlist could not be deleted.'), 'error');
    }
  }

  async function handleRename(id: number) {
    if (!renameValue.trim()) { renamingId = null; return; }
    try {
      await renamePlaylist(id, renameValue.trim());
      renamingId = null;
      await loadPlaylists();
    } catch (e) {
      toast.show(friendlyError(e, 'The playlist could not be renamed.'), 'error');
    }
  }

  async function handleRemoveItem(itemId: number) {
    try {
      await removeFromPlaylist(itemId);
      if (selectedPlaylistId != null) await loadItems(selectedPlaylistId);
      await loadPlaylists(); // counts and covers
      toast.show('Removed from the playlist');
    } catch (e) {
      toast.show(friendlyError(e, 'The video could not be removed.'), 'error');
    } finally {
      confirmRemoveItemId = null;
    }
  }

  // Reorder. Pointer events, because the app window takes over native drag and drop.
  function move(id: number, to: number) {
    const from = items.findIndex(i => i.id === id);
    if (from < 0 || to < 0 || to >= items.length || from === to) return false;
    const next = [...items];
    next.splice(to, 0, ...next.splice(from, 1));
    items = next;
    return true;
  }

  async function saveOrder() {
    if (selectedPlaylistId == null) return;
    try {
      await reorderPlaylist(selectedPlaylistId, items.map(i => i.id));
      loadCovers();
    } catch (e) {
      toast.show(friendlyError(e, 'The new order could not be saved.'), 'error');
      await loadItems(selectedPlaylistId);
    }
  }

  let orderBefore = '';

  function dragStart(e: PointerEvent, id: number) {
    if (e.button !== 0) return;
    e.preventDefault();
    dragId = id;
    orderBefore = items.map(i => i.id).join();
  }

  function dragMove(e: PointerEvent) {
    if (dragId == null || !listEl) return;
    const rows = [...listEl.querySelectorAll<HTMLElement>('[data-row]')];
    const over = rows.findIndex(r => {
      const b = r.getBoundingClientRect();
      return e.clientY >= b.top && e.clientY < b.bottom;
    });
    if (over >= 0) move(dragId, over);
  }

  function dragEnd() {
    if (dragId == null) return;
    dragId = null;
    if (items.map(i => i.id).join() !== orderBefore) saveOrder();
  }

  function handleGripKey(e: KeyboardEvent, id: number, index: number) {
    if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') return;
    e.preventDefault();
    const grip = e.currentTarget as HTMLElement;
    if (move(id, index + (e.key === 'ArrowUp' ? -1 : 1))) {
      requestAnimationFrame(() => grip.focus());
      saveOrder();
    }
  }

  const startSearch = latestOnly();

  async function searchLibrary() {
    const isLatest = startSearch();
    addError = '';
    try {
      const res = await queryIndexedLibrary({ search: addSearch.trim() || undefined, page: 1, page_size: 50 });
      if (isLatest()) addResults = res.items;
    } catch (e) {
      if (!isLatest()) return;
      addResults = [];
      addError = friendlyError(e, 'Your library could not be loaded.');
    }
  }

  function openAdd() {
    showAdd = true;
    addSearch = '';
    searchLibrary();
  }

  async function handleAdd(video: IndexedMedia) {
    if (selectedPlaylistId == null) return;
    try {
      await addToPlaylist(selectedPlaylistId, video.id);
      await loadItems(selectedPlaylistId);
      await loadPlaylists();
      toast.show('Added to the playlist');
    } catch (e) {
      toast.show(friendlyError(e, 'The video could not be added.'), 'error');
    }
  }

  function playAll() {
    if (items.length === 0) return;
    openWithPlayer(items[0].video_path);
  }

  function playShuffle() {
    if (items.length === 0) return;
    const random = items[Math.floor(Math.random() * items.length)];
    openWithPlayer(random.video_path);
  }

  onMount(() => {
    loadPlaylists();
  });
</script>

<svelte:window
  onkeydown={(e) => { if (e.key === 'Escape') { closeDialogs(); confirmRemoveItemId = null; } }}
  onpointermove={dragMove}
  onpointerup={dragEnd}
  onpointercancel={dragEnd}
/>

<PageShell title="Playlists">
  {#snippet top()}<PlayLibrarySearch />{/snippet}
  {#snippet toolbar()}
    <button data-testid="create-playlist-btn" class="btn-primary" onclick={() => (showCreateModal = true)}>New playlist</button>
  {/snippet}

  {#if loading}
    <div class="grid grid-cols-2 gap-5 min-[1100px]:grid-cols-3 min-[1500px]:grid-cols-4" aria-hidden="true">
      {#each [0, 1, 2] as i (i)}<div class="h-[220px] rounded-xl bg-bg-surface"></div>{/each}
    </div>
  {:else if loadError}
    <div class="card flex flex-wrap items-center justify-between gap-4">
      <p class="text-sm text-error">{loadError}</p>
      <button class="btn" onclick={loadPlaylists}>Try again</button>
    </div>
  {:else if selectedPlaylist}
    <div class="flex min-h-[480px] flex-1 flex-col gap-3">
      <button class="btn-quiet self-start !px-0" onclick={() => (selectedPlaylistId = null)}>
        <ChevronLeft size={18} strokeWidth={1.75} /> Playlists
      </button>
      <div class="flex min-h-0 flex-1 items-stretch gap-5">
        <!-- Cover -->
        <section class="relative flex w-[300px] shrink-0 flex-col justify-end overflow-hidden rounded-xl bg-text-primary p-[30px] text-white min-[1100px]:w-[400px]">
          {#if thumbs[covers[selectedPlaylist.id]?.[0]]}
            <img src={thumbs[covers[selectedPlaylist.id][0]]} alt="" class="absolute inset-0 h-full w-full object-cover" />
            <div class="absolute inset-0 bg-black/55"></div>
          {/if}
          <div class="absolute right-5 top-5 flex gap-1">
            <button data-testid="rename-playlist-btn" class="btn-icon !text-white hover:!text-text-primary" aria-label="Rename playlist" title="Rename"
              onclick={() => { renamingId = selectedPlaylist!.id; renameValue = selectedPlaylist!.name; }}>
              <Pencil size={18} strokeWidth={1.75} />
            </button>
            <button data-testid="delete-playlist-btn" class="btn-icon !text-white hover:!text-text-primary" aria-label="Delete playlist" title="Delete"
              onclick={() => (confirmDeleteId = selectedPlaylist!.id)}>
              <Trash2 size={18} strokeWidth={1.75} />
            </button>
          </div>
          <div class="relative min-w-0">
            <h2 data-testid="selected-playlist-name" class="line-clamp-2 break-words text-xl font-medium" title={selectedPlaylist.name}>{selectedPlaylist.name}</h2>
            {#if selectedPlaylist.description}
              <p class="mt-3 line-clamp-3 text-base">{selectedPlaylist.description}</p>
            {/if}
            <p class="mt-1 text-base">{summary(selectedPlaylist)}</p>
            <div class="mt-5 flex flex-wrap gap-3">
              <button class="btn" onclick={playAll} disabled={items.length === 0}><Play size={18} strokeWidth={1.75} /> Play all</button>
              <button class="btn !bg-white/20 !text-white" onclick={playShuffle} disabled={items.length === 0}>Shuffle</button>
            </div>
          </div>
        </section>

        <!-- Videos -->
        <section class="rows min-w-0 flex-1 overflow-y-auto" bind:this={listEl}>
          {#if itemsError}
            <div class="row justify-between">
              <p class="text-sm text-error">{itemsError}</p>
              <button class="btn" onclick={() => loadItems(selectedPlaylist!.id)}>Try again</button>
            </div>
          {:else if !loadingItems && items.length === 0}
            <div class="row"><p class="text-sm text-text-secondary">This playlist is empty.</p></div>
          {/if}
          {#each items as item, index (item.id)}
            <div data-row class="row !min-h-[92px] {dragId === item.id ? 'rounded-lg bg-bg-raised' : ''}">
              <button class="btn-icon -mx-2 !w-7 cursor-grab touch-none" aria-label="Move {title(item.video_name)}, use up and down arrows"
                onpointerdown={(e) => dragStart(e, item.id)} onkeydown={(e) => handleGripKey(e, item.id, index)}>
                <GripVertical size={18} strokeWidth={1.75} />
              </button>
              <span class="w-6 shrink-0 text-center text-sm text-text-secondary">{index + 1}</span>
              <button class="flex min-w-0 flex-1 cursor-pointer items-center gap-4 border-0 bg-transparent text-left" aria-label="Play {title(item.video_name)}" onclick={() => openWithPlayer(item.video_path)}>
                <span class="grid h-[58px] w-[92px] shrink-0 place-items-center overflow-hidden rounded-sm bg-border-subtle">
                  {#if item.thumbnail_path && thumbs[item.thumbnail_path]}
                    <img src={thumbs[item.thumbnail_path]} alt="" class="h-full w-full object-cover" />
                  {:else}
                    <Play size={18} strokeWidth={1.75} />
                  {/if}
                </span>
                <span class="min-w-0">
                  <span class="block truncate text-base font-medium text-text-primary" title={title(item.video_name)}>{title(item.video_name)}</span>
                  <span class="block text-sm text-text-secondary">{length(item.duration_secs)}</span>
                </span>
              </button>
              {#if confirmRemoveItemId === item.id}
                <div class="flex shrink-0 gap-2">
                  <button data-testid="confirm-remove-playlist-item-{item.id}" class="btn-danger" onclick={() => handleRemoveItem(item.id)}>Remove</button>
                  <button data-testid="cancel-remove-playlist-item-{item.id}" class="btn" use:focusMe onclick={() => (confirmRemoveItemId = null)}>Keep</button>
                </div>
              {:else}
                <button data-testid="remove-playlist-item-{item.id}" class="btn-icon" aria-label="Remove {title(item.video_name)} from the playlist" title="Remove from playlist"
                  onclick={() => (confirmRemoveItemId = item.id)}>
                  <X size={18} strokeWidth={1.75} />
                </button>
              {/if}
            </div>
          {/each}
          <div class="row">
            <button class="btn-quiet !px-0 !text-text-primary" onclick={openAdd}><Plus size={18} strokeWidth={1.75} /> Add videos</button>
          </div>
        </section>
      </div>
    </div>
  {:else if playlists.length === 0}
    <div data-testid="playlists-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="No playlists yet" body="Make one, then add videos to it." icon={ListVideo} />
    </div>
  {:else}
    <div data-testid="playlists-list" class="grid grid-cols-2 gap-x-5 gap-y-8 min-[1100px]:grid-cols-3 min-[1500px]:grid-cols-4">
      {#each playlists as playlist (playlist.id)}
        {@const cover = covers[playlist.id] ?? []}
        <button data-testid="playlist-item-{playlist.id}" class="min-w-0 cursor-pointer border-0 bg-transparent text-left" onclick={() => selectPlaylist(playlist.id)}>
          <span class="flex h-[220px] gap-[3px] overflow-hidden rounded-xl bg-bg-surface">
            {#if cover.length === 0}
              <span class="grid flex-1 place-items-center text-text-secondary"><ListVideo size={20} strokeWidth={1.75} /></span>
            {:else}
              <span class="min-w-0 flex-[2] bg-border-subtle">{#if thumbs[cover[0]]}<img src={thumbs[cover[0]]} alt="" class="h-full w-full object-cover" />{/if}</span>
              {#if cover.length > 1}
                <span class="flex min-w-0 flex-1 flex-col gap-[3px]">
                  {#each cover.slice(1) as path, i (i)}
                    <span class="min-h-0 flex-1 bg-border-subtle">{#if thumbs[path]}<img src={thumbs[path]} alt="" class="h-full w-full object-cover" />{/if}</span>
                  {/each}
                </span>
              {/if}
            {/if}
          </span>
          <span data-testid="playlist-name-{playlist.id}" class="mt-5 block truncate text-lg font-medium text-text-primary" title={playlist.name}>{playlist.name}</span>
          <span class="block text-sm text-text-secondary">{summary(playlist)}</span>
        </button>
      {/each}
    </div>
  {/if}
</PageShell>

{#if showCreateModal}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div data-testid="create-playlist-modal" class="scrim" onclick={(e) => { if (e.target === e.currentTarget) showCreateModal = false; }}>
    <form class="dialog" role="dialog" aria-modal="true" aria-labelledby="new-pl" onsubmit={(e) => { e.preventDefault(); handleCreate(); }}>
      <h2 id="new-pl" class="text-lg font-medium">New playlist</h2>
      <label class="mt-5 block text-sm text-text-secondary">Name
        <input data-testid="new-playlist-name" class="field mt-2" bind:value={newName} use:focusMe />
      </label>
      <label class="mt-4 block text-sm text-text-secondary">Description (optional)
        <input data-testid="new-playlist-description" class="field mt-2" bind:value={newDescription} />
      </label>
      <div class="mt-6 flex gap-3">
        <button type="submit" data-testid="confirm-create-playlist" class="btn-primary" disabled={!newName.trim() || creating}>Create</button>
        <button type="button" data-testid="cancel-create-playlist" class="btn-quiet" onclick={() => (showCreateModal = false)}>Cancel</button>
      </div>
    </form>
  </div>
{/if}

{#if renamingId !== null}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => { if (e.target === e.currentTarget) renamingId = null; }}>
    <form class="dialog" role="dialog" aria-modal="true" aria-labelledby="ren-pl" onsubmit={(e) => { e.preventDefault(); handleRename(renamingId!); }}>
      <h2 id="ren-pl" class="text-lg font-medium">Rename playlist</h2>
      <input data-testid="rename-playlist-input" aria-label="Name" class="field mt-5" bind:value={renameValue} use:focusMe />
      <div class="mt-6 flex gap-3">
        <button type="submit" data-testid="confirm-rename-playlist" class="btn-primary">Save</button>
        <button type="button" data-testid="cancel-rename-playlist" class="btn-quiet" onclick={() => (renamingId = null)}>Cancel</button>
      </div>
    </form>
  </div>
{/if}

{#if confirmDeleteId !== null && selectedPlaylist}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => { if (e.target === e.currentTarget) confirmDeleteId = null; }}>
    <div class="dialog" role="alertdialog" aria-modal="true" aria-labelledby="del-pl">
      <h2 id="del-pl" class="break-words text-lg font-medium">Delete {selectedPlaylist.name}?</h2>
      <p class="mt-2 text-sm text-text-secondary">The videos stay in your library.</p>
      <div class="mt-6 flex gap-3">
        <button data-testid="confirm-delete-playlist" class="btn-danger" onclick={() => handleDelete(confirmDeleteId!)}>Delete</button>
        <button data-testid="cancel-delete-playlist" class="btn" use:focusMe onclick={() => (confirmDeleteId = null)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}

{#if showAdd}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => { if (e.target === e.currentTarget) showAdd = false; }}>
    <div class="dialog flex flex-col" role="dialog" aria-modal="true" aria-labelledby="add-pl">
      <h2 id="add-pl" class="text-lg font-medium">Add videos</h2>
      <input class="field mt-4 shrink-0" placeholder="Search your library" aria-label="Search your library" bind:value={addSearch} oninput={searchLibrary} use:focusMe />
      <div class="mt-3 h-[320px] min-h-0 overflow-y-auto">
        {#if addError}
          <p class="text-sm text-error">{addError}</p>
          <button class="btn mt-3" onclick={searchLibrary}>Try again</button>
        {:else if addResults.length === 0}
          <p class="text-sm text-text-secondary">No videos found.</p>
        {/if}
        {#each addResults as video (video.id)}
          <div class="flex min-w-0 items-center gap-3 border-b border-border-subtle py-2">
            <span class="min-w-0 flex-1 truncate text-sm" title={title(video.name)}>{title(video.name)}</span>
            <button class="btn" disabled={addedIds.has(video.id)} aria-label="Add {title(video.name)}" onclick={() => handleAdd(video)}>{addedIds.has(video.id) ? 'Added' : 'Add'}</button>
          </div>
        {/each}
      </div>
      <button class="btn-primary mt-4 self-start" onclick={() => (showAdd = false)}>Done</button>
    </div>
  </div>
{/if}
