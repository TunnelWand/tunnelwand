<script lang="ts">
  import { CheckCircle2, AlertCircle, Info, X } from 'lucide-svelte';
  import { toast } from '$lib/stores/toast';

  const ICONS = { success: CheckCircle2, error: AlertCircle, info: Info } as const;
</script>

<!--
  Small stacked snackbar, mounted once near the app root (see +layout.svelte).
  Each toast auto-dismisses after a few seconds (see toast.ts) and can also
  be dismissed early with the close button.
-->
<div class="pointer-events-none fixed inset-x-0 bottom-5 z-[200] flex flex-col items-center gap-2 px-4">
  {#each $toast as t (t.id)}
    {@const Icon = ICONS[t.type]}
    <div
      data-testid="toast-{t.type}"
      class="toast-item pointer-events-auto flex w-full max-w-sm items-center gap-3 rounded-lg bg-accent px-5 py-3 text-white shadow-2xl shadow-black/30"
      role="status"
    >
      <Icon size={16} class="shrink-0" />
      <span class="flex-1 text-sm text-white">{t.message}</span>
      <button
        type="button"
        onclick={() => toast.dismiss(t.id)}
        aria-label="Dismiss notification"
        class="shrink-0 rounded-md p-1 border-none bg-transparent text-white/70 transition-colors hover:text-white cursor-pointer"
      >
        <X size={13} />
      </button>
    </div>
  {/each}
</div>

<style>
  .toast-item {
    animation: toast-in 160ms ease-out;
  }

  @keyframes toast-in {
    from {
      opacity: 0;
      transform: translateY(8px);
    }
    to {
      opacity: 1;
      transform: translateY(0);
    }
  }
</style>
