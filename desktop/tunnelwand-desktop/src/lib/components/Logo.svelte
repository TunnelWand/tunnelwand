<script lang="ts">
  let { size = 30 }: { size?: number } = $props();
</script>

<!-- The TunnelWand mark: an arch with a beam of light through it. -->
<svg width={size} height={size} viewBox="4 0 56 64" aria-hidden="true" fill="currentColor">
  <path d="M10.67 17A24 24 0 0 1 56 28V33Z" />
  <path d="M9.2 20.5L56 49V60H8V28A24 24 0 0 1 9.2 20.5Z" />
</svg>
