<script lang="ts">
  import { goto } from '$app/navigation';
  import { onDestroy, onMount } from 'svelte';
  import { listen, type UnlistenFn } from '@tauri-apps/api/event';
  import { Check, Copy, LogOut, Users } from 'lucide-svelte';
  import { watchSession } from '$lib/stores/watchSession.svelte';
  import type { WatchSession } from '$lib/api/tauri';

  /**
   * Floating indicator for the room this desktop is in.
   *
   * It is deliberately the *active session*, not a "start a session" button:
   * starting one is a rare action that belongs on a video, while being in a
   * room is an ongoing state that every screen needs to show.
   */

  let copied = $state(false);
  let copyTimer: ReturnType<typeof setTimeout> | undefined;

  const session = $derived(watchSession.current);
  const participantCount = $derived(session?.participants.length ?? 0);

  async function copyCode() {
    if (!session) return;
    try {
      await navigator.clipboard.writeText(session.invite_code);
      copied = true;
      clearTimeout(copyTimer);
      copyTimer = setTimeout(() => (copied = false), 1500);
    } catch (e) {
      console.error('Failed to copy invite code:', e);
    }
  }

  // Keep the pill honest about who is in the room without the page having to
  // care -- via the watch-session-changed event rather than polling.
  let unlisten: UnlistenFn | null = null;

  onMount(() => {
    // Initial fetch for first paint -- the event below only fires on change.
    watchSession.refresh();

    listen<{ session: WatchSession | null }>('watch-session-changed', (event) => {
      watchSession.adopt(event.payload.session);
    }).then((fn) => (unlisten = fn));
  });

  onDestroy(() => {
    unlisten?.();
    clearTimeout(copyTimer);
  });
</script>

{#if session}
  <div class="fixed bottom-5 right-5 z-50 flex items-center gap-3 rounded-xl bg-bg-raised py-2 pl-4 pr-2 shadow-xl shadow-black/15">
    <button
      class="flex items-center gap-2.5 border-none bg-transparent cursor-pointer text-left"
      onclick={() => goto('/watchtogether')}
      title="Open Watch together"
    >
      <span class="dot"></span>

      <span class="flex flex-col leading-tight">
        <span class="text-xs font-medium text-text-primary max-w-[180px] truncate">
          {session.video_name?.replace(/\.[a-z0-9]{2,4}$/i, '') ?? 'Nothing playing'}
        </span>
        <span class="text-xs text-text-muted">{session.name}</span>
      </span>

      <span class="flex items-center gap-1 text-text-secondary">
        <Users size={12} />
        <span class="text-xs">{participantCount}</span>
      </span>
    </button>

    <button
      class="flex items-center gap-1.5 rounded-md border-none bg-bg-page px-3 py-2 cursor-pointer hover:bg-bg-hover transition-colors"
      onclick={copyCode}
      title="Copy invite code"
    >
      <span class="font-mono text-xs tracking-wider text-text-secondary">
        {session.invite_code}
      </span>
      {#if copied}
        <Check size={11} class="text-success" />
      {:else}
        <Copy size={11} class="text-text-muted" />
      {/if}
    </button>

    <button
      class="rounded-full border-none bg-transparent p-1.5 cursor-pointer text-text-muted hover:text-error transition-colors disabled:opacity-50"
      onclick={() => watchSession.leave()}
      disabled={watchSession.busy}
      title="Leave session"
    >
      <LogOut size={13} />
    </button>
  </div>
{/if}
