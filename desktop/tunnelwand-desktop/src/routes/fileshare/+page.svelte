<script lang="ts">
  import { onMount } from 'svelte';
  import { open } from '@tauri-apps/plugin-dialog';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import { File } from 'lucide-svelte';
  import {
    listSharedFiles, shareFile, removeSharedFile,
    type SharedFile
  } from '$lib/api/tauri';
  import { toast } from '$lib/stores/toast';
  import { formatBytes, parseUtc } from '$lib/utils/format';

  let loading = $state(true);
  let loadFailed = $state(false);
  let files = $state<SharedFile[]>([]);

  // Share a file dialog
  let sharing = $state(false);
  let path = $state('');
  let saving = $state(false);
  let shareError = $state('');
  // Stop sharing dialog
  let stopping = $state<SharedFile | null>(null);

  function getTypeLabel(file: SharedFile): string {
    const mime = file.mime_type ?? '';
    const ext = file.file_name.includes('.') ? file.file_name.split('.').pop()!.toUpperCase() : '';
    if (ext) return ext;
    if (mime.startsWith('video/')) return 'Video';
    if (mime.startsWith('image/')) return 'Image';
    return 'File';
  }

  function formatDay(value: string): string {
    const d = parseUtc(value);
    if (Number.isNaN(d.getTime())) return '';
    const year = d.getFullYear() === new Date().getFullYear() ? undefined : 'numeric';
    return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year });
  }

  function openShare() {
    path = '';
    shareError = '';
    sharing = true;
  }

  async function chooseFile() {
    shareError = '';
    try {
      const result = await open({ multiple: false, directory: false, title: 'Choose a file to share' });
      const chosen = Array.isArray(result) ? result[0] : result;
      if (chosen) path = chosen;
    } catch (e) {
      console.error('Failed to open the file picker:', e);
      shareError = "Couldn't open the file picker.";
    }
  }

  async function handleShare() {
    if (!path || saving) return;
    saving = true;
    shareError = '';
    try {
      const shared = await shareFile(path);
      files = [shared, ...files];
      sharing = false;
      toast.show('File shared');
    } catch (e) {
      console.error('Failed to share file:', e);
      shareError = "Couldn't share that file. Check that it still exists.";
    } finally {
      saving = false;
    }
  }

  async function handleDelete(id: number) {
    stopping = null;
    try {
      await removeSharedFile(id);
      files = files.filter(f => f.id !== id);
      toast.show('Stopped sharing');
    } catch (e) {
      console.error('Failed to remove shared file:', e);
      toast.show("Couldn't stop sharing that file", 'error');
    }
  }

  async function load() {
    loading = true;
    loadFailed = false;
    try {
      files = await listSharedFiles();
    } catch (e) {
      console.error('Failed to load shared files:', e);
      loadFailed = true;
    } finally {
      loading = false;
    }
  }

  /** Focus the safe button when a dialog opens. */
  const focusNow = (node: HTMLElement) => node.focus();

  onMount(load);
</script>

<svelte:window
  onkeydown={(e) => {
    if (e.key !== 'Escape') return;
    sharing = false;
    stopping = null;
  }}
/>

{#snippet toolbar()}
  <button class="btn-primary" data-testid="share-file-btn" onclick={openShare}>Share a file</button>
{/snippet}

{#snippet rows(list: string, suffix: string, className: string)}
  <div data-testid={list} class="rows {className}">
    {#each files as file (file.id)}
      <div data-testid="fileshare-item-{suffix}{file.id}" class="row">
        <File size={20} strokeWidth={1.75} class="shrink-0" />
        <div class="min-w-0 flex-1">
          <p class="truncate text-base font-medium" title={file.file_name}>{file.file_name}</p>
          <p class="truncate text-sm text-text-secondary">{getTypeLabel(file)}, {formatBytes(file.file_size)}. {formatDay(file.created_at)}</p>
        </div>
        <a
          class="btn-quiet !text-text-primary"
          data-testid="fileshare-download-{suffix}{file.id}"
          href={file.file_path}
          download={file.file_name}
          aria-label={`Save a copy of ${file.file_name}`}
        >Save a copy</a>
        <button
          class="btn-quiet !text-text-primary"
          data-testid="fileshare-remove-{suffix}{file.id}"
          onclick={() => (stopping = file)}
          aria-label={`Stop sharing ${file.file_name}`}
        >Stop sharing</button>
      </div>
    {/each}
  </div>
{/snippet}

<PageShell title="Shared files" toolbar={files.length ? toolbar : undefined}>
  {#if loading}
    <div class="h-48 shrink-0 rounded-xl bg-bg-surface" aria-hidden="true"></div>
  {:else if loadFailed}
    <EmptyState title="Couldn't load shared files" body="Something went wrong while reading the list.">
      <button class="btn-primary" onclick={load}>Try again</button>
    </EmptyState>
  {:else if files.length === 0}
    <div data-testid="fileshare-empty" class="flex flex-1 flex-col">
      <EmptyState title="Nothing shared yet" body="Files you share are listed here. Phones can’t download them yet." icon={File}>
        <button class="btn-primary" data-testid="share-file-btn" onclick={openShare}>Share a file</button>
      </EmptyState>
    </div>
  {:else}
    <div class="flex shrink-0 flex-col gap-4">
      {@render rows('fileshare-list', '', 'hidden md:block')}
      {@render rows('fileshare-list-mobile', 'mobile-', 'md:hidden')}
      <p class="text-sm text-text-secondary">Phones can’t download these yet.</p>
    </div>
  {/if}
</PageShell>

{#if sharing}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (sharing = false)}>
    <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="share-title">
      <h2 id="share-title" class="text-lg font-medium">Share a file</h2>
      <p class="mt-2 text-sm text-text-secondary">It’s added to your shared list. Phones can’t download it yet.</p>
      <label class="mt-5 block text-sm text-text-secondary">
        File
        <input class="field mt-2" type="text" readonly value={path} placeholder="No file chosen" title={path} />
      </label>
            <button class="btn mt-3" use:focusNow onclick={chooseFile}>Choose a file</button>
      {#if shareError}
        <p class="mt-3 text-sm text-error" role="alert">{shareError}</p>
      {/if}
      <div class="mt-6 flex gap-3">
        <button class="btn-primary" data-testid="share-confirm" onclick={handleShare} disabled={!path || saving}>Share</button>
        <button class="btn-quiet" onclick={() => (sharing = false)}>Cancel</button>
      </div>
    </div>
  </div>
{/if}

{#if stopping}
  {@const file = stopping}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (stopping = null)}>
    <div class="dialog" role="alertdialog" aria-modal="true" aria-labelledby="stop-title">
      <h2 id="stop-title" class="break-words text-lg font-medium">Stop sharing {file.file_name}?</h2>
      <p class="mt-2 text-sm text-text-secondary">It leaves this list. The file stays on your computer.</p>
      <div class="mt-6 flex gap-3">
        <button class="btn-danger" data-testid="fileshare-confirm-remove" onclick={() => handleDelete(file.id)}>Stop sharing</button>
                <button class="btn" use:focusNow onclick={() => (stopping = null)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}
