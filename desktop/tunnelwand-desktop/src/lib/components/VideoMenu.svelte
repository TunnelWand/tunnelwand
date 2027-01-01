<script lang="ts">
  import { onMount, onDestroy, tick } from 'svelte';
  import { goto } from '$app/navigation';
  import { Play, Users, ArrowUpRight, ListPlus, ChevronLeft, X } from 'lucide-svelte';
  import { openWithPlayer, listVideoPlayers } from '$lib/api/media';
  import { listPlaylists, addToPlaylist, type Playlist } from '$lib/api/playlists';
  import { watchSession } from '$lib/stores/watchSession.svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';
  import { menuKeys } from './libraryShared.svelte';

  interface Props {
    x: number;
    y: number;
    video: { id: number; path: string; name: string; mediaType?: string | null };
    onplay: () => void;
    onclose: () => void;
    /** Extra item at the end, e.g. "Remove from favorites". */
    extra?: { label: string; testid?: string; run: () => void };
  }

  let { x, y, video, onplay, onclose, extra }: Props = $props();

  let isVideo = $derived((video.mediaType ?? 'video') === 'video');
  let playable = $derived(isVideo || video.mediaType === 'audio');
  let players = $state<[string, string][]>([]);
  let playlists = $state<Playlist[] | null>(null);
  let menu: HTMLDivElement;
  let pos = $state({ left: 0, top: 0 });
  // Read before the menu takes focus, so it can be given back.
  const opener = document.activeElement as HTMLElement | null;

  const item = 'flex min-h-12 w-full shrink-0 cursor-pointer items-center gap-3.5 rounded-md border-0 bg-transparent px-3.5 text-left text-base text-text-primary hover:bg-bg-hover focus:bg-bg-hover disabled:opacity-50';

  async function place() {
    await tick();
    if (!menu) return;
    pos = {
      left: Math.max(8, Math.min(x, innerWidth - menu.offsetWidth - 8)),
      top: Math.max(8, Math.min(y, innerHeight - menu.offsetHeight - 8)),
    };
  }

  onMount(() => {
    place();
    listVideoPlayers()
      .then((list) => {
        players = list.filter(([bin]) => bin !== 'xdg-open');
        place();
      })
      .catch(() => {});
  });
  let closed = false;
  onDestroy(() => {
    closed = true;
    opener?.focus?.({ preventScroll: true });
  });

  async function openWith(player?: string) {
    onclose();
    try {
      await openWithPlayer(video.path, player);
    } catch (e) {
      console.error('Open with failed:', e);
      toast.show("Couldn't open the file.", 'error');
    }
  }

  async function watchTogether() {
    const { path, name } = video;
    onclose();
    // The index has no duration; the backend resolves it from the library.
    const session = await watchSession.watchTogether(path, name);
    if (session) goto('/watchtogether');
    else toast.show(friendlyError(watchSession.error, "Couldn't start the party."), 'error');
  }

  async function showPlaylists() {
    try {
      const list = await listPlaylists();
      if (closed) return;
      playlists = list;
      await place();
      if (closed) return;
      menu.querySelector<HTMLElement>('[role="menuitem"]')?.focus();
    } catch (e) {
      console.error('Failed to load playlists:', e);
      if (closed) return;
      toast.show("Couldn't load playlists.", 'error');
    }
  }

  async function add(list: Playlist) {
    const id = video.id;
    onclose();
    try {
      await addToPlaylist(list.id, id);
      toast.show(`Added to ${list.name}.`);
    } catch (e) {
      console.error('Failed to add to playlist:', e);
      toast.show("Couldn't add to the playlist.", 'error');
    }
  }
</script>

<svelte:window onresize={onclose} />
<!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
<div class="fixed inset-0 z-40" onclick={onclose} oncontextmenu={(e) => { e.preventDefault(); onclose(); }}></div>
<div
  bind:this={menu}
  use:menuKeys={onclose}
  role="menu"
  tabindex="-1"
  aria-label="Actions for {video.name}"
  class="menu fixed z-50 flex max-h-[calc(100vh-16px)] w-[300px] flex-col overflow-y-auto"
  style="left: {pos.left}px; top: {pos.top}px;"
>
  {#if playlists}
    <button type="button" role="menuitem" class={item} onclick={() => { playlists = null; place(); }}><ChevronLeft size={18} strokeWidth={1.75} />Back</button>
    {#each playlists as list (list.id)}
      <button type="button" role="menuitem" class={item} onclick={() => add(list)}><span class="min-w-0 truncate" title={list.name}>{list.name}</span></button>
    {:else}
      <a role="menuitem" class="{item} no-underline" href="/playlists">Make a playlist first</a>
    {/each}
  {:else}
    <button type="button" role="menuitem" class={item} onclick={() => { onclose(); onplay(); }}><Play size={18} strokeWidth={1.75} />{playable ? 'Play here' : 'Open'}</button>
    {#if isVideo}
      <button type="button" role="menuitem" class={item} onclick={watchTogether} disabled={watchSession.busy}>
        <Users size={18} strokeWidth={1.75} />{watchSession.active ? 'Play in this party' : 'Watch together'}
      </button>
    {/if}
    <button type="button" role="menuitem" class={item} onclick={() => openWith()}><ArrowUpRight size={18} strokeWidth={1.75} />Open with default player</button>
    {#each players as [bin, label] (bin)}
      <button type="button" role="menuitem" class={item} onclick={() => openWith(bin)}><ArrowUpRight size={18} strokeWidth={1.75} /><span class="min-w-0 truncate">Open with {label}</span></button>
    {/each}
    {#if playable}
      <button type="button" role="menuitem" class={item} onclick={showPlaylists}><ListPlus size={18} strokeWidth={1.75} />Add to playlist</button>
    {/if}
    {#if extra}
      <button type="button" role="menuitem" data-testid={extra.testid} class={item} onclick={() => { onclose(); extra.run(); }}><X size={18} strokeWidth={1.75} />{extra.label}</button>
    {/if}
  {/if}
</div>
