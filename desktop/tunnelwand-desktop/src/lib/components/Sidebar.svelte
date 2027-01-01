<script lang="ts">
  import { page } from '$app/stores';
  import { onMount } from 'svelte';
  import { Lock } from 'lucide-svelte';
  import { hasDesktopPassword } from '$lib/api/settings';
  import { SECTIONS, sectionFor } from '$lib/nav';
  import Logo from './Logo.svelte';

  interface Props {
    /** Called instead of a full window reload when the user locks the app. */
    onLockApp?: () => void;
  }

  let { onLockApp }: Props = $props();

  let current = $derived(sectionFor($page.url.pathname));
  let canLock = $state(false);

  function handleLockApp() {
    sessionStorage.removeItem('tw_authed');
    history.replaceState(null, '', '/');
    // Hand control back to +layout.svelte, which shows the unlock screen
    // without reloading the window.
    onLockApp?.();
  }

  onMount(() => {
    hasDesktopPassword().then((v) => (canLock = v)).catch(() => {});
  });
</script>

{#snippet face(Icon: any, label: string, active: boolean)}
  <span class="grid h-11 w-12 place-items-center rounded-md transition-colors {active ? 'bg-bg-raised' : 'group-hover:bg-bg-surface'}"><Icon size={19} strokeWidth={1.75} /></span>
  <span class="text-xs {active ? 'font-medium' : ''}">{label}</span>
{/snippet}

<nav aria-label="Main" class="flex h-screen w-[116px] shrink-0 flex-col items-center gap-3 overflow-y-auto py-7">
  <a href="/" aria-label="TunnelWand home" class="mb-5 shrink-0 text-text-primary"><Logo size={32} /></a>
  {#each SECTIONS as s (s.path)}
    {@const active = current === s}
    <a
      href={s.path}
      data-testid="nav-{s.label.toLowerCase()}"
      aria-current={active ? 'page' : undefined}
      class="group flex shrink-0 flex-col items-center gap-1 no-underline {active ? 'text-text-primary' : 'text-text-secondary hover:text-text-primary'}"
    >{@render face(s.icon, s.label, active)}</a>
  {/each}
  {#if canLock}
    <button
      type="button"
      onclick={handleLockApp}
      data-testid="nav-lock-app-btn"
      aria-label="Lock app"
      class="group mt-auto flex shrink-0 cursor-pointer flex-col items-center gap-1 border-none bg-transparent text-text-secondary hover:text-text-primary"
    >{@render face(Lock, 'Lock', false)}</button>
  {/if}
</nav>
