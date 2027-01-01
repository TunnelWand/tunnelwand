<script lang="ts">
  import { onMount, onDestroy, untrack } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/stores';
  import { listen, type UnlistenFn } from '@tauri-apps/api/event';
  import { Smartphone } from 'lucide-svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import Logo from '$lib/components/Logo.svelte';
  import PhoneGlyph from '$lib/components/PhoneGlyph.svelte';
  import { toast } from '$lib/stores/toast';
  import {
    generatePairingQr, listPairedDevices, removePairedDevice, revokeAllDevices, deleteAllDevices, setDeviceRecoveryApproval, cancelPairingCodes,
    getServerStatus, startServer,
    type PairedDevice
  } from '$lib/api/tauri';
  import { pairedDevices, serverStatus } from '$lib/stores/app';
  import { friendlyError } from '$lib/utils/errors';
  import {
    PairingCodeController, classifyDevicesChange, fingerprintGroups, formatCountdown,
    formatFingerprint, pairingErrorText, type DevicesChange, type PairingCodeState
  } from './pairing';

  // =============================================================================
  // State
  // =============================================================================

  let pairing = $state<PairingCodeState>({
    info: null, expiresAt: 0, spent: null, loading: null, error: '', retryAt: 0
  });
  let now = $state(Date.now());
  let prevQrBase64 = $state<string | null>(null);
  let qrReady = $state(false);
  let devices = $state<PairedDevice[]>([]);
  // The list from the last devices-changed event, to tell what the next one was.
  let lastDeviceEvent: PairedDevice[] | null = null;
  let refreshNotice = $state('');
  let refreshNoticeTimeoutId: ReturnType<typeof setTimeout> | null = null;
  type CopyKey = 'address' | 'code' | 'fingerprint';
  let copyState = $state<'idle' | 'copied' | 'failed'>('idle');
  let copyKey = $state<CopyKey | null>(null);
  let copyTimeoutId: ReturnType<typeof setTimeout> | null = null;
  let fingerprintEl = $state<HTMLElement | null>(null);
  let addressEl = $state<HTMLElement | null>(null);
  let codeEl = $state<HTMLElement | null>(null);

  // The add view. Codes exist only while it is open.
  let addRequested = $state(false);
  let adding = $derived(addRequested || $page.url.searchParams.has('add'));
  let typing = $state(false);

  let listState = $state<'loading' | 'ready' | 'failed'>('loading');
  let selectedId = $state<string | null>($page.url.searchParams.get('device'));
  let activeDevices = $derived(devices.filter((d) => !d.is_revoked));
  let removedDevices = $derived(devices.filter((d) => d.is_revoked));
  let selected = $derived(devices.find((d) => d.device_id === selectedId) ?? activeDevices[0] ?? devices[0] ?? null);
  let removing = $state<PairedDevice | null>(null);
  let removingAll = $state(false);
  let deleteRecords = $state(false);
  let destroyed = false;
  let tickId: ReturnType<typeof setInterval> | null = null;

  let status = $derived($serverStatus ?? { running: false, ip: '', port: 0, uptime: 0 });
  let startingServer = $state(false);
  let startError = $state('');

  let info = $derived(pairing.info);
  let qrBase64 = $derived(info?.qr_base64 ?? null);
  let loading = $derived(pairing.loading !== null);
  // Cover the QR while it can't be scanned: first load, Regenerate, or a spent code.
  let qrCovered = $derived(loading && (!info || pairing.loading === 'manual' || pairing.spent !== null));
  let remainingMs = $derived(pairing.expiresAt - now);
  let fingerprint = $derived(info?.cert_sha256 ? fingerprintGroups(info.cert_sha256) : []);

  let unlistenStatus: UnlistenFn | null = null;
  let unlistenDevices: UnlistenFn | null = null;

  // =============================================================================
  // Server Status
  // =============================================================================

  async function refreshServerStatus(): Promise<void> {
    try {
      const s = await getServerStatus();
      serverStatus.set({
        running: s.running,
        ip: s.ip,
        port: s.port,
        uptime: s.uptime_secs
      });
    } catch (e) {
      console.error('Failed to get server status:', e);
    }
  }

  async function handleStartServer(): Promise<void> {
    if (startingServer) return;
    startingServer = true;
    startError = '';
    try {
      await startServer();
      await refreshServerStatus();
    } catch (e) {
      console.error('Failed to start server:', e);
      // Shown in the view itself: a toast would sit behind this modal dialog.
      startError = friendlyError(e, "Couldn't start sharing");
    } finally {
      startingServer = false;
    }
  }

  // =============================================================================
  // Pairing code
  // =============================================================================

  const controller = new PairingCodeController({
    fetch: async () => {
      const next = await generatePairingQr();
      // The view closed while this was on its way: that code must not stay usable.
      if (destroyed || !adding) void cancelPairingCodes().catch(() => {});
      return next;
    },
    describeError: (e) => pairingErrorText(friendlyError(e, '')),
    onChange: (next) => {
      const oldQr = pairing.info?.qr_base64 ?? null;
      const newQr = next.info?.qr_base64 ?? null;
      if (newQr !== oldQr) {
        // Keep the old image on screen until the new one has decoded.
        prevQrBase64 = newQr ? oldQr : null;
        qrReady = false;
      }
      pairing = next;
      now = Date.now();
    }
  });

  // A fresh code when the add view opens, and whenever the server starts or its
  // address changes, so a restarted server never shows the old code or
  // certificate.
  $effect(() => {
    const key = adding && status.running ? `${status.ip}:${status.port}` : null;
    untrack(() => controller.setServer(key));
  });

  function openAdd(): void {
    typing = false;
    addRequested = true;
  }

  function closeAdd(): void {
    if (!adding) return;
    addRequested = false;
    typing = false;
    controller.stop();
    void cancelPairingCodes().catch(() => {});
    refreshNotice = '';
    copyState = 'idle';
    copyKey = null;
    if ($page.url.searchParams.has('add')) void goto('/pair', { replaceState: true });
  }

  /** Focus the safe button when a dialog opens. */
  const focusNow = (node: HTMLElement) => node.focus();

  function modal(node: HTMLDialogElement) {
    node.showModal();
    node.focus(); // not a button, so no ring until the keyboard is used
    return { destroy: () => node.close() };
  }

  function regenerate(): void {
    void controller.refresh('manual');
  }

  function onQrLoaded() {
    qrReady = true;
    prevQrBase64 = null;
  }

  async function copy(key: CopyKey, text: string, el: HTMLElement | null): Promise<void> {
    if (!info) return;
    if (copyTimeoutId) clearTimeout(copyTimeoutId);
    copyKey = key;
    try {
      await navigator.clipboard.writeText(text);
      copyState = 'copied';
    } catch (e) {
      console.error('Copy failed:', e);
      copyState = 'failed';
      // Select it instead so Ctrl+C works.
      if (el) getSelection()?.selectAllChildren(el);
    }
    copyTimeoutId = setTimeout(() => {
      copyState = 'idle';
      copyTimeoutId = null;
    }, copyState === 'copied' ? 2_500 : 8_000);
  }

  // Briefly surfaces a notice near the QR code, e.g. to explain why it just
  // swapped out from under the user. Auto-clears after a few seconds.
  function showRefreshNotice(message: string, durationMs = 5_000): void {
    refreshNotice = message;
    if (refreshNoticeTimeoutId) clearTimeout(refreshNoticeTimeoutId);
    refreshNoticeTimeoutId = setTimeout(() => {
      refreshNotice = '';
      refreshNoticeTimeoutId = null;
    }, durationMs);
  }

  // =============================================================================
  // Device Management
  // =============================================================================

  function showDevices(list: PairedDevice[]): void {
    devices = list;
    pairedDevices.set(list);
  }

  function onDevicesEvent(list: PairedDevice[]): void {
    // Compared only once a first list is known, so the initial load is not a "pairing".
    const change = lastDeviceEvent ? classifyDevicesChange(lastDeviceEvent, list) : 'other';
    lastDeviceEvent = list;
    showDevices(list);
    if (change !== 'other') void onDevicePaired(change);
  }

  const PAIRED_NOTICE: Record<Exclude<DevicesChange, 'other'>, string> = {
    paired: 'A new device paired. Here is a new code.',
    'paired-again': 'A device paired again. Here is a new code.'
  };

  // The phone most likely used the code on screen, so replace it. Say so only
  // if a new code actually arrived; a failure shows the error instead.
  async function onDevicePaired(change: Exclude<DevicesChange, 'other'>): Promise<void> {
    if (await controller.replaceUsedCode()) showRefreshNotice(PAIRED_NOTICE[change]);
  }

  // A fetched list is only shown. Pairings are judged from events alone, so a
  // fetch that lands next to an event (e.g. after Revoke) is not one.
  async function loadDevices(): Promise<void> {
    try {
      const list = await listPairedDevices();
      lastDeviceEvent ??= list;
      showDevices(list);
      listState = 'ready';
    } catch (e) {
      console.debug('Device list refresh failed:', e);
      if (listState === 'loading') listState = 'failed';
    }
  }

  async function handleRevoke(deviceId: string): Promise<void> {
    removing = null;
    try {
      await removePairedDevice(deviceId);
      await loadDevices();
      toast.show('Phone removed');
    } catch (e) {
      console.error('Revoke failed:', e);
      toast.show("Couldn't remove the phone", 'error');
    }
  }

  function askRemoveAll(): void {
    deleteRecords = false;
    removingAll = true;
  }

  async function handleRevokeAll(): Promise<void> {
    // With only removed phones left, deleting is all there is to do.
    const permanent = deleteRecords || activeDevices.length === 0;
    removingAll = false;
    try {
      await (permanent ? deleteAllDevices() : revokeAllDevices());
      await loadDevices();
      toast.show(permanent ? 'All phones deleted' : 'All phones removed');
    } catch (e) {
      console.error('Remove all failed:', e);
      toast.show("Couldn't remove the phones", 'error');
    }
  }

  async function handleRecoveryApproval(deviceId: string, allowed: boolean): Promise<void> {
    try {
      await setDeviceRecoveryApproval(deviceId, allowed);
      toast.show('Saved');
    } catch (e) {
      console.error('Changing recovery approval failed:', e);
      toast.show("Couldn't save that change", 'error');
    }
    await loadDevices();
  }

  // With no phones there is nothing to list, so start by adding one.
  async function firstLoad(): Promise<void> {
    await loadDevices();
    if (listState === 'ready' && devices.length === 0) openAdd();
  }

  function retryLoad(): void {
    listState = 'loading';
    void firstLoad();
  }

  // =============================================================================
  // Formatting
  // =============================================================================

  function plural(n: number, unit: string): string {
    return `${n} ${unit}${n === 1 ? '' : 's'} ago`;
  }

  function secondsSince(value: string, at: number): number {
    return (at - new Date(value + 'Z').getTime()) / 1000;
  }

  function formatLastSeen(value: string, at: number): string {
    const diff = secondsSince(value, at);
    if (Number.isNaN(diff)) return '—';
    if (diff < 60) return 'Just now';
    if (diff < 3600) return plural(Math.floor(diff / 60), 'minute');
    if (diff < 86400) return plural(Math.floor(diff / 3600), 'hour');
    return plural(Math.floor(diff / 86400), 'day');
  }

  function isConnected(device: PairedDevice, at: number): boolean {
    return !device.is_revoked && secondsSince(device.last_seen_at, at) < 60;
  }

  function summary(device: PairedDevice, at: number): string {
    if (device.is_revoked) return "Can't connect";
    if (isConnected(device, at)) return 'Connected';
    return `Seen ${formatLastSeen(device.last_seen_at, at).toLowerCase()}`;
  }

  function formatDay(value: string): string {
    const d = new Date(value + 'Z');
    if (Number.isNaN(d.getTime())) return '—';
    return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric' });
  }

  function displayValue(value: string | number | null | undefined): string {
    if (value === null || value === undefined || value === '') return '—';
    return String(value);
  }

  function getDeviceRows(device: PairedDevice, at: number): { label: string; value: string }[] {
    const android = [device.android_version, device.sdk_int ? `SDK ${device.sdk_int}` : null].filter(Boolean).join(', ');
    return [
      { label: 'Status', value: device.is_revoked ? 'Removed' : isConnected(device, at) ? 'Connected' : 'Not connected' },
      { label: 'Maker', value: displayValue(device.manufacturer) },
      { label: 'Model', value: displayValue(device.model) },
      { label: 'Android', value: displayValue(android) },
      { label: 'Address', value: displayValue(device.ip_address) },
      { label: 'Added', value: formatDay(device.paired_at) },
      { label: 'Last seen', value: formatLastSeen(device.last_seen_at, at) },
      { label: 'Device ID', value: device.device_id },
    ];
  }

  // =============================================================================
  // Lifecycle
  // =============================================================================

  onMount(() => {
    // Initial fetch for first paint -- events below only fire on change.
    refreshServerStatus();
    void firstLoad();

    // The event payload doesn't carry ip/uptime, so re-fetch the full
    // status via the existing command rather than guessing at those fields.
    listen('server-status-changed', () => {
      refreshServerStatus();
    }).then((fn) => (unlistenStatus = fn));

    listen<{ devices: PairedDevice[] }>('devices-changed', (event) => {
      onDevicesEvent(event.payload.devices);
    }).then((fn) => (unlistenDevices = fn));

    // Drives the countdown, expiry refresh and retries.
    tickId = setInterval(() => {
      now = Date.now();
      controller.tick();
    }, 1_000);
  });

  onDestroy(() => {
    destroyed = true;
    unlistenStatus?.();
    unlistenDevices?.();
    controller.stop();
    void cancelPairingCodes().catch(() => {});
    if (tickId) clearInterval(tickId);
    if (refreshNoticeTimeoutId) {
      clearTimeout(refreshNoticeTimeoutId);
      refreshNoticeTimeoutId = null;
    }
    if (copyTimeoutId) clearTimeout(copyTimeoutId);
  });
</script>

<svelte:window onkeydown={(e) => { if (e.key === 'Escape') { removing = null; removingAll = false; } }} />

{#snippet toolbar()}
  <button class="btn-danger" data-testid="remove-all-phones" onclick={askRemoveAll}>
    {activeDevices.length ? 'Remove all' : 'Delete all'}
  </button>
  <button class="btn-primary" data-testid="add-phone" onclick={openAdd}>Add a phone</button>
{/snippet}

{#snippet phoneRow(device: PairedDevice)}
  <button
    class="flex w-full min-w-0 cursor-pointer items-center gap-4 rounded-lg border-0 px-4 py-4 text-left {selected?.device_id === device.device_id ? 'bg-bg-raised' : 'hover:bg-bg-hover'}"
    aria-current={selected?.device_id === device.device_id ? 'true' : undefined}
    onclick={() => (selectedId = device.device_id)}
  >
    <PhoneGlyph live={isConnected(device, now)} />
    <span class="min-w-0">
      <span class="block truncate text-base font-medium" title={device.device_name}>{device.device_name}</span>
      <span class="block truncate text-sm text-text-secondary">{summary(device, now)}</span>
    </span>
  </button>
{/snippet}

<PageShell title="Phones" scroll={false} toolbar={devices.length ? toolbar : undefined}>
  {#if devices.length}
    <div class="grid min-h-0 flex-1 grid-cols-[minmax(220px,320px)_minmax(0,1fr)] gap-5">
      <div class="card min-h-0 overflow-y-auto !p-3" data-testid="phone-list">
        <div class="flex flex-col gap-1">
          {#each activeDevices as device (device.device_id)}{@render phoneRow(device)}{/each}
          {#if removedDevices.length}
            <h2 class="px-4 pb-1 pt-4 text-sm font-normal text-text-secondary">Removed</h2>
            {#each removedDevices as device (device.device_id)}{@render phoneRow(device)}{/each}
          {/if}
        </div>
      </div>

      {#if selected}
        <section class="card flex min-h-0 flex-col gap-5 overflow-y-auto" aria-label="Phone details">
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h2 class="truncate text-lg font-medium" title={selected.device_name}>{selected.device_name}</h2>
              <p class="text-sm text-text-secondary">
                {#if selected.is_revoked}
                  Removed. It can't connect until you add it again.
                {:else}
                  {summary(selected, now)}.{selected.android_version ? ` Android ${selected.android_version}.` : ''}
                {/if}
              </p>
            </div>
            {#if !selected.is_revoked}
              <a class="btn" href="/chat?device={encodeURIComponent(selected.device_id)}">Messages</a>
            {/if}
          </div>

          <dl class="text-sm">
            {#each getDeviceRows(selected, now) as row}
              <div class="flex justify-between gap-6 border-t border-border-subtle py-2.5">
                <dt class="shrink-0 text-text-secondary">{row.label}</dt>
                <dd class="min-w-0 truncate font-medium" title={row.value}>{row.value}</dd>
              </div>
            {/each}
            {#if !selected.is_revoked}
              {@const id = selected.device_id}
              <label class="flex cursor-pointer items-center justify-between gap-6 border-t border-border-subtle py-2.5">
                <span class="text-text-secondary">Can approve a PIN reset</span>
                <input
                  type="checkbox"
                  class="h-5 w-5 shrink-0 accent-accent"
                  checked={selected.can_recover}
                  onchange={(e) => handleRecoveryApproval(id, e.currentTarget.checked)}
                />
              </label>
            {/if}
          </dl>

          {#if !selected.is_revoked}
            <div class="mt-auto">
              <button class="btn-danger" data-testid="remove-phone" onclick={() => (removing = selected)}>Remove</button>
            </div>
          {/if}
        </section>
      {/if}
    </div>
  {:else if listState === 'ready'}
    <div data-testid="phones-empty" class="flex flex-1 flex-col">
      <EmptyState title="No phones yet" body="Add one and it can play everything you share." icon={Smartphone}>
        <button class="btn-primary" onclick={openAdd}>Add a phone</button>
      </EmptyState>
    </div>
  {:else if listState === 'failed'}
    <EmptyState title="Couldn't load your phones" body="Something went wrong while reading the list.">
      <button class="btn-primary" onclick={retryLoad}>Try again</button>
    </EmptyState>
  {/if}
</PageShell>

{#if removing}
  {@const device = removing}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (removing = null)}>
    <div
      class="dialog"
      role="alertdialog"
      aria-modal="true"
      aria-labelledby="remove-title"
      aria-describedby="remove-body"
      tabindex="-1"
    >
      <h2 id="remove-title" class="break-words text-lg font-medium">Remove {device.device_name}?</h2>
      <p id="remove-body" class="mt-2 text-sm text-text-secondary">It won't be able to play your videos until you add it again.</p>
      <div class="mt-6 flex gap-3">
        <button class="btn-danger" data-testid="confirm-remove-phone" onclick={() => handleRevoke(device.device_id)}>Remove</button>
                <button class="btn" use:focusNow onclick={() => (removing = null)}>Keep it</button>
      </div>
    </div>
  </div>
{/if}

{#if removingAll}
  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => e.target === e.currentTarget && (removingAll = false)}>
    <div
      class="dialog"
      role="alertdialog"
      aria-modal="true"
      aria-labelledby="remove-all-title"
      aria-describedby="remove-all-body"
      tabindex="-1"
    >
      <h2 id="remove-all-title" class="text-lg font-medium">{activeDevices.length ? 'Remove' : 'Delete'} all phones?</h2>
      <p id="remove-all-body" class="mt-2 text-sm text-text-secondary">
        {activeDevices.length
          ? 'Every phone loses access and has to be added again.'
          : "Their records are deleted permanently. This can't be undone."}
      </p>
      {#if activeDevices.length}
        <label class="mt-4 flex cursor-pointer items-start gap-3 text-sm">
          <input type="checkbox" class="h-5 w-5 shrink-0 accent-accent" data-testid="delete-phone-records" bind:checked={deleteRecords} />
          <span>Also delete them permanently, including removed phones. This can't be undone.</span>
        </label>
      {/if}
      <div class="mt-6 flex gap-3">
        <button class="btn-danger" data-testid="confirm-remove-all-phones" onclick={handleRevokeAll}>
          {deleteRecords || !activeDevices.length ? 'Delete all phones' : 'Remove all phones'}
        </button>
        <button class="btn" use:focusNow onclick={() => (removingAll = false)}>Keep them</button>
      </div>
    </div>
  </div>
{/if}

{#snippet copyButton(key: CopyKey, label: string, text: string, el: HTMLElement | null, disabled: boolean)}
  <button class="btn self-start" data-testid="copy-{key}" aria-label={label} {disabled} onclick={() => copy(key, text, el)}>
    {copyKey === key && copyState === 'copied' ? 'Copied' : 'Copy'}
  </button>
{/snippet}

{#if adding}
  <dialog
    use:modal
    tabindex="-1"
    style="outline: none"
    class="fixed inset-0 m-0 h-full max-h-none w-full max-w-none overflow-y-auto border-0 bg-bg-page text-text-primary"
    aria-labelledby="add-title"
    data-testid="add-view"
    onclose={closeAdd}
    oncancel={(e) => { e.preventDefault(); closeAdd(); }}
  >
    <div class="flex min-h-full flex-col gap-6 px-6 py-8 sm:px-10">
      <div class="flex shrink-0 items-center gap-3 text-lg font-medium"><Logo size={26} />tunnelwand</div>

      <div class="grid flex-1 items-stretch gap-10 md:grid-cols-2">
        <div class="flex min-w-0 flex-col gap-8 md:pl-14 md:pt-12">
          <h1 id="add-title" class="max-w-[13ch] text-xl font-medium tracking-tight">
            {typing ? 'Type it instead' : 'Scan this with the phone'}
          </h1>

          <ol class="max-w-[420px] list-none text-sm {typing ? 'hidden' : ''}">
            {#each ['Open TunnelWand on your Android phone', 'Join the same Wi-Fi as this computer', 'Tap Scan QR Code'] as step, i}
              <li class="flex gap-4 border-t border-border py-4"><span class="w-4 text-text-secondary">{i + 1}</span>{step}</li>
            {/each}
          </ol>
          <ol class="max-w-[420px] list-none text-sm {typing ? '' : 'hidden'}">
            <li class="flex gap-4 border-t border-border py-4"><span class="w-4 text-text-secondary">1</span>Open TunnelWand on the phone</li>
            <li class="flex gap-4 border-t border-border py-4"><span class="w-4 text-text-secondary">2</span>Find Manual Connect</li>
            <li class="flex gap-4 border-t border-border py-4">
              <span class="w-4 shrink-0 text-text-secondary">3</span>
              <span data-testid="manual-pair-help">Type the server address, pairing code and certificate fingerprint, then tap Connect Manually</span>
            </li>
          </ol>

          <div class="mt-auto flex flex-wrap items-center gap-3">
            {#if status.running}
              <button class="btn" data-testid="new-code" onclick={regenerate} disabled={loading}>New code</button>
              <button class="btn-quiet" data-testid="type-instead" onclick={() => (typing = !typing)}>
                {typing ? 'Show the QR code' : 'Type it instead'}
              </button>
            {/if}
            <button class="btn-quiet" data-testid="close-add" onclick={closeAdd}>Close</button>
          </div>
        </div>

        <div class="card flex min-w-0 flex-col items-center justify-center gap-4 text-center">
          {#if !status.running}
            <h2 class="text-lg font-medium" data-testid="sharing-off">Sharing is off</h2>
            <p class="max-w-[36ch] text-sm text-text-secondary">Turn on sharing to get a code for your phone.</p>
            <button class="btn-primary" onclick={handleStartServer} disabled={startingServer}>
              {startingServer ? 'Starting' : 'Start sharing'}
            </button>
            {#if startError}<p class="max-w-[36ch] text-sm text-error" role="alert" data-testid="start-error">{startError}</p>{/if}
          {:else}
            <!-- QR image container: two stacked images for flicker-free swap -->
            <div class="rounded-lg bg-bg-raised p-5 {typing ? 'hidden' : ''}">
              <div class="relative aspect-square w-[min(300px,40vh,60vw)]">
                <!-- Old QR stays visible until new one loads -->
                {#if prevQrBase64}
                  <img src={prevQrBase64} alt="" class="absolute inset-0 h-full w-full bg-bg-raised object-contain" />
                {/if}

                <!-- New QR: hidden until onload, then shown -->
                {#if qrBase64}
                  <img
                    src={qrBase64}
                    alt="Pairing QR code"
                    onload={onQrLoaded}
                    class="absolute inset-0 h-full w-full bg-bg-raised object-contain transition-opacity duration-200 {qrReady ? 'opacity-100' : 'opacity-0'}"
                  />
                {/if}

                {#if qrCovered}
                  <div class="absolute inset-0 z-10 flex items-center justify-center bg-bg-raised" data-testid="qr-loading">
                    <p class="text-sm text-text-secondary">One moment</p>
                  </div>
                {:else if info && pairing.spent}
                  <!-- A spent code must not look scannable -->
                  <div class="absolute inset-0 z-10 flex items-center justify-center bg-bg-raised px-4" data-testid="qr-spent">
                    <p class="text-base font-medium">{pairing.spent === 'expired' ? 'This code has expired' : 'This code was just used'}</p>
                  </div>
                {/if}
              </div>
            </div>

            <!-- Manual pairing: all three values are needed, the fingerprint is the pin -->
            <div class="w-full max-w-[480px] flex-col text-left {typing ? 'flex' : 'hidden'} {info ? '' : 'opacity-60'}">
              <div class="flex flex-col gap-2 pb-4">
                <h2 class="text-sm font-normal text-text-secondary">Server address</h2>
                <p bind:this={addressEl} class="break-all text-lg font-medium" data-testid="server-address">{info?.server_url ?? '—'}</p>
                {@render copyButton('address', 'Copy server address', info?.server_url ?? '', addressEl, !info)}
              </div>
              <div class="flex flex-col gap-2 border-t border-border-subtle py-4">
                <h2 class="text-sm font-normal text-text-secondary">Pairing code</h2>
                <p
                  bind:this={codeEl}
                  class="break-all text-xl font-medium tabular-nums {!info ? 'text-text-secondary' : pairing.spent ? 'text-text-secondary line-through' : ''}"
                  data-testid="pairing-code"
                >{info?.pairing_code ?? '----  ----'}</p>
                {@render copyButton('code', 'Copy pairing code', info?.pairing_code ?? '', codeEl, !info || pairing.spent !== null)}
              </div>
              <div class="flex flex-col gap-2 border-t border-border-subtle pt-4">
                <h2 class="text-sm font-normal text-text-secondary">Certificate fingerprint (SHA-256)</h2>
                {#if fingerprint.length}
                  <!-- Spaces between groups are only for reading; the phone ignores them -->
                  <p
                    bind:this={fingerprintEl}
                    class="grid w-fit select-all grid-cols-4 gap-x-4 gap-y-1 text-lg font-medium tabular-nums"
                    data-testid="cert-fingerprint"
                  >{#each fingerprint as group, i}<span>{group}</span>{i < fingerprint.length - 1 ? ' ' : ''}{/each}</p>
                {:else}
                  <p class="text-lg text-text-secondary">—</p>
                {/if}
                {@render copyButton('fingerprint', 'Copy certificate fingerprint', formatFingerprint(info?.cert_sha256 ?? ''), fingerprintEl, !info)}
                {#if copyState === 'failed'}
                  <p class="text-xs text-error" role="alert">Couldn't copy. The text is now selected: press Ctrl+C (⌘C on a Mac).</p>
                {/if}
                <p class="text-xs text-text-secondary">
                  Each code works once, for 5 minutes, so type it last. The phone checks the fingerprint so it only talks to this computer. Spaces and letter case don't matter.
                </p>
              </div>
            </div>

            {#if !typing}
              <p class="flex items-center gap-3 text-lg font-medium"><span class="dot"></span>Waiting for a phone</p>
            {/if}

            <!-- Code lifetime -->
            <p class="text-sm {info && !pairing.spent && remainingMs <= 30_000 ? 'text-warning' : 'text-text-secondary'}" data-testid="pairing-expiry">
              {#if info && !pairing.spent}
                Code expires in <span class="tabular-nums">{formatCountdown(remainingMs)}</span>, then a new one appears
              {:else if loading}
                Getting a new code…
              {:else if info}
                Choose New code to get another
              {:else}
                No pairing code yet
              {/if}
            </p>

            {#if refreshNotice}
              <p class="text-sm text-text-secondary" role="status">{refreshNotice}</p>
            {/if}

            {#if pairing.error}
              <p class="max-w-sm text-sm text-error" role="alert" data-testid="pairing-error">
                {pairing.error}
                {#if pairing.retryAt && !loading}
                  Trying again in <span class="tabular-nums">{formatCountdown(pairing.retryAt - now)}</span>.
                {/if}
              </p>
            {/if}
          {/if}
        </div>
      </div>
    </div>
  </dialog>
{/if}
