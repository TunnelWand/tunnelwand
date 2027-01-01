<script lang="ts">
  import { onMount } from 'svelte';
  import { Search } from 'lucide-svelte';
  import { getDashboardStats } from '$lib/api/tauri';

  let count = $state<number | null>(null);

  onMount(() => {
    getDashboardStats().then((s) => (count = s.total_videos)).catch(() => {});
  });
</script>

<a href="/search" class="flex min-h-12 w-[220px] items-center gap-3 rounded-lg bg-bg-surface px-5 text-sm text-text-secondary no-underline hover:bg-bg-raised min-[1100px]:w-[300px]">
  <Search size={18} strokeWidth={1.75} class="shrink-0" />
  <span class="truncate">{count ? `Search ${count.toLocaleString('en-US')} videos` : 'Search videos'}</span>
</a>
