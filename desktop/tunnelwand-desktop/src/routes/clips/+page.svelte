<script lang="ts">
  import { onMount } from 'svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import Dialog from '$lib/components/SettingsActivityDialog.svelte';
  import { listClips, deleteClip, openWithPlayer, getThumbnail, type Clip } from '$lib/api/tauri';
  import { Play, Trash2, Scissors, ChevronDown, Check } from 'lucide-svelte';
  import { toast } from '$lib/stores/toast';

  let clips = $state<Clip[]>([]);
  let thumbs = $state<Record<number, string>>({});
  let loading = $state(true);
  let loadError = $state(false);
  let activeFilter = $state('All');
  let filterOpen = $state(false);
  let toDelete = $state<Clip | null>(null);
  let deleting = $state(false);

  const filters = [
    { value: 'All', label: 'All clips' },
    { value: 'Completed', label: 'Saved' },
    { value: 'Processing', label: 'Saving' },
    { value: 'Failed', label: "Didn't save" },
  ];
  let activeLabel = $derived(filters.find((f) => f.value === activeFilter)!.label);

  let filteredClips = $derived(
    activeFilter === 'All'
      ? clips
      : clips.filter(c => c.status.toLowerCase() === activeFilter.toLowerCase())
  );

  const isReady = (c: Clip) => c.status.toLowerCase() === 'completed' && !!c.output_path;

  const videoName = (name: string) => name.replace(/\.(mp4|mkv|mov|avi|webm|m4v|wmv|flv|ts|mpg|mpeg)$/i, '');

  function length(secs: number): string {
    const total = Math.max(0, Math.round(secs));
    const h = Math.floor(total / 3600);
    const m = Math.floor((total % 3600) / 60);
    const s = total % 60;
    if (h > 0) return `${h} h ${m} min`;
    if (m > 0) return s ? `${m} min ${s} s` : `${m} min`;
    return `${s} s`;
  }

  function caption(c: Clip): string {
    const status = c.status.toLowerCase();
    if (status === 'processing') return 'Saving';
    if (status === 'failed') return "Didn't save";
    return length(c.end_secs - c.start_secs);
  }

  async function handleDelete() {
    if (!toDelete) return;
    const { id } = toDelete;
    deleting = true;
    try {
      await deleteClip(id);
      clips = clips.filter(c => c.id !== id);
      toast.show('Clip deleted');
    } catch {
      toast.show("Couldn't delete the clip", 'error');
    } finally {
      deleting = false;
      toDelete = null;
    }
  }

  async function handlePlay(outputPath: string) {
    try {
      await openWithPlayer(outputPath);
    } catch {
      toast.show("Couldn't open the clip", 'error');
    }
  }

  async function load() {
    loading = true;
    loadError = false;
    try {
      clips = await listClips();
      for (const c of clips.filter(isReady)) {
        getThumbnail(c.output_path!).then((src) => { if (src) thumbs[c.id] = src; }).catch(() => {});
      }
    } catch {
      loadError = true;
    } finally {
      loading = false;
    }
  }

  onMount(load);
</script>

<svelte:window
  onkeydown={(e) => e.key === 'Escape' && (filterOpen = false)}
  onclick={(e) => { if (!(e.target as Element).closest?.('[data-clip-filter]')) filterOpen = false; }}
/>

<PageShell title="Activity">
  {#snippet toolbar()}
    {#if clips.length > 0}
      <div class="relative" data-clip-filter>
        <button class="btn-quiet" aria-haspopup="true" aria-expanded={filterOpen} onclick={() => (filterOpen = !filterOpen)}>
          {activeLabel} <ChevronDown size={16} strokeWidth={1.75} />
        </button>
        {#if filterOpen}
          <div class="menu absolute right-0 top-full z-20 mt-1 w-48">
            {#each filters as filter}
              <button
                data-testid="clip-filter-{filter.value.toLowerCase()}"
                aria-pressed={activeFilter === filter.value}
                onclick={() => { activeFilter = filter.value; filterOpen = false; }}
                class="flex min-h-10 w-full cursor-pointer items-center justify-between gap-3 rounded-md border-0 bg-transparent px-3 text-left text-sm text-text-primary hover:bg-bg-hover"
              >
                {filter.label}
                {#if activeFilter === filter.value}<Check size={18} strokeWidth={1.75} />{/if}
              </button>
            {/each}
          </div>
        {/if}
      </div>
    {/if}
  {/snippet}

  {#if loading}
    <div class="grid grid-cols-3 gap-5" aria-hidden="true">
      {#each [0, 1, 2] as i (i)}<div class="aspect-[357/196] rounded-[18px] bg-bg-surface"></div>{/each}
    </div>
  {:else if loadError}
    <div class="card flex flex-wrap items-center justify-between gap-4" role="alert">
      <p class="text-sm text-error">Couldn't load your clips.</p>
      <button class="btn" onclick={load}>Try again</button>
    </div>
  {:else if clips.length === 0}
    <div data-testid="clips-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="No clips yet" body="Clips you save show up here." icon={Scissors} />
    </div>
  {:else if filteredClips.length === 0}
    <div data-testid="clips-filtered-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="No clips here" body="Nothing is marked {activeLabel.toLowerCase()}.">
        <button class="btn" onclick={() => (activeFilter = 'All')}>Show all clips</button>
      </EmptyState>
    </div>
  {:else}
    <div data-testid="clips-list" class="grid grid-cols-2 gap-x-5 gap-y-7 pt-1 min-[1100px]:grid-cols-3 min-[1600px]:grid-cols-4">
      {#each filteredClips as clip (clip.id)}
        <div data-testid="clip-item-{clip.id}" class="min-w-0">
          {#snippet picture()}
            {#if thumbs[clip.id]}
              <img src={thumbs[clip.id]} alt="" class="absolute inset-0 h-full w-full object-cover" />
              <span class="absolute inset-x-0 bottom-0 h-1/2 bg-linear-to-t from-black/50 to-transparent" aria-hidden="true"></span>
            {/if}
            <span class="absolute bottom-3.5 left-4.5 text-sm {thumbs[clip.id] ? 'text-white' : clip.status.toLowerCase() === 'failed' ? 'text-error' : 'text-text-secondary'}">{caption(clip)}</span>
          {/snippet}

          {#if isReady(clip)}
            <button
              data-testid="play-clip-{clip.id}"
              onclick={() => handlePlay(clip.output_path!)}
              aria-label="Play {clip.title}"
              class="group relative block aspect-[357/196] w-full cursor-pointer overflow-hidden rounded-[18px] border-0 bg-bg-surface"
            >
              {@render picture()}
              <span class="absolute left-1/2 top-1/2 grid h-12 w-12 -translate-x-1/2 -translate-y-1/2 place-items-center rounded-full bg-bg-raised text-text-primary opacity-0 transition-opacity group-hover:opacity-100 group-focus-visible:opacity-100">
                <Play size={20} strokeWidth={1.75} />
              </span>
            </button>
          {:else}
            <div class="relative aspect-[357/196] w-full overflow-hidden rounded-[18px] bg-bg-surface">
              {@render picture()}
            </div>
          {/if}

          <div class="mt-2.5 flex items-start gap-2">
            <div class="min-w-0 flex-1">
              <h2 data-testid="clip-title-{clip.id}" class="truncate text-base font-medium text-text-primary" title={clip.title}>{clip.title}</h2>
              <p class="truncate text-sm text-text-secondary" title={clip.video_name}>From {videoName(clip.video_name)}</p>
            </div>
            <button data-testid="delete-clip-{clip.id}" class="btn-icon -mt-1.5" aria-label="Delete {clip.title}" onclick={() => (toDelete = clip)}>
              <Trash2 size={18} strokeWidth={1.75} />
            </button>
          </div>
        </div>
      {/each}
    </div>
  {/if}
</PageShell>

{#if toDelete}
  <Dialog title="Delete {toDelete.title}?" busy={deleting} onclose={() => (toDelete = null)}>
    <p class="mt-3 text-sm text-text-secondary">The full video stays as it is.</p>
    <div class="mt-6 flex flex-wrap gap-3">
      <button data-testid="confirm-delete-clip-{toDelete.id}" class="btn-danger" onclick={handleDelete} disabled={deleting}>Delete clip</button>
      <button data-testid="cancel-delete-clip-{toDelete.id}" data-autofocus class="btn" onclick={() => (toDelete = null)} disabled={deleting}>Keep it</button>
    </div>
  </Dialog>
{/if}
