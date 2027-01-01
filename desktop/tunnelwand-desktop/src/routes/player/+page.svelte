<script lang="ts">
  import { onMount, onDestroy } from 'svelte';
  import { page } from '$app/stores';
  import {
    ChevronLeft, Play, Pause, RotateCcw, RotateCw, Volume2, VolumeX,
    Maximize, Minimize, ExternalLink
  } from 'lucide-svelte';
  import { watchSession } from '$lib/stores/watchSession.svelte';
  import { getLocalVideoUrl, openWithPlayer, listVideoPlayers, recordWatchProgress, queryIndexedLibrary, listDrives, mountDrive, type DriveInfo } from '$lib/api/tauri';
  import { formatBytes } from '$lib/utils/format';
  import { friendlyError } from '$lib/utils/errors';

  // State
  let videoEl: HTMLVideoElement | undefined = $state();
  let isPlaying = $state(false);
  let volume = $state(80);
  let isMuted = $state(false);
  let progress = $state(0);
  let currentTime = $state(0);
  let duration = $state(0);
  let showControls = $state(true);
  let isFullscreen = $state(false);
  let videoSrc = $state('');
  let videoName = $state('');
  let error = $state('');
  let hideTimeout: ReturnType<typeof setTimeout>;
  let openWithMenu = $state(false);
  let players = $state<[string, string][]>([]);
  let gainNode: GainNode | undefined;
  let audioCtx: AudioContext | undefined;
  let videoDbId = $state<number | null>(null);
  let lastProgressSave = $state(0);

  // Inline drive-mount state (mirrors browser/+page.svelte's mount dialog so a
  // "file not found" error caused by an unmounted drive can be fixed without
  // leaving the player).
  let drives = $state<DriveInfo[]>([]);
  let unmountedDrives = $derived(drives.filter(d => !d.is_mounted));
  let driveMenuOpen = $state(false);
  let mountDialog = $state<{ device: DriveInfo; step: 'confirm' | 'password' | 'mounting' } | null>(null);
  let mountPassword = $state('');
  let mountError = $state('');
  let driveCheckMessage = $state('');

  // Derive from URL query params
  let filePath = $derived($page.url.searchParams.get('path') || '');
  let fileName = $derived($page.url.searchParams.get('name') || '');

  // True when the current error looks like a missing file / unmounted drive,
  // as opposed to e.g. an unsupported codec or a network hiccup.
  let isMissingFileError = $derived(
    !!error && (error.includes('File not found') || error.includes('not found') || error.includes('No such file'))
  );

  // Whenever the player lands on a missing-file error, refresh the drive list
  // so the "Mount Drive" affordance can offer the right unmounted drive(s).
  $effect(() => {
    if (isMissingFileError) {
      listDrives().then(d => drives = d).catch(() => {});
    }
  });

  function formatTime(secs: number): string {
    if (!secs || isNaN(secs)) return '0:00';
    const h = Math.floor(secs / 3600);
    const m = Math.floor((secs % 3600) / 60);
    const s = Math.floor(secs % 60);
    if (h > 0) return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
    return `${m}:${String(s).padStart(2, '0')}`;
  }

  const focusMe = (node: HTMLElement) => node.focus();

  async function toggleOpenWith() {
    if (players.length === 0) players = await listVideoPlayers().catch(() => []);
    openWithMenu = !openWithMenu;
  }

  function onFullscreenChange() {
    isFullscreen = !!document.fullscreenElement;
  }

  function titleFromName(name: string): string {
    return name.replace(/\.[^.]+$/, '').replace(/[._-]+/g, ' ').trim();
  }

  function togglePlay() {
    if (!videoEl) return;
    if (videoEl.paused) {
      videoEl.play();
    } else {
      videoEl.pause();
    }
  }

  function seek(e: MouseEvent) {
    if (!videoEl || !duration) return;
    const bar = e.currentTarget as HTMLElement;
    const rect = bar.getBoundingClientRect();
    const pct = (e.clientX - rect.left) / rect.width;
    videoEl.currentTime = pct * duration;
  }

  function initAudioBoost() {
    if (audioCtx || !videoEl) return;
    audioCtx = new AudioContext();
    const source = audioCtx.createMediaElementSource(videoEl);
    gainNode = audioCtx.createGain();
    source.connect(gainNode);
    gainNode.connect(audioCtx.destination);
    gainNode.gain.value = volume / 100;
  }

  function setVolume(val: number) {
    volume = val;
    isMuted = val === 0;
    if (gainNode) {
      gainNode.gain.value = val / 100; // 0..2.0 for 0%..200%
    } else if (videoEl) {
      videoEl.volume = Math.min(val / 100, 1);
    }
  }

  function toggleMute() {
    if (!videoEl) return;
    isMuted = !isMuted;
    videoEl.muted = isMuted;
  }

  function skip(seconds: number) {
    if (!videoEl) return;
    videoEl.currentTime = Math.max(0, Math.min(duration, videoEl.currentTime + seconds));
  }

  function toggleFullscreen() {
    if (!document.fullscreenElement) {
      document.documentElement.requestFullscreen();
    } else {
      document.exitFullscreen();
    }
  }

  function onMouseMove() {
    showControls = true;
    clearTimeout(hideTimeout);
    if (isPlaying) {
      hideTimeout = setTimeout(() => showControls = false, 3000);
    }
  }

  function handleKeydown(e: KeyboardEvent) {
    // A menu or dialog takes Escape first, and typing is never a shortcut.
    if (e.code === 'Escape' && (openWithMenu || driveMenuOpen || mountDialog)) {
      openWithMenu = false;
      driveMenuOpen = false;
      if (mountDialog && mountDialog.step !== 'mounting') mountDialog = null;
      return;
    }
    if (mountDialog) return;
    if (e.code === 'Space') { e.preventDefault(); togglePlay(); }
    else if (e.code === 'ArrowRight') skip(10);
    else if (e.code === 'ArrowLeft') skip(-10);
    else if (e.code === 'ArrowUp') { e.preventDefault(); setVolume(Math.min(200, volume + 5)); }
    else if (e.code === 'ArrowDown') { e.preventDefault(); setVolume(Math.max(0, volume - 5)); }
    else if (e.code === 'KeyF') toggleFullscreen();
    else if (e.code === 'KeyM') toggleMute();
    else if (e.code === 'Escape') history.back();
  }

  // (Re-)loads the current video. Used on mount and by the error panel's Retry button.
  async function loadVideo() {
    if (!filePath) {
      error = 'No video path provided';
      return;
    }
    error = '';
    videoSrc = '';
    videoName = titleFromName(fileName || filePath.split('/').pop() || 'Video');
    try {
      videoSrc = await getLocalVideoUrl(filePath);
    } catch (e) {
      error = friendlyError(e, 'Could not load this video.');
    }
    // Resolve video DB id for watch progress tracking
    try {
      const res = await queryIndexedLibrary({ search: filePath.split('/').pop() || '', page_size: 1 });
      const match = res.items.find(i => i.path === filePath);
      if (match) videoDbId = match.id;
    } catch {}
  }

  // Kicks off the inline mount flow from the error panel. With a single
  // unmounted drive, jump straight to the confirm step; with several, let the
  // user pick which one; with none, re-check fresh and say so.
  async function openMountFlow() {
    driveCheckMessage = '';
    if (unmountedDrives.length === 1) {
      startMount(unmountedDrives[0]);
      return;
    }
    if (unmountedDrives.length > 1) {
      driveMenuOpen = !driveMenuOpen;
      return;
    }
    const list = await listDrives().catch(() => drives);
    drives = list;
    const candidates = list.filter(d => !d.is_mounted);
    if (candidates.length === 1) {
      startMount(candidates[0]);
    } else if (candidates.length > 1) {
      driveMenuOpen = true;
    } else {
      driveCheckMessage = 'No drive is waiting to be connected. Look in Folders instead.';
    }
  }

  function startMount(drive: DriveInfo) {
    driveMenuOpen = false;
    driveCheckMessage = '';
    mountDialog = { device: drive, step: 'confirm' };
    mountPassword = '';
    mountError = '';
  }

  // Same mount logic as browser/+page.svelte's attemptMount, except on
  // success it retries the video in place instead of navigating to a folder.
  async function attemptMount(password?: string) {
    if (!mountDialog) return;
    const drive = mountDialog.device;
    mountDialog = { device: drive, step: 'mounting' };
    mountError = '';
    try {
      await mountDrive(drive.device);
      drives = await listDrives().catch(() => drives);
      mountDialog = null;
      mountPassword = '';
      // The drive is mounted now — retry loading the same video.
      await loadVideo();
    } catch (e) {
      const err = String(e);
      if (err === 'NEEDS_PASSWORD' || err.includes('NEEDS_PASSWORD')) {
        mountDialog = { device: drive, step: 'password' };
        mountError = '';
      } else if (err === 'WRONG_PASSWORD' || err.includes('WRONG_PASSWORD')) {
        mountDialog = { device: drive, step: 'password' };
        mountError = 'That password is not right. Try again.';
        mountPassword = '';
      } else {
        mountDialog = { device: drive, step: 'password' };
        mountError = err;
      }
    }
  }

  function videoErrorFallback(mediaError: MediaError | null): string {
    switch (mediaError?.code) {
      case MediaError.MEDIA_ERR_ABORTED:
        return 'Video loading was aborted.';
      case MediaError.MEDIA_ERR_NETWORK:
        return 'A network error interrupted video playback.';
      case MediaError.MEDIA_ERR_DECODE:
        return 'The video could not be decoded. The file may be corrupted.';
      case MediaError.MEDIA_ERR_SRC_NOT_SUPPORTED:
        return 'This video format is not supported, or the file could not be found.';
      default:
        return 'Failed to load video.';
    }
  }

  function handleVideoError() {
    // The <video> element's onerror gives no JS Error, only a MediaError on
    // videoEl.error. Clear videoSrc too so the (now-broken) video branch can't
    // reappear if error is ever cleared without going through loadVideo().
    const mediaError = videoEl?.error ?? null;
    error = friendlyError(mediaError?.message, videoErrorFallback(mediaError));
    videoSrc = '';
  }

  onMount(() => {
    // Added before loading: leaving mid-load must still find them to remove.
    document.addEventListener('fullscreenchange', onFullscreenChange);
    document.addEventListener('keydown', handleKeydown);
    loadVideo();
  });

  onDestroy(() => {
    // Save final progress on unmount
    if (videoDbId && currentTime > 0) {
      recordWatchProgress(videoDbId, currentTime).catch(() => {});
    }
    clearTimeout(hideTimeout);
    document.removeEventListener('keydown', handleKeydown);
    document.removeEventListener('fullscreenchange', onFullscreenChange);
  });
</script>

{#snippet openWith(cls: string, side: string)}
  <div class="relative shrink-0">
    <button data-testid="player-open-with-btn" aria-label="Open with another player" aria-expanded={openWithMenu} class={cls}
      onclick={(e) => { e.stopPropagation(); toggleOpenWith(); }}>
      <ExternalLink size={18} strokeWidth={1.75} /> Open with
    </button>
    {#if openWithMenu}
      <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
      <div class="fixed inset-0 z-40" onclick={(e) => { e.stopPropagation(); openWithMenu = false; }}></div>
      <div data-testid="player-open-with-menu" class="menu absolute top-full z-50 mt-2 min-w-[200px] text-left text-sm {side}">
        <button class="btn-quiet w-full !justify-start !text-text-primary hover:bg-bg-hover"
          onclick={(e) => { e.stopPropagation(); openWithPlayer(filePath); openWithMenu = false; }}>
          Default player
        </button>
        {#each players.filter(([bin]) => bin !== 'xdg-open') as [bin, label]}
          <button class="btn-quiet w-full !justify-start !text-text-primary hover:bg-bg-hover"
            onclick={(e) => { e.stopPropagation(); openWithPlayer(filePath, bin); openWithMenu = false; }}>
            {label}
          </button>
        {/each}
      </div>
    {/if}
  </div>
{/snippet}

<!-- The player covers the whole window. -->
<!-- svelte-ignore a11y_no_static_element_interactions -->
<div
  class="fixed inset-0 z-30 flex items-center justify-center {error ? 'bg-bg-page' : 'bg-black text-white'}"
  onmousemove={onMouseMove}
  onmouseleave={() => { if (isPlaying) showControls = false; }}
>
  {#if error}
    <button data-testid="player-back-btn" class="btn absolute left-8 top-7" aria-label="Back" onclick={() => history.back()}>
      <ChevronLeft size={18} strokeWidth={1.75} /> Back
    </button>
    <div data-testid="player-error" class="flex max-w-xl flex-col items-center gap-3 px-6 text-center">
      <span class="mb-6 grid h-16 w-24 place-items-center rounded-sm border-2 border-text-primary"><Play size={20} fill="currentColor" /></span>
      <h1 class="text-xl font-medium">{isMissingFileError ? 'This file can’t be found' : 'This one won’t play here'}</h1>
      <p class="text-base text-text-secondary">
        {isMissingFileError ? 'It may have moved, or be on a drive that is not connected.' : 'Another player on this computer may open it.'}
      </p>
      <p class="text-sm text-error">{error}</p>
      <div class="mt-4 flex flex-wrap items-center justify-center gap-3">
        {#if isMissingFileError}
          <button data-testid="player-retry-btn" class="btn-primary" onclick={loadVideo}>Try again</button>
          <div class="relative">
            <button data-testid="player-mount-drive-btn" class="btn" onclick={openMountFlow}>Connect a drive</button>
            {#if driveMenuOpen}
              <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
              <div class="fixed inset-0 z-40" onclick={() => (driveMenuOpen = false)}></div>
              <div data-testid="player-mount-drive-menu" class="menu absolute left-1/2 top-full z-50 mt-2 min-w-[220px] -translate-x-1/2">
                {#each unmountedDrives as drive}
                  <button class="btn-quiet w-full !justify-start !text-text-primary hover:bg-bg-hover" onclick={() => startMount(drive)}>{drive.name}</button>
                {/each}
              </div>
            {/if}
          </div>
          <a href="/browser" class="btn-quiet">Open Folders</a>
        {:else}
          {#if filePath}{@render openWith('btn-primary', 'left-0')}{/if}
          <button data-testid="player-retry-btn" class="btn" onclick={loadVideo}>Try again</button>
        {/if}
        <a href="/library" class="btn-quiet">Back to Library</a>
      </div>
      {#if driveCheckMessage}
        <p class="text-sm text-text-secondary">{driveCheckMessage}</p>
      {/if}
    </div>
  {:else if videoSrc}
    <!-- Video element -->
    <video
      data-testid="player-video"
      bind:this={videoEl}
      src={videoSrc}
      class="w-full h-full object-contain"
      onclick={togglePlay}
      ondblclick={toggleFullscreen}
      ontimeupdate={() => {
        if (videoEl) {
          currentTime = videoEl.currentTime;
          duration = videoEl.duration || 0;
          progress = duration ? (currentTime / duration) * 100 : 0;
          // Save watch progress every 10 seconds
          if (videoDbId && Math.abs(currentTime - lastProgressSave) >= 10) {
            lastProgressSave = currentTime;
            recordWatchProgress(videoDbId, currentTime).catch(() => {});
          }
        }
      }}
      onplay={() => { isPlaying = true; }}
      onpause={() => { isPlaying = false; showControls = true; }}
      onloadedmetadata={() => {
        if (videoEl) {
          duration = videoEl.duration;
          initAudioBoost();
          setVolume(volume);
        }
      }}
      onerror={handleVideoError}
      autoplay
    ></video>
  {:else}
    <div class="text-white/20"><Play size={64} /></div>
  {/if}

  {#if !error}
    {@const glass = 'border border-white/20 bg-black/55'}
    {@const tool = 'grid h-11 w-11 shrink-0 cursor-pointer place-items-center rounded-md border-0 bg-transparent text-white hover:bg-white/15'}
    {@const pill = `flex min-h-12 shrink-0 cursor-pointer items-center gap-3 rounded-md px-5 text-sm font-medium text-white hover:bg-white/15 ${glass}`}
    {@const fade = `transition-opacity duration-300 ${showControls ? 'opacity-100' : 'pointer-events-none opacity-0'}`}

    <!-- Top bar -->
    <div class="absolute inset-x-8 top-7 grid grid-cols-[1fr_auto_1fr] items-center gap-4 {fade}">
      <button data-testid="player-back-btn" class="{pill} justify-self-start" aria-label="Back" onclick={() => history.back()}>
        <ChevronLeft size={18} strokeWidth={1.75} /> Back
      </button>
      <span class="max-w-[50vw] truncate text-base font-medium" title={videoName}>{videoName}</span>
      <div class="justify-self-end">{@render openWith(pill, 'right-0 text-text-primary')}</div>
    </div>

    <!-- Bottom controls. Lifted clear of the party pill when there is one. -->
    <div data-testid="player-controls-bar" class="absolute inset-x-8 rounded-xl px-6 py-4 {glass} {fade} {watchSession.current ? 'bottom-24' : 'bottom-7'}">
      <div data-testid="player-time" class="flex items-center gap-4 text-sm tabular-nums">
        <span class="w-16 shrink-0">{formatTime(currentTime)}</span>
        <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
        <div data-testid="player-seek-bar" class="relative flex h-6 flex-1 cursor-pointer items-center" onclick={seek}>
          <div class="h-0.5 w-full bg-white/35"><div class="h-full bg-white" style="width: {progress}%"></div></div>
          <div class="absolute h-3.5 w-3.5 -translate-x-1/2 rounded-full bg-white" style="left: {progress}%"></div>
        </div>
        <span class="sr-only">/</span>
        <span class="w-16 shrink-0 text-right">{formatTime(duration)}</span>
      </div>
      <div class="mt-3 flex items-center gap-3">
        <button data-testid="player-play-pause-btn" aria-pressed={isPlaying} aria-label={isPlaying ? 'Pause' : 'Play'} class="grid h-14 w-14 shrink-0 cursor-pointer place-items-center rounded-lg border-0 bg-white text-text-primary" onclick={togglePlay}>
          {#if isPlaying}<Pause data-testid="player-pause-icon" size={20} strokeWidth={1.75} />{:else}<Play data-testid="player-play-icon" size={20} strokeWidth={1.75} />{/if}
        </button>
        <button data-testid="player-skip-back-btn" aria-label="Skip back 10 seconds" class="{tool} ml-4" onclick={() => skip(-10)}><RotateCcw size={20} strokeWidth={1.75} /></button>
        <button data-testid="player-skip-forward-btn" aria-label="Skip forward 10 seconds" class={tool} onclick={() => skip(10)}><RotateCw size={20} strokeWidth={1.75} /></button>
        <button data-testid="player-mute-btn" aria-label={isMuted || volume === 0 ? 'Unmute' : 'Mute'} class="{tool} ml-4" onclick={toggleMute}>
          {#if isMuted || volume === 0}<VolumeX size={20} strokeWidth={1.75} />{:else}<Volume2 size={20} strokeWidth={1.75} />{/if}
        </button>
        <input data-testid="player-volume-slider" aria-label="Volume" type="range" min="0" max="200" value={volume}
          oninput={(e) => setVolume(Number(e.currentTarget.value))} class="w-28 accent-white" />
        <span class="w-10 text-sm tabular-nums">{volume}%</span>
        <button data-testid="player-fullscreen-btn" aria-label={isFullscreen ? 'Exit full screen' : 'Full screen'} class="{tool} ml-auto" onclick={toggleFullscreen}>
          {#if isFullscreen}<Minimize size={20} strokeWidth={1.75} />{:else}<Maximize size={20} strokeWidth={1.75} />{/if}
        </button>
      </div>
    </div>
  {/if}
</div>

<!-- Connect drive dialog (same flow as Folders, retries the video on success) -->
{#if mountDialog}
  <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_static_element_interactions -->
  <div class="scrim" onclick={(e) => { if (e.target === e.currentTarget && mountDialog?.step !== 'mounting') mountDialog = null; }}>
    <div data-testid="player-mount-dialog" class="dialog" role="dialog" aria-modal="true" aria-labelledby="mount-title">
      <h2 id="mount-title" class="truncate text-lg font-medium" title={mountDialog.device.name}>Connect {mountDialog.device.name}</h2>
      <p class="mt-1 truncate text-xs text-text-secondary">{mountDialog.device.device}, {mountDialog.device.fs_type}, {formatBytes(mountDialog.device.total_space)}</p>
      {#if mountDialog.step === 'confirm'}
        <p class="mt-4 text-sm text-text-secondary">This drive is not connected. Connect it now and carry on playing?</p>
        <div class="mt-6 flex gap-3">
          <button class="btn-primary" onclick={() => attemptMount()}>Connect</button>
          <button class="btn" use:focusMe onclick={() => (mountDialog = null)}>Cancel</button>
        </div>
      {:else if mountDialog.step === 'password'}
        <p class="mt-4 text-sm text-text-secondary">Connecting it needs this computer’s administrator password.</p>
        {#if mountError}<p class="mt-2 text-sm text-error">{mountError}</p>{/if}
        <input type="password" aria-label="Password" placeholder="Password" class="field mt-4" bind:value={mountPassword} use:focusMe
          onkeydown={(e) => { if (e.key === 'Enter' && mountPassword) attemptMount(mountPassword); }} />
        <div class="mt-6 flex gap-3">
          <button class="btn-primary" disabled={!mountPassword} onclick={() => attemptMount(mountPassword)}>Connect</button>
          <button class="btn-quiet" onclick={() => (mountDialog = null)}>Cancel</button>
        </div>
      {:else}
        <p class="mt-4 text-sm text-text-secondary">Connecting {mountDialog.device.name}…</p>
      {/if}
    </div>
  </div>
{/if}
