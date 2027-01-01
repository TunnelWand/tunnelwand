<script lang="ts">
  import { ArrowUpRight } from 'lucide-svelte';
  import type { PairedDevice } from '$lib/api/tauri';
  import { isDeviceOnline } from '$lib/utils/deviceStatus';

  let { devices, sharing, hint }: { devices: PairedDevice[]; sharing: boolean; hint: string } = $props();

  function seen(device: PairedDevice): string {
    if (!sharing) return 'Can’t connect';
    if (isDeviceOnline(device)) return 'Connected';
    const diff = (Date.now() - new Date(device.last_seen_at + 'Z').getTime()) / 1000;
    const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? '' : 's'} ago`;
    if (diff < 3600) return plural(Math.max(1, Math.floor(diff / 60)), 'minute');
    if (diff < 86400) return plural(Math.floor(diff / 3600), 'hour');
    return plural(Math.floor(diff / 86400), 'day');
  }
</script>

<section class="card flex min-w-0 flex-1 flex-col">
  <a href="/pair" class="flex items-center justify-between text-base text-text-secondary no-underline">
    {devices.length ? `Phones, ${devices.length}` : 'Phones'}
    <ArrowUpRight size={20} strokeWidth={1.75} class="text-text-primary" />
  </a>

  {#if devices.length === 0}
    <div class="flex flex-1 flex-col items-center justify-center gap-2 text-center">
      <span class="mb-4 h-17 w-9 rounded-sm border-2 border-dashed border-text-primary" aria-hidden="true"></span>
      <h2 class="text-lg font-medium">No phones yet</h2>
      <p class="text-sm text-text-secondary">{hint}</p>
      <a class="btn mt-2" href="/pair">Add a phone</a>
    </div>
  {:else}
    <ul class="mt-3 flex flex-1 flex-col justify-around gap-2">
      {#each devices.slice(0, 3) as device (device.device_id)}
        {@const online = sharing && isDeviceOnline(device)}
        <li class="flex min-w-0 items-center gap-4">
          <span class="grid h-12 w-7 shrink-0 place-items-center rounded-sm border {online ? 'border-text-primary' : 'border-text-secondary/60'}" aria-hidden="true">
            {#if online}<span class="dot"></span>{/if}
          </span>
          <span class="min-w-0">
            <span class="block truncate text-base font-medium" title={device.device_name}>{device.device_name}</span>
            <span class="block text-sm text-text-secondary">{seen(device)}</span>
          </span>
        </li>
      {/each}
    </ul>
    {#if devices.length > 3}
      <a href="/pair" class="mt-1 text-sm text-text-secondary">{devices.length - 3} more</a>
    {/if}
  {/if}
</section>
