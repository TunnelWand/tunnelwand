<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { Search, X } from 'lucide-svelte';
  import { getDashboardStats } from '$lib/api/tauri';
  import { searchSubmitPath } from '$lib/utils/search';

  interface Props {
    value?: string;
    /** Called as the person types. Without it, Enter opens the search page. */
    oninput?: (value: string) => void;
    onclear?: () => void;
    testid?: string;
    autofocus?: boolean;
    /** Change this to count the videos again, e.g. after a scan. */
    version?: number;
  }

  let { value = $bindable(''), oninput, onclear, testid, autofocus = false, version = 0 }: Props = $props();
  let total = $state<number | null>(null);
  let input: HTMLInputElement;

  $effect(() => {
    void version;
    getDashboardStats().then((s) => (total = s?.total_videos ?? null)).catch(() => (total = null));
  });

  onMount(() => {
    if (autofocus) input.focus();
  });

  let placeholder = $derived(!total ? 'Search videos' : `Search ${total.toLocaleString('en-US')} video${total === 1 ? '' : 's'}`);

  function submit(e: SubmitEvent) {
    e.preventDefault();
    const to = searchSubmitPath(value, !!oninput);
    if (to) goto(to);
  }
</script>

<form role="search" onsubmit={submit} class="relative w-[300px] max-w-full">
  <Search size={18} strokeWidth={1.75} class="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-text-secondary" />
  <input bind:this={input} type="text" class="field !pl-11 {onclear && value ? '!pr-11' : ''}" data-testid={testid} {placeholder} aria-label="Search videos" bind:value
    oninput={(e) => oninput?.(e.currentTarget.value)} />
  {#if onclear && value}
    <button type="button" data-testid="search-clear-btn" aria-label="Clear search" class="btn-icon absolute right-1 top-1/2 -translate-y-1/2" onclick={() => { onclear(); input.focus(); }}>
      <X size={18} strokeWidth={1.75} />
    </button>
  {/if}
</form>
