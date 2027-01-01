<script lang="ts">
  import { onMount, type Snippet } from 'svelte';

  interface Props {
    title: string;
    onclose: () => void;
    /** While true the dialog can't be closed. */
    busy?: boolean;
    children: Snippet;
  }

  let { title, onclose, busy = false, children }: Props = $props();
  let panel: HTMLDivElement;
  const id = $props.id();
  // Read before the dialog's fields mount and take focus themselves.
  const before = typeof document === 'undefined' ? null : (document.activeElement as HTMLElement | null);

  onMount(() => {
    // A field that already focused itself (the PIN boxes) keeps the cursor.
    if (!panel.contains(document.activeElement)) (panel.querySelector<HTMLElement>('[data-autofocus]') ?? panel).focus();
    return () => before?.focus();
  });

  function onkeydown(e: KeyboardEvent) {
    if (e.key === 'Escape') {
      e.preventDefault();
      if (!busy) onclose();
      return;
    }
    if (e.key !== 'Tab') return;
    const items = [...panel.querySelectorAll<HTMLElement>('button:not(:disabled), input:not(:disabled), a[href]')];
    if (!items.length) return;
    const first = items[0];
    const last = items[items.length - 1];
    const at = document.activeElement;
    if (!panel.contains(at) || (e.shiftKey ? at === first : at === last)) {
      e.preventDefault();
      (e.shiftKey ? last : first).focus();
    }
  }
</script>

<svelte:window {onkeydown} />

<!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
<div class="scrim" onclick={(e) => e.target === e.currentTarget && !busy && onclose()}>
  <div bind:this={panel} class="dialog" role="dialog" aria-modal="true" aria-labelledby="{id}-title" tabindex="-1">
    <h2 id="{id}-title" class="break-words text-lg font-medium text-text-primary">{title}</h2>
    {@render children()}
  </div>
</div>
