<script lang="ts">
  import { listen } from '@tauri-apps/api/event';
  import { onMount } from 'svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import { listNotifications, markNotificationsRead, clearNotifications, type NotificationEntry } from '$lib/api/tauri';
  import { Bell, MessageSquare, Share2, Check, Shield, Smartphone, CircleAlert } from 'lucide-svelte';
  import { toast } from '$lib/stores/toast';

  let notifications: NotificationEntry[] = $state([]);
  let loading = $state(true);
  let loadError = $state(false);

  const icons: Record<string, typeof Bell> = {
    message: MessageSquare,
    share: Share2,
    download: Check,
    shield: Shield,
    device: Smartphone,
    warning: CircleAlert,
  };

  let unreadCount = $derived(notifications.filter(n => !n.read).length);

  // Times from the app have no zone and are UTC.
  function formatTimestamp(iso: string): string {
    const at = new Date(/(Z|[+-]\d\d:?\d\d)$/.test(iso) ? iso : iso.replace(' ', 'T') + 'Z');
    const mins = Math.floor((Date.now() - at.getTime()) / 60000);
    if (mins < 1) return 'Just now';
    if (mins < 60) return `${mins} ${mins === 1 ? 'minute' : 'minutes'} ago`;
    const hours = Math.floor(mins / 60);
    if (hours < 24) return `${hours} ${hours === 1 ? 'hour' : 'hours'} ago`;
    const days = Math.floor(hours / 24);
    return days === 1 ? 'Yesterday' : `${days} days ago`;
  }

  async function fetchNotifications() {
    loading = true;
    loadError = false;
    try {
      notifications = await listNotifications();
    } catch {
      loadError = true;
    } finally {
      loading = false;
    }
  }

  async function handleMarkRead() {
    try {
      await markNotificationsRead();
      notifications = await listNotifications();
      toast.show('All marked as read');
    } catch {
      toast.show("Couldn't mark them as read", 'error');
    }
  }

  async function handleClear() {
    try {
      await clearNotifications();
      notifications = [];
      toast.show('Notifications cleared');
    } catch {
      toast.show("Couldn't clear notifications", 'error');
    }
  }

  onMount(() => {
    fetchNotifications();
    // New activity appears without reopening the page, and without a loading flash.
    const stop = listen('notifications-changed', async () => {
      notifications = await listNotifications().catch(() => notifications);
    });
    return () => {
      stop.then((unlisten) => unlisten()).catch(() => {});
    };
  });
</script>

<PageShell title="Activity">
  {#snippet toolbar()}
    {#if notifications.length > 0}
      <span class="px-3 text-sm text-text-secondary">{unreadCount} unread</span>
      <button data-testid="notifications-mark-read-btn" class="btn-quiet" onclick={handleMarkRead} disabled={unreadCount === 0}>Mark all read</button>
      <button data-testid="notifications-clear-all-btn" class="btn-quiet" onclick={handleClear}>Clear all</button>
    {/if}
  {/snippet}

  {#if loading}
    <div class="h-48 shrink-0 rounded-xl bg-bg-surface" aria-hidden="true"></div>
  {:else if loadError}
    <div class="card flex flex-wrap items-center justify-between gap-4" role="alert">
      <p class="text-sm text-error">Couldn't load notifications.</p>
      <button class="btn" onclick={fetchNotifications}>Try again</button>
    </div>
  {:else if notifications.length === 0}
    <div data-testid="notifications-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="No notifications" body="News from your phones and downloads shows up here." icon={Bell} />
    </div>
  {:else}
    <div data-testid="notifications-list" class="rows shrink-0">
      {#each notifications as notif (notif.id)}
        {@const Icon = icons[notif.icon_type] ?? Bell}
        <div data-testid={`notification-item-${notif.id}`} class="row">
          <Icon size={20} strokeWidth={1.75} class="shrink-0 text-text-primary" />
          <div class="min-w-0 flex-1">
            <div class="flex items-center gap-2.5">
              <h2 class="truncate text-base font-medium text-text-primary" title={notif.title}>{notif.title}</h2>
              {#if !notif.read}<span class="dot" role="img" aria-label="Unread"></span>{/if}
            </div>
            <p class="break-words text-sm text-text-secondary">{notif.body}</p>
          </div>
          <span class="shrink-0 text-sm text-text-secondary">{formatTimestamp(notif.created_at)}</span>
        </div>
      {/each}
    </div>
  {/if}
</PageShell>
