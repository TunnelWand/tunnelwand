<script lang="ts">
  import { onMount, onDestroy } from 'svelte';
  import {
    listWatchSessions,
    createWatchSession,
    joinSessionByCode,
    leaveSession,
    endSession,
    updateWatchPlayback,
    changeWatchVideo,
    queryIndexedLibrary,
    getThumbnail,
    type WatchSession
  } from '$lib/api/tauri';
  import { Play, Pause, Copy, ChevronLeft, Film, House, Smartphone } from 'lucide-svelte';
  import { open } from '@tauri-apps/plugin-dialog';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import PlayLibrarySearch from '$lib/components/PlayLibrarySearch.svelte';
  import { toast } from '$lib/stores/toast';
  import { friendlyError } from '$lib/utils/errors';
  import { goto } from '$app/navigation';
  import { watchSession } from '$lib/stores/watchSession.svelte';

  let sessions = $state<WatchSession[]>([]);
  let selectedSession = $state<WatchSession | null>(null);
  let loading = $state(true);
  let loadError = $state('');
  let createError = $state('');
  let newVideo = $state('');
  // Video path -> thumbnail data URL, for videos the library has indexed.
  let art = $state<Record<string, string>>({});
  let syncing = $state(false);

  // Join
  let joinCode = $state('');
  let joining = $state(false);

  // Quick-join: rooms this desktop can already see (same server, same LAN)
  // but hasn't joined yet. `list_watch_sessions` is a local IPC call, not the
  // participant-gated REST endpoint, so it returns the real invite code for
  // every room up front — no code needs to be typed or read aloud.
  let openRooms = $derived(
    sessions.filter(
      (s) => s.status !== 'ended' && !s.participants.some((p) => p.device_id === 'desktop')
    )
  );
  let quickJoiningId = $state<string | null>(null);

  // Create modal. There is no video field: a room is opened empty or from a
  // video in the library, never by typing a filesystem path.
  let showCreateModal = $state(false);
  let newName = $state('');
  let newHostOnlyControl = $state(false);
  let creating = $state(false);

  // End session confirm
  let confirmEndSessionId = $state<string | null>(null);

  function formatTime(secs: number): string {
    const h = Math.floor(secs / 3600);
    const m = Math.floor((secs % 3600) / 60);
    const sec = String(Math.floor(secs % 60)).padStart(2, '0');
    return h ? `${h}:${String(m).padStart(2, '0')}:${sec}` : `${m}:${sec}`;
  }

  const videoTitle = (name: string | null) => (name ?? '').replace(/\.[a-z0-9]{2,5}$/i, '');
  const fileName = (path: string) => path.split(/[\\/]/).pop() || path;
  const focusMe = (node: HTMLElement) => node.focus();
  const statusWord = (status: string) =>
    ({ playing: 'On now', live: 'On now', paused: 'Paused' })[status.toLowerCase()] ?? '';
  const isJoined = (s: WatchSession) => s.participants.some((p) => p.device_id === 'desktop');

  async function loadArt(path: string | null) {
    if (!path || art[path] !== undefined) return;
    art[path] = '';
    try {
      const res = await queryIndexedLibrary({ search: fileName(path), page_size: 5 });
      const thumb = res.items.find((i) => i.path === path)?.thumbnail_path;
      if (thumb) art[path] = await getThumbnail(thumb);
    } catch {
      // No picture is fine.
    }
  }

  async function chooseFile(): Promise<string | null> {
    const picked = await open({
      multiple: false,
      title: 'Choose a video',
      filters: [{ name: 'Videos', extensions: ['mp4', 'mkv', 'webm', 'mov', 'avi', 'm4v'] }]
    });
    return Array.isArray(picked) ? (picked[0] ?? null) : picked;
  }

  async function pickForDialog() {
    try {
      newVideo = (await chooseFile()) ?? newVideo;
    } catch (e) {
      createError = friendlyError(e, 'The file picker could not be opened.');
    }
  }

  async function pickForParty() {
    if (!selectedSession) return;
    try {
      const path = await chooseFile();
      if (!path) return;
      const updated = await changeWatchVideo(selectedSession.id, path, fileName(path));
      select(updated);
      await refresh();
    } catch (e) {
      toast.show(friendlyError(e, 'That video could not be added to the party.'), 'error');
    }
  }

  function goToLibrary(session: WatchSession) {
    goto(`/library?pickForSession=${encodeURIComponent(session.id)}&pickSessionName=${encodeURIComponent(session.name)}`);
  }

  function openCreate() {
    newName = '';
    newVideo = '';
    newHostOnlyControl = false;
    createError = '';
    showCreateModal = true;
  }

  async function refresh() {
    try {
      sessions = await listWatchSessions();
      loadError = '';
      sessions.forEach((s) => loadArt(s.video_path));
      if (selectedSession) {
        const current = sessions.find((s) => s.id === selectedSession!.id);
        // An ended party stays in the list, and can still be opened from there.
        if (!current || (current.status === 'ended' && selectedSession.status !== 'ended')) {
          select(null);
          confirmEndSessionId = null;
          toast.show('This party has ended');
        } else {
          select(current);
        }
      }
    } catch (e) {
      sessions = [];
      loadError = friendlyError(e, 'Parties could not be loaded.');
    }
  }

  async function handleCreate(fromLibrary = false) {
    creating = true;
    createError = '';
    try {
      // An empty name is fine — the backend names the room after its host.
      const created = await createWatchSession(newName.trim() || null, fromLibrary ? null : newVideo || null, newHostOnlyControl);
      await refresh();
      select(sessions.find(s => s.id === created.id) ?? created);
      showCreateModal = false;
      if (fromLibrary) goToLibrary(created);
    } catch (e) {
      createError = friendlyError(e, 'The party could not be created.');
    } finally {
      creating = false;
    }
  }

  /** Selecting a session here is also what puts it behind the session pill. */
  function select(session: WatchSession | null) {
    selectedSession = session;
    watchSession.adopt(session);
  }

  async function handleJoin() {
    if (!joinCode.trim()) return;
    joining = true;
    try {
      const joined = await joinSessionByCode(joinCode.trim(), 'desktop', 'Desktop');
      await refresh();
      select(sessions.find(s => s.id === joined.id) ?? joined);
      joinCode = '';
    } catch (e) {
      toast.show(friendlyError(e, 'Could not join. Check the code.'), 'error');
    } finally {
      joining = false;
    }
  }

  /** One-tap join for a room already visible in `openRooms` — no code entry. */
  async function handleQuickJoin(session: WatchSession) {
    quickJoiningId = session.id;
    try {
      const joined = await joinSessionByCode(session.invite_code, 'desktop', 'Desktop');
      await refresh();
      select(sessions.find((s) => s.id === joined.id) ?? joined);
    } catch (e) {
      toast.show(friendlyError(e, 'Could not join this party.'), 'error');
    } finally {
      quickJoiningId = null;
    }
  }

  async function handleLeave() {
    if (!selectedSession) return;
    try {
      await leaveSession(selectedSession.id, 'desktop');
      select(null);
      toast.show('You left the party');
      await refresh();
    } catch (e) {
      toast.show(friendlyError(e, 'Could not leave the party.'), 'error');
    }
  }

  async function handleEnd() {
    if (!selectedSession) return;
    try {
      await endSession(selectedSession.id);
      select(null);
      toast.show('The party ended');
      await refresh();
    } catch (e) {
      toast.show(friendlyError(e, 'Could not end the party.'), 'error');
    } finally {
      confirmEndSessionId = null;
    }
  }

  async function copyInviteCode() {
    if (!selectedSession) return;
    try {
      await navigator.clipboard.writeText(selectedSession.invite_code);
      toast.show('Code copied');
    } catch {
      toast.show('Could not copy the code', 'error');
    }
  }

  let progressPercent = $derived(
    selectedSession && selectedSession.duration_secs > 0
      ? (selectedSession.position_secs / selectedSession.duration_secs) * 100
      : 0
  );

  let isPlaying = $derived(selectedSession?.status === 'playing');

  async function applyPlayback(status: 'playing' | 'paused', positionSecs: number) {
    if (!selectedSession) return;
    syncing = true;
    try {
      const updated = await updateWatchPlayback(selectedSession.id, status, positionSecs);
      select(updated);
      sessions = sessions.map((s) => (s.id === updated.id ? updated : s));
    } catch (e) {
      toast.show(friendlyError(e, 'Playback could not be changed.'), 'error');
    } finally {
      syncing = false;
    }
  }

  function togglePlayback() {
    if (!selectedSession) return;
    applyPlayback(isPlaying ? 'paused' : 'playing', selectedSession.position_secs);
  }

  function seekFromClick(event: MouseEvent) {
    if (!selectedSession || selectedSession.duration_secs <= 0) return;
    const bar = event.currentTarget as HTMLElement;
    const ratio = (event.clientX - bar.getBoundingClientRect().left) / bar.clientWidth;
    const positionSecs = Math.min(Math.max(ratio, 0), 1) * selectedSession.duration_secs;
    applyPlayback(isPlaying ? 'playing' : 'paused', positionSecs);
  }

  let pollTimer: ReturnType<typeof setInterval>;

  onMount(async () => {
    await refresh();
    loading = false;
    // Sessions are driven by remote devices too, so keep the card fresh.
    pollTimer = setInterval(async () => {
      if (selectedSession && !syncing) {
        await refresh();
      }
    }, 2000);
  });

  onDestroy(() => clearInterval(pollTimer));
</script>

<svelte:window
  onkeydown={(e) => {
    if (e.key !== 'Escape') return;
    if (showCreateModal) showCreateModal = false;
    else if (confirmEndSessionId) confirmEndSessionId = null;
    else selectedSession = null;
  }}
/>

<PageShell title="Watch together">
  {#snippet top()}<PlayLibrarySearch />{/snippet}
  {#snippet toolbar()}
    <input data-testid="watchtogether-join-code-input" class="field !w-[140px] min-[1100px]:!w-[170px]" aria-label="Party code" placeholder="Party code"
      bind:value={joinCode} onkeydown={(e) => { if (e.key === 'Enter') handleJoin(); }} />
    <button data-testid="watchtogether-join-btn" class="btn" onclick={handleJoin} disabled={joining || !joinCode.trim()}>Join</button>
    <button data-testid="watchtogether-create-session-btn" class="btn-primary" onclick={openCreate}>New party</button>
  {/snippet}

  {#if loading}
    <div data-testid="watchtogether-loading" class="grid grid-cols-2 gap-5" aria-label="Loading">
      <div class="h-[248px] rounded-xl bg-bg-surface"></div>
      <div class="h-[248px] rounded-xl bg-bg-surface"></div>
    </div>
  {:else if loadError}
    <div class="card flex flex-wrap items-center justify-between gap-4">
      <p class="text-sm text-error">{loadError}</p>
      <button class="btn" onclick={refresh}>Try again</button>
    </div>
  {:else if sessions.length === 0}
    <div data-testid="watchtogether-sessions-empty" class="flex flex-1 flex-col">
      <EmptyState title="No parties right now" body="Start one here, or join with a code." icon={Film} />
    </div>
  {:else}
    <div data-testid={openRooms.length > 0 ? 'watchtogether-open-rooms' : undefined} class="grid grid-cols-2 gap-5 min-[1500px]:grid-cols-3">
      {#each sessions as session (session.id)}
        {@const open = openRooms.some((r) => r.id === session.id)}
        <div data-testid={open ? `watchtogether-open-room-${session.id}` : undefined} class="relative min-w-0">
          <button data-testid={`watchtogether-session-${session.id}`} onclick={() => select(session)}
            class="relative flex h-[248px] w-full cursor-pointer flex-col justify-between overflow-hidden rounded-xl border-0 bg-text-primary p-6 text-left text-white">
            {#if session.video_path && art[session.video_path]}
              <img src={art[session.video_path]} alt="" class="absolute inset-0 h-full w-full object-cover" />
              <span class="absolute inset-0 bg-black/50"></span>
            {/if}
            <span class="relative flex items-center gap-2 text-sm">
              {#if statusWord(session.status)}<span class="dot {session.status === 'paused' ? 'dot-off' : ''}"></span>{statusWord(session.status)}{/if}
            </span>
            <span class="relative block w-full min-w-0 {open ? 'pr-24' : ''}">
              <span class="block truncate text-lg font-medium" title={session.name}>{session.name}</span>
              <span class="mt-1 block truncate text-base" title={videoTitle(session.video_name)}>{session.video_name ? videoTitle(session.video_name) : 'Nothing playing yet'}</span>
              <span class="block truncate text-sm">Started by {session.host_name}. {session.participants.length} here</span>
            </span>
          </button>
          {#if open}
            <button data-testid={`watchtogether-open-room-join-${session.id}`} class="btn absolute bottom-5 right-5" aria-label="Join {session.name}"
              onclick={() => handleQuickJoin(session)} disabled={quickJoiningId === session.id}>Join</button>
          {/if}
        </div>
      {/each}
    </div>
  {/if}
</PageShell>

{#if selectedSession}
  {@const s = selectedSession}
  {@const picture = s.video_path ? art[s.video_path] : ''}
  <!-- One party, over the whole window. -->
  <div class="fixed inset-0 z-30 overflow-y-auto bg-text-primary text-white">
    {#if picture}
      <img src={picture} alt="" class="fixed inset-0 h-full w-full object-cover opacity-40" />
    {/if}
    <div class="relative flex h-full min-h-[560px] gap-8 px-8 py-7">
      <div class="flex min-w-0 flex-1 flex-col items-start">
        <button class="btn !bg-white/10 !text-white" onclick={() => (selectedSession = null)}>
          <ChevronLeft size={18} strokeWidth={1.75} /> Watch together
        </button>
        <div class="my-auto w-full min-w-0 py-6 pl-4 min-[1100px]:pl-16">
          <p class="text-base">Watch together</p>
          <h1 class="mt-2 line-clamp-2 break-words text-xl font-medium" title={s.name}>{s.name}</h1>
          {#if !s.video_path}
            <!-- An idle party is waiting for a video, not broken. -->
            <div data-testid="watchtogether-no-video" class="mt-4">
              <p class="text-base">Nothing playing yet. Pick a video and it starts for everyone.</p>
              <div class="mt-4 flex flex-wrap gap-3">
                <button data-testid="watchtogether-pick-video-btn" class="btn" onclick={() => goToLibrary(s)}>Choose from library</button>
                <button class="btn !bg-white/10 !text-white" onclick={pickForParty}>Choose a file</button>
              </div>
            </div>
          {:else}
            <p class="mt-3 truncate text-lg" title={videoTitle(s.video_name)}>{videoTitle(s.video_name)}</p>
            <div class="mt-5 flex max-w-[460px] items-center gap-4">
              <button data-testid="watchtogether-playpause-btn" class="grid h-12 w-12 shrink-0 cursor-pointer place-items-center rounded-lg border-0 bg-white text-text-primary disabled:opacity-50"
                onclick={togglePlayback} disabled={syncing} aria-label={isPlaying ? 'Pause for everyone' : 'Play for everyone'}>
                {#if isPlaying}<Pause size={20} strokeWidth={1.75} />{:else}<Play size={20} strokeWidth={1.75} />{/if}
              </button>
              <button data-testid="watchtogether-seek-bar" type="button" aria-label="Seek for everyone" class="flex h-6 min-w-0 flex-1 cursor-pointer items-center border-0 bg-transparent" onclick={seekFromClick}>
                <span class="pointer-events-none block h-1 w-full bg-white/30"><span class="block h-full bg-white" style="width: {progressPercent}%"></span></span>
              </button>
              <span class="shrink-0 text-sm tabular-nums">{formatTime(s.position_secs)} / {formatTime(s.duration_secs)}</span>
            </div>
          {/if}
        </div>
        <div class="flex flex-wrap gap-3 pl-4 min-[1100px]:pl-16">
          {#if isJoined(s)}
            <button data-testid="watchtogether-leave-session-btn" class="btn" onclick={handleLeave}>Leave</button>
          {:else}
            <button class="btn" onclick={() => handleQuickJoin(s)} disabled={quickJoiningId === s.id}>Join</button>
          {/if}
          <button data-testid="watchtogether-end-session-btn" class="btn-quiet !text-white" onclick={() => (confirmEndSessionId = s.id)}>End for everyone</button>
        </div>
      </div>

      <section class="flex w-[360px] shrink-0 flex-col self-center overflow-y-auto rounded-xl border border-white/20 bg-black/55 p-8 min-[1100px]:w-[540px] h-[calc(100%-112px)]">
        <h2 class="text-base">Share this code</h2>
        <div class="mt-2 flex items-center justify-between gap-3">
          <span class="min-w-0 break-all text-xl font-medium">{s.invite_code}</span>
          <button class="btn-icon !text-white hover:!text-text-primary" aria-label="Copy invite code" title="Copy code" onclick={copyInviteCode}><Copy size={20} strokeWidth={1.75} /></button>
        </div>
        <h3 class="mt-8 text-base">Here now, {s.participants.length}</h3>
        <div data-testid="watchtogether-participants-list" class="mt-3 border-t border-white/20">
          {#each s.participants as p (p.device_id)}
            <div data-testid={`watchtogether-participant-${p.device_name}`} class="flex items-center gap-4 border-b border-white/20 py-3 last:border-b-0">
              {#if p.device_id === 'desktop'}<House size={20} strokeWidth={1.75} class="shrink-0" />{:else}<Smartphone size={20} strokeWidth={1.75} class="shrink-0" />{/if}
              <span class="min-w-0">
                <span class="block truncate text-base font-medium" title={p.device_name}>{p.device_name}</span>
                <span class="block text-sm">{p.is_host ? 'Started it' : 'Here'}</span>
              </span>
            </div>
          {/each}
        </div>
      </section>
    </div>
  </div>
{/if}

{#if confirmEndSessionId !== null}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => { if (e.target === e.currentTarget) confirmEndSessionId = null; }}>
    <div class="dialog" role="alertdialog" aria-modal="true" aria-labelledby="end-title">
      <h2 id="end-title" class="text-lg font-medium">End this party?</h2>
      <p class="mt-2 text-sm text-text-secondary">It stops for everyone here and the code stops working.</p>
      <div class="mt-6 flex gap-3">
        <button data-testid="watchtogether-confirm-end-session-btn" class="btn-danger" onclick={handleEnd}>End for everyone</button>
        <button data-testid="watchtogether-cancel-end-session-btn" class="btn" use:focusMe onclick={() => (confirmEndSessionId = null)}>Keep it going</button>
      </div>
    </div>
  </div>
{/if}

{#if showCreateModal}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div data-testid="watchtogether-create-modal" class="scrim" onclick={(e) => { if (e.target === e.currentTarget) showCreateModal = false; }}>
    <form class="dialog" role="dialog" aria-modal="true" aria-labelledby="new-party" onsubmit={(e) => { e.preventDefault(); handleCreate(); }}>
      <h2 id="new-party" class="text-lg font-medium">New party</h2>
      <p class="mt-1 text-sm text-text-secondary">Everyone joins with one code.</p>
      <label class="mt-5 block text-sm text-text-secondary">Name (optional)
        <input data-testid="watchtogether-session-name-input" class="field mt-2" bind:value={newName} use:focusMe />
      </label>
      <p class="mt-4 text-sm text-text-secondary">Video (optional)</p>
      {#if newVideo}
        <p class="mt-1 truncate text-sm" title={newVideo}>{videoTitle(fileName(newVideo))}</p>
      {/if}
      <div class="mt-2 flex flex-wrap gap-2">
        <button type="button" class="btn" onclick={pickForDialog}>Choose a file</button>
        <button type="button" class="btn" disabled={creating} onclick={() => handleCreate(true)}>Create and pick from library</button>
      </div>
      <label class="mt-5 flex cursor-pointer items-start gap-3">
        <input data-testid="watchtogether-host-only-checkbox" type="checkbox" bind:checked={newHostOnlyControl} class="mt-0.5 h-4 w-4 shrink-0 accent-accent" />
        <span class="text-sm">
          Only I can control playback
          <span class="block text-xs text-text-secondary">
            {newHostOnlyControl ? 'Others follow along and can’t play, pause or seek.' : 'Anyone in the party can play, pause and seek.'}
          </span>
        </span>
      </label>
      {#if createError}<p class="mt-3 text-sm text-error">{createError}</p>{/if}
      <div class="mt-6 flex gap-3">
        <button type="submit" data-testid="watchtogether-create-submit" class="btn-primary" disabled={creating}>Create</button>
        <button type="button" data-testid="watchtogether-create-cancel" class="btn-quiet" onclick={() => (showCreateModal = false)}>Cancel</button>
      </div>
    </form>
  </div>
{/if}
