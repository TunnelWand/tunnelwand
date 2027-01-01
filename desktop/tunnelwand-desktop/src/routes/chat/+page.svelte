<script lang="ts">
  import { onMount } from 'svelte';
  import { page } from '$app/stores';
  import { Smartphone, ChevronLeft } from 'lucide-svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import PhoneGlyph from '$lib/components/PhoneGlyph.svelte';
  import { listPairedDevices } from '$lib/api/tauri';
  import { latestOnly } from '$lib/utils/latest';
  import {
    listChatDevices,
    getChatMessages,
    sendChatMessage,
    type ChatDevice,
    type ChatMessage
  } from '$lib/api/tauri';

  let devices = $state<ChatDevice[]>([]);
  let messages = $state<ChatMessage[]>([]);
  let selectedDevice = $state<ChatDevice | null>(null);
  let messageText = $state('');
  let loading = $state(true);
  let loadingMessages = $state(false);
  let sending = $state(false);
  let loadFailed = $state(false);
  let messagesFailed = $state(false);
  let sendFailed = $state(false);
  let androidVersions = $state<Record<string, string>>({});
  let showSidebar = $state(true);
  let messagesContainer: HTMLDivElement | undefined = $state();

  /** "Today, 13:58". The backend's timestamps are UTC, with or without a zone. */
  function formatWhen(value: string): string {
    const d = new Date(/(Z|[+-]\d\d:?\d\d)$/.test(value) ? value : `${value.replace(' ', 'T')}Z`);
    if (Number.isNaN(d.getTime())) return '';
    const time = d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
    const day = new Date(d).setHours(0, 0, 0, 0);
    const daysAgo = Math.round((new Date().setHours(0, 0, 0, 0) - day) / 86_400_000);
    if (daysAgo === 0) return `Today, ${time}`;
    if (daysAgo === 1) return `Yesterday, ${time}`;
    return `${d.toLocaleDateString('en-GB', { day: 'numeric', month: 'long' })}, ${time}`;
  }

  function scrollToBottom() {
    if (messagesContainer) {
      requestAnimationFrame(() => {
        messagesContainer!.scrollTop = messagesContainer!.scrollHeight;
      });
    }
  }

  // A slow reply for one phone must not land in another phone's thread.
  const startThreadLoad = latestOnly();

  async function selectDevice(device: ChatDevice) {
    const isLatest = startThreadLoad();
    selectedDevice = device;
    showSidebar = false;
    loadingMessages = true;
    messagesFailed = false;
    sendFailed = false;
    try {
      const loaded = await getChatMessages(device.device_id, 100);
      if (!isLatest()) return;
      messages = loaded;
      scrollToBottom();
    } catch (e) {
      console.error('Failed to load messages:', e);
      if (!isLatest()) return;
      messages = [];
      messagesFailed = true;
    } finally {
      if (isLatest()) loadingMessages = false;
    }
  }

  async function handleSend() {
    if (!messageText.trim() || !selectedDevice || sending) return;
    const text = messageText.trim();
    const to = selectedDevice;
    messageText = '';
    sending = true;
    sendFailed = false;
    try {
      const sent = await sendChatMessage(to.device_id, to.device_name, text);
      if (selectedDevice?.device_id !== to.device_id) return;
      messages = [...messages, sent];
      scrollToBottom();
    } catch (e) {
      console.error('Failed to send message:', e);
      // Never put one phone's draft in another's box.
      if (selectedDevice?.device_id !== to.device_id) return;
      messageText = text;
      sendFailed = true;
    } finally {
      sending = false;
    }
  }

  function handleKeydown(e: KeyboardEvent) {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSend();
    }
  }

  async function load() {
    loading = true;
    loadFailed = false;
    try {
      devices = await listChatDevices();
      const wanted = $page.url.searchParams.get('device');
      const first = devices.find((d) => d.device_id === wanted) ?? devices[0];
      if (first) await selectDevice(first);
    } catch (e) {
      console.error('Failed to load chat devices:', e);
      loadFailed = true;
    } finally {
      loading = false;
    }
  }

  onMount(() => {
    void load();
    // Only for the Android version under the name; chat works without it.
    listPairedDevices()
      .then((list) => {
        androidVersions = Object.fromEntries(list.flatMap((d) => (d.android_version ? [[d.device_id, d.android_version]] : [])));
      })
      .catch(() => {});
  });
</script>

{#snippet toolbar()}
  <a class="btn-primary" href="/pair?add">Add a phone</a>
{/snippet}

<PageShell title="Messages" scroll={false} toolbar={devices.length ? toolbar : undefined}>
  {#if loading}
    <div class="grid min-h-0 flex-1 grid-cols-[minmax(220px,320px)_minmax(0,1fr)] gap-5" aria-hidden="true">
      <div class="rounded-xl bg-bg-surface"></div>
      <div class="rounded-xl bg-bg-surface"></div>
    </div>
  {:else if loadFailed}
    <EmptyState title="Couldn't load messages" body="Something went wrong while reading your phones.">
      <button class="btn-primary" onclick={load}>Try again</button>
    </EmptyState>
  {:else if devices.length === 0}
    <div data-testid="chat-devices-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="No phones yet" body="Add one to send it a message." icon={Smartphone}>
        <a class="btn-primary" href="/pair?add">Add a phone</a>
      </EmptyState>
    </div>
  {:else}
    <div class="flex min-h-0 flex-1 gap-5">
      <!-- Phone list -->
      <div class="card w-full shrink-0 overflow-y-auto !p-3 sm:w-[260px] lg:w-[320px] {showSidebar ? '' : 'hidden sm:block'}">
        <div data-testid="chat-device-list" class="flex flex-col gap-1">
          {#each devices as device (device.device_id)}
            {@const current = selectedDevice?.device_id === device.device_id}
            <button
              data-testid={`chat-device-item-${device.device_id}`}
              onclick={() => selectDevice(device)}
              aria-current={current ? 'true' : undefined}
              class="flex w-full min-w-0 cursor-pointer items-center gap-4 rounded-lg border-0 px-4 py-4 text-left {current ? 'bg-bg-raised' : 'hover:bg-bg-hover'}"
            >
              <PhoneGlyph live={device.is_online} />
              <span class="min-w-0 flex-1">
                <span class="block truncate text-base font-medium" title={device.device_name}>{device.device_name}</span>
                <span class="block truncate text-sm text-text-secondary">{device.last_message ?? (device.is_online ? 'Connected' : 'Not connected')}</span>
              </span>
              {#if device.unread_count > 0}
                <span class="flex shrink-0 items-center gap-1.5 text-xs" aria-label="{device.unread_count} unread">
                  <span class="dot"></span>{device.unread_count}
                </span>
              {/if}
            </button>
          {/each}
        </div>
      </div>

      <!-- Conversation -->
      <section data-testid="chat-conversation-panel" class="card min-w-0 flex-1 flex-col gap-4 {showSidebar && !selectedDevice ? 'hidden sm:flex' : 'flex'}">
        {#if !selectedDevice}
          <div data-testid="chat-no-conversation-state" class="flex flex-1 flex-col">
            <EmptyState title="Choose a phone" body="Pick one on the left to see your messages." />
          </div>
        {:else}
          <div class="flex shrink-0 items-start justify-between gap-3">
            <div class="flex min-w-0 items-start gap-2">
              <button class="btn-icon sm:!hidden" onclick={() => (showSidebar = true)} aria-label="Back to phones">
                <ChevronLeft size={20} strokeWidth={1.75} />
              </button>
              <div class="min-w-0">
                <h2 class="truncate text-lg font-medium" title={selectedDevice.device_name}>{selectedDevice.device_name}</h2>
                <p class="text-sm text-text-secondary">
                  {selectedDevice.is_online ? 'Connected' : 'Not connected'}.{androidVersions[selectedDevice.device_id] ? ` Android ${androidVersions[selectedDevice.device_id]}.` : ''}
                </p>
              </div>
            </div>
            <a class="btn" href="/pair?device={encodeURIComponent(selectedDevice.device_id)}">Details</a>
          </div>

          {#if loadingMessages}
            <div class="flex-1"></div>
          {:else if messagesFailed}
            <div class="flex flex-1 flex-col">
              <EmptyState title="Couldn't load these messages">
                <button class="btn" onclick={() => selectedDevice && selectDevice(selectedDevice)}>Try again</button>
              </EmptyState>
            </div>
          {:else if messages.length === 0}
            <div data-testid="chat-messages-empty-state" class="flex flex-1 flex-col">
              <EmptyState title="No messages yet" body="Send one to start." />
            </div>
          {:else}
            <div data-testid="chat-message-thread" class="min-h-0 flex-1 overflow-y-auto" bind:this={messagesContainer}>
              <div class="flex min-h-full flex-col justify-end gap-3.5">
                {#each messages as msg}
                  {@const mine = msg.direction === 'outbound'}
                  <div data-testid="chat-message-bubble" class="flex max-w-[70%] flex-col {mine ? 'items-end self-end' : 'items-start self-start'}">
                    <div class="max-w-full whitespace-pre-wrap break-words rounded-lg px-4 py-3 text-base {mine ? 'bg-bg-raised' : 'border border-border'}">{msg.content}</div>
                    <span class="mt-1.5 text-sm text-text-secondary">{formatWhen(msg.created_at)}</span>
                  </div>
                {/each}
              </div>
            </div>
          {/if}

          {#if sendFailed}
            <p class="text-sm text-error" role="alert">The message wasn't sent. Try again.</p>
          {/if}
          <div class="flex shrink-0 gap-2.5">
            <input
              type="text"
              data-testid="chat-message-input"
              placeholder="Send a message"
              aria-label="Message"
              bind:value={messageText}
              onkeydown={handleKeydown}
              class="field min-w-0 flex-1"
            />
            <button class="btn" data-testid="chat-send-btn" onclick={handleSend} disabled={!messageText.trim() || sending}>Send</button>
          </div>
        {/if}
      </section>
    </div>
  {/if}
</PageShell>
