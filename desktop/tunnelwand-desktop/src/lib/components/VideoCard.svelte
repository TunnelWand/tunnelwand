<script lang="ts">
  import { Play, Heart, Ellipsis, Film, Music, Image, File } from 'lucide-svelte';

  interface Props {
    title: string;
    /** One line under the title. */
    details?: string;
    thumb?: string;
    mediaType?: string | null;
    /** Shown on the thumbnail, bottom right. */
    duration?: string;
    /** 0 to 100, drawn along the bottom of the thumbnail. */
    progress?: number;
    /** A warning over the thumbnail, e.g. the drive is not connected. */
    warning?: string;
    favorite?: boolean;
    /** Keeps a heart beside the title instead of one that appears on the thumbnail. */
    heartBelow?: boolean;
    onopen: () => void;
    onfavorite?: () => void;
    /** Opens the menu at this point. Also used for right-click. */
    onmore?: (x: number, y: number) => void;
    testid?: string;
    playTestid?: string;
    heartTestid?: string;
  }

  let {
    title, details, thumb, mediaType = 'video', duration, progress, warning, favorite = false,
    heartBelow = false, onopen, onfavorite, onmore, testid, playTestid, heartTestid,
  }: Props = $props();

  let Placeholder = $derived(mediaType === 'audio' ? Music : mediaType === 'image' ? Image : mediaType === 'video' ? Film : File);
  let heartLabel = $derived(`${favorite ? 'Remove' : 'Add'} ${title} ${favorite ? 'from' : 'to'} favorites`);
  const reveal = 'opacity-0 transition-opacity group-hover:opacity-100 group-focus-within:opacity-100';
  const round = 'grid cursor-pointer place-items-center rounded-full border-0 bg-white/90 text-text-primary hover:bg-white';

  function context(e: MouseEvent) {
    if (!onmore) return;
    e.preventDefault();
    e.stopPropagation();
    onmore(e.clientX, e.clientY);
  }

  function more(e: MouseEvent) {
    const r = (e.currentTarget as HTMLElement).getBoundingClientRect();
    onmore?.(r.left, r.bottom + 6);
  }
</script>

<!-- svelte-ignore a11y_no_static_element_interactions -->
<div class="group relative min-w-0" data-testid={testid} oncontextmenu={context}>
  <div class="relative aspect-[5/3] overflow-hidden rounded-[18px] bg-bg-surface">
    {#if thumb}
      <img src={thumb} alt="" class="absolute inset-0 h-full w-full object-cover {warning ? 'opacity-40' : ''}" />
    {:else}
      <div class="absolute inset-0 grid place-items-center text-text-secondary"><Placeholder size={20} strokeWidth={1.75} /></div>
    {/if}
    {#if duration}
      <span class="absolute bottom-2 right-2 rounded-sm bg-text-primary/70 px-2 text-sm text-white">{duration}</span>
    {/if}
    {#if progress !== undefined}
      <div class="absolute inset-x-0 bottom-0 h-1 bg-white/40"><div class="h-full bg-white" style="width: {progress}%"></div></div>
    {/if}
    {#if warning}
      <span class="absolute left-2 top-2 rounded-sm bg-white px-2 py-0.5 text-xs text-warning">{warning}</span>
    {/if}
  </div>

  <div class="mt-3 flex min-w-0 items-start gap-2 {onfavorite && heartBelow ? 'pr-10' : ''}">
    <div class="min-w-0 flex-1">
      <h3 class="truncate text-base font-medium text-text-primary" {title}>{title}</h3>
      {#if details}<p class="truncate text-sm text-text-secondary" title={details}>{details}</p>{/if}
    </div>
  </div>

  <!-- Covers the whole card, so one tab stop opens the video. -->
  <button type="button" class="absolute inset-0 cursor-pointer rounded-[18px] border-0 bg-transparent" aria-label={title} onclick={onopen}></button>

  <div class="pointer-events-none absolute inset-x-0 top-0 aspect-[5/3]">
    {#if !warning}
      <button type="button" tabindex="-1" data-testid={playTestid} aria-label="Play {title}" onclick={onopen}
        class="pointer-events-auto absolute left-1/2 top-1/2 h-12 w-12 -translate-x-1/2 -translate-y-1/2 {round} {reveal}">
        <Play size={18} strokeWidth={1.75} fill="currentColor" />
      </button>
    {/if}
    <div class="absolute right-2 top-2 flex gap-1.5 {reveal}">
      {#if onfavorite && !heartBelow}
        <button type="button" data-testid={heartTestid} aria-label={heartLabel} aria-pressed={favorite} onclick={onfavorite} class="pointer-events-auto h-8 w-8 {round}">
          <Heart size={18} strokeWidth={1.75} fill={favorite ? 'currentColor' : 'none'} />
        </button>
      {/if}
      {#if onmore}
        <button type="button" aria-label="More for {title}" aria-haspopup="menu" onclick={more} class="pointer-events-auto h-8 w-8 {round}">
          <Ellipsis size={18} strokeWidth={1.75} />
        </button>
      {/if}
    </div>
  </div>

  {#if onfavorite && heartBelow}
    <button type="button" data-testid={heartTestid} aria-label={heartLabel} aria-pressed={favorite} onclick={onfavorite}
      class="btn-icon absolute -right-2 bottom-3">
      <Heart size={18} strokeWidth={1.75} class="text-text-primary" fill={favorite ? 'currentColor' : 'none'} />
    </button>
  {/if}
</div>
