<script lang="ts">
  import { ChevronDown, Check } from 'lucide-svelte';
  import { menuKeys } from './libraryShared.svelte';

  interface Option { value: string; label: string; note?: string; warning?: string }
  interface Props {
    /** Read out by screen readers. */
    name: string;
    value: string;
    options: Option[];
    onchange: (value: string) => void;
    align?: 'left' | 'right';
    testid?: string;
  }

  let { name, value, options, onchange, align = 'left', testid }: Props = $props();
  let open = $state(false);
  let trigger: HTMLButtonElement;
  let current = $derived(options.find((o) => o.value === value) ?? options[0]);

  function close() {
    open = false;
    trigger?.focus({ preventScroll: true });
  }
</script>

<div class="relative min-w-0">
  <button bind:this={trigger} type="button" data-testid={testid} aria-haspopup="menu" aria-expanded={open} aria-label="{name}: {current?.label}"
    onclick={() => (open = !open)}
    class="flex min-h-11 max-w-[220px] cursor-pointer items-center gap-1.5 border-0 bg-transparent text-base text-text-secondary hover:text-text-primary">
    <span class="truncate" title={current?.label}>{current?.label}</span>
    <ChevronDown size={18} strokeWidth={1.75} class="shrink-0" />
  </button>
  {#if open}
    <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
    <div class="fixed inset-0 z-40" onclick={close}></div>
    <div use:menuKeys={close} role="menu" tabindex="-1" aria-label={name}
      class="menu absolute top-full z-50 flex max-h-[50vh] w-[280px] flex-col overflow-y-auto {align === 'right' ? 'right-0' : 'left-0'}">
      {#each options as o (o.value)}
        <button type="button" role="menuitemradio" aria-checked={o.value === value}
          onclick={() => { close(); onchange(o.value); }}
          class="flex min-h-12 w-full shrink-0 cursor-pointer items-center gap-3 rounded-md border-0 bg-transparent px-3.5 py-1 text-left text-base text-text-primary hover:bg-bg-hover focus:bg-bg-hover">
          <span class="min-w-0 flex-1">
            <span class="block truncate" title={o.label}>{o.label}</span>
            {#if o.warning}<span class="block text-xs text-warning">{o.warning}</span>{/if}
          </span>
          {#if o.note}<span class="shrink-0 text-sm text-text-secondary">{o.note}</span>{/if}
          {#if o.value === value}<Check size={18} strokeWidth={1.75} class="shrink-0" />{/if}
        </button>
      {/each}
    </div>
  {/if}
</div>
