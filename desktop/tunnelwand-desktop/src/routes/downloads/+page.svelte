<script lang="ts">
  import { onMount } from 'svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import { Download, File } from 'lucide-svelte';
  import { listDownloads, deleteDownload, type DownloadEntry } from '$lib/api/tauri';
  import { toast } from '$lib/stores/toast';
  import { formatBytes, parseUtc } from '$lib/utils/format';

  let downloads = $state<DownloadEntry[]>([]);
  let loading = $state(true);
  let error = $state<string | null>(null);

  // Delete confirm
  let confirmDeleteId = $state<number | null>(null);
  let confirming = $derived(downloads.find(d => d.id === confirmDeleteId) ?? null);

  let active = $derived(downloads.filter(d => d.status === 'active' || d.status === 'pending' || d.status === 'downloading'));
  let completed = $derived(downloads.filter(d => d.status === 'completed'));
  let failed = $derived(downloads.filter(d => d.status === 'failed'));

  /** Video titles are shown without the file extension. */
  function displayName(name: string): string {
    return name.replace(/\.(mp4|mkv|mov|avi|webm|m4v)$/i, '');
  }

  function percent(dl: DownloadEntry): number {
    return dl.file_size > 0 ? Math.round((dl.downloaded_bytes / dl.file_size) * 100) : 0;
  }

  function formatDay(value: string | null): string {
    if (!value) return '';
    const d = parseUtc(value);
    if (Number.isNaN(d.getTime())) return '';
    const year = d.getFullYear() === new Date().getFullYear() ? undefined : 'numeric';
    return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year });
  }

  async function handleDelete(id: number) {
    try {
      await deleteDownload(id);
      downloads = downloads.filter(d => d.id !== id);
      toast.show('Removed');
    } catch (e) {
      console.error('Failed to delete download:', e);
      toast.show("Couldn't remove that download", 'error');
    } finally {
      confirmDeleteId = null;
    }
  }

  async function load() {
    loading = true;
    error = null;
    try {
      downloads = await listDownloads();
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    } finally {
      loading = false;
    }
  }

  /** Focus the safe button when a dialog opens. */
  const focusNow = (node: HTMLElement) => node.focus();

  onMount(load);
</script>

<svelte:window onkeydown={(e) => e.key === 'Escape' && (confirmDeleteId = null)} />

{#snippet toolbar()}
  <button class="btn-quiet" onclick={load}>Refresh</button>
{/snippet}

{#snippet name(dl: DownloadEntry)}
  <p class="truncate text-base font-medium" title={dl.file_name}>{displayName(dl.file_name)}</p>
{/snippet}

{#snippet remove(dl: DownloadEntry, group: string)}
  <button class="btn-quiet !text-text-primary" data-testid="download-remove-{group}-{dl.id}" onclick={() => (confirmDeleteId = dl.id)} aria-label="Remove download {dl.file_name}">Remove</button>
{/snippet}

<PageShell title="Downloads" {toolbar}>
  {#if loading}
    <div class="h-48 shrink-0 rounded-xl bg-bg-surface" aria-hidden="true"></div>
  {:else if error}
    <EmptyState title="Couldn't load downloads" body={error}>
      <button class="btn-primary" onclick={load}>Try again</button>
    </EmptyState>
  {:else if downloads.length === 0}
    <div data-testid="downloads-empty" class="flex flex-1 flex-col">
      <EmptyState title="No downloads" body="Downloads started from a phone show up here." icon={Download} />
    </div>
  {:else}
    {#if active.length > 0}
      <section class="flex shrink-0 flex-col gap-3">
        <h2 class="text-base font-medium">Now</h2>
        <div data-testid="downloads-active-list" class="rows">
          {#each active as dl (dl.id)}
            <div data-testid="download-active-{dl.id}" class="row flex-wrap">
              <File size={20} strokeWidth={1.75} class="shrink-0" />
              <div class="min-w-0 flex-1 basis-40">
                {@render name(dl)}
                <p class="text-sm text-text-secondary">{formatBytes(dl.file_size)}{dl.status === 'pending' ? '. Waiting to start' : ''}</p>
              </div>
              <div class="w-[260px] shrink-0">
                <div class="mb-2 flex justify-between text-sm tabular-nums text-text-secondary">
                  <span>{dl.speed_bps > 0 ? `${formatBytes(dl.speed_bps)} a second` : ''}</span>
                  <span>{percent(dl)}%</span>
                </div>
                <div class="bar" role="progressbar" aria-label="Download progress" aria-valuenow={percent(dl)} aria-valuemin="0" aria-valuemax="100"><span style="width: {percent(dl)}%"></span></div>
              </div>
              {@render remove(dl, 'active')}
            </div>
          {/each}
        </div>
      </section>
    {/if}

    {#if completed.length > 0}
      <section class="flex shrink-0 flex-col gap-3">
        <h2 class="text-base font-medium">Done</h2>
        <div data-testid="downloads-completed-list" class="rows">
          {#each completed as dl (dl.id)}
            <div data-testid="download-completed-{dl.id}" class="row">
              <File size={20} strokeWidth={1.75} class="shrink-0" />
              <div class="min-w-0 flex-1">
                {@render name(dl)}
                <p class="truncate text-sm text-text-secondary">{formatBytes(dl.file_size)}{formatDay(dl.completed_at) ? `. ${formatDay(dl.completed_at)}` : ''}</p>
              </div>
              {@render remove(dl, 'completed')}
            </div>
          {/each}
        </div>
      </section>
    {/if}

    {#if failed.length > 0}
      <section class="flex shrink-0 flex-col gap-3">
        <h2 class="text-base font-medium">Didn't finish</h2>
        <div data-testid="downloads-failed-list" class="rows">
          {#each failed as dl (dl.id)}
            <div data-testid="download-failed-{dl.id}" class="row">
              <File size={20} strokeWidth={1.75} class="shrink-0" />
              <div class="min-w-0 flex-1">
                {@render name(dl)}
                <p class="break-words text-sm text-error">{dl.error ?? 'Something went wrong'}</p>
              </div>
              {@render remove(dl, 'failed')}
            </div>
          {/each}
        </div>
      </section>
    {/if}
  {/if}
</PageShell>

{#if confirming}
  {@const dl = confirming}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (confirmDeleteId = null)}>
    <div class="dialog" role="alertdialog" aria-modal="true" aria-labelledby="remove-download-title">
      <h2 id="remove-download-title" class="break-words text-lg font-medium">Remove {displayName(dl.file_name)}?</h2>
      <p class="mt-2 text-sm text-text-secondary">It will be taken off this list.</p>
      <div class="mt-6 flex gap-3">
        <button class="btn-danger" data-testid="confirm-delete-download-{dl.id}" onclick={() => handleDelete(dl.id)}>Remove</button>
                <button class="btn" data-testid="cancel-delete-download-{dl.id}" use:focusNow onclick={() => (confirmDeleteId = null)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}
