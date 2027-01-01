<script lang="ts">
  import type { Snippet } from 'svelte';

  interface Props {
    title: string;
    body?: string;
    /** A lucide icon. */
    icon?: any;
    /** The one thing to do next: usually a single .btn-primary. */
    children?: Snippet;
  }

  let { title, body, icon: Icon, children }: Props = $props();
</script>

<div class="flex flex-1 flex-col items-center justify-center gap-2 px-6 py-16 text-center">
  {#if Icon}
    <span class="mb-5 grid h-16 w-20 place-items-center rounded-lg border-2 border-text-primary text-copper"><Icon size={24} /></span>
  {/if}
  <h2 class="text-lg font-medium text-text-primary">{title}</h2>
  {#if body}<p class="max-w-[40ch] text-sm text-text-secondary">{body}</p>{/if}
  {#if children}<div class="mt-5 flex flex-wrap justify-center gap-3">{@render children()}</div>{/if}
</div>
