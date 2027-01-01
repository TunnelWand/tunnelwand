<script lang="ts">
  /** A phone outline for phone lists. The copper dot means it is connected now. */
  let { live = false }: { live?: boolean } = $props();
</script>

<svg width="30" height="52" viewBox="0 0 30 52" aria-hidden="true" class="shrink-0 {live ? '' : 'opacity-45'}">
  <rect x="1" y="1" width="28" height="50" rx="7" fill="none" stroke="currentColor" stroke-width="1.2" />
  {#if live}<circle cx="15" cy="26" r="3.5" class="fill-copper" />{/if}
</svg>
