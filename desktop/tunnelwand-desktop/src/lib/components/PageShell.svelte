<script lang="ts">
  import { onMount, type Snippet } from 'svelte';
  import { page } from '$app/stores';
  import { listen, type UnlistenFn } from '@tauri-apps/api/event';
  import { getServerStatus } from '$lib/api/server';
  import { isCurrent, sectionFor } from '$lib/nav';

  interface Props {
    /** Shown only when it differs from the section's name, e.g. a playlist or a video. */
    title: string;
    children: Snippet;
    /** Buttons for this page. They sit on the tabs row, on the right. */
    toolbar?: Snippet;
    /** Search or similar, at the top right beside the sharing status. */
    top?: Snippet;
    /** When provided and there is no toolbar, a Refresh button calls this. */
    onRefresh?: () => void;
    /** False lets the page manage its own scrolling (chat, player). */
    scroll?: boolean;
  }

  let { title, children, toolbar, top, onRefresh, scroll = true }: Props = $props();

  let path = $derived($page.url.pathname);
  let section = $derived(sectionFor(path));
  let onTab = $derived(section?.tabs.some((t) => isCurrent(path, t.path)) ?? false);
  let heading = $derived(onTab && section ? section.label : title);
  let sharing = $state<boolean | null>(null);

  onMount(() => {
    let off: UnlistenFn | undefined;
    const read = () => getServerStatus().then((s) => (sharing = s.running)).catch(() => (sharing = null));
    read();
    listen('server-status-changed', read).then((fn) => (off = fn)).catch(() => {});
    return () => off?.();
  });
</script>

<div class="flex min-h-0 w-full min-w-0 flex-1 flex-col gap-6 py-7 pl-3 pr-10 {scroll ? 'overflow-y-auto overflow-x-hidden' : 'overflow-hidden'}">
  <header class="flex shrink-0 flex-col gap-5">
    <div class="flex min-w-0 flex-wrap items-center justify-between gap-4">
      <h1 class="min-w-0 truncate text-xl font-normal tracking-tight text-text-primary">{heading}</h1>
      <div class="flex items-center gap-5">
        {@render top?.()}
        {#if sharing !== null}
          <a href="/" class="flex items-center gap-2 text-sm text-text-primary no-underline">
            <span class="dot {sharing ? '' : 'dot-off'}"></span>{sharing ? 'Sharing on' : 'Sharing off'}
          </a>
        {/if}
      </div>
    </div>
    {#if section?.tabs.length || toolbar || onRefresh}
      <div class="flex min-w-0 flex-wrap items-center justify-between gap-3">
        {#if section?.tabs.length}
          <nav aria-label={section.label} class="tabs">
            {#each section.tabs as t (t.path)}
              <a class="tab" href={t.path} data-testid="nav-{t.label.toLowerCase().replace(/ /g, '-')}" aria-current={isCurrent(path, t.path) ? 'page' : undefined}>{t.label}</a>
            {/each}
          </nav>
        {/if}
        <div class="ml-auto flex flex-wrap items-center gap-2">
          {#if toolbar}{@render toolbar()}{:else if onRefresh}<button class="btn" onclick={onRefresh}>Refresh</button>{/if}
        </div>
      </div>
    {/if}
  </header>

  {@render children()}
</div>
