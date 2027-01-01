<script lang="ts">
  import { onMount, onDestroy } from 'svelte';
  import PageShell from '$lib/components/PageShell.svelte';
  import EmptyState from '$lib/components/EmptyState.svelte';
  import Dialog from '$lib/components/SettingsActivityDialog.svelte';
  import { listAuditLog, clearAuditLog, type AuditEntry } from '$lib/api/tauri';
  import {
    Shield, Smartphone, KeyRound, CircleAlert, Clock, Play, Wifi, FolderLock,
    Power, SlidersHorizontal, File, ChevronDown,
  } from 'lucide-svelte';
  import { toast } from '$lib/stores/toast';

  let entries: AuditEntry[] = $state([]);
  let loading = $state(true);
  let loadError = $state(false);
  let clearing = $state(false);
  let confirmClear = $state(false);

  let filterSeverity = $state<'all' | 'info' | 'warning' | 'error'>('all');
  let filterCategory = $state<'all' | 'auth' | 'streaming' | 'security' | 'system'>('all');

  let pollInterval: ReturnType<typeof setInterval>;

  const EVENT_META: Record<string, { icon: typeof Shield; category: string }> = {
    device_paired:        { icon: Smartphone, category: 'auth' },
    pairing_failed:       { icon: CircleAlert, category: 'auth' },
    rate_limit_exceeded:  { icon: CircleAlert, category: 'security' },
    auth_failed:          { icon: Shield,     category: 'security' },
    token_refreshed:      { icon: KeyRound,   category: 'auth' },
    token_refresh_failed: { icon: KeyRound,   category: 'auth' },
    token_revoked:        { icon: KeyRound,   category: 'auth' },
    device_revoked:       { icon: Smartphone, category: 'auth' },
    file_streamed:        { icon: Play,       category: 'streaming' },
    path_access_denied:   { icon: FolderLock, category: 'security' },
    stream_created:       { icon: Wifi,       category: 'streaming' },
    stream_ended:         { icon: Wifi,       category: 'streaming' },
    server_started:       { icon: Power,      category: 'system' },
    server_stopped:       { icon: Power,      category: 'system' },
    settings_changed:     { icon: SlidersHorizontal, category: 'system' },
    file_shared:          { icon: File,       category: 'streaming' },
  };

  function iconFor(entry: AuditEntry) {
    if (entry.severity !== 'info') return CircleAlert;
    return EVENT_META[entry.event_type]?.icon ?? Clock;
  }

  const filtered = $derived(entries.filter(e => {
    if (filterSeverity !== 'all' && e.severity !== filterSeverity) return false;
    if (filterCategory !== 'all' && (EVENT_META[e.event_type]?.category ?? 'system') !== filterCategory) return false;
    return true;
  }));

  // Names used by more than one phone: those rows also show part of the id.
  const sharedNames = $derived.by(() => {
    const ids = new Map<string, Set<string>>();
    for (const e of entries) {
      if (!e.device_name || !e.device_id) continue;
      ids.set(e.device_name, (ids.get(e.device_name) ?? new Set()).add(e.device_id));
    }
    return new Set([...ids].filter(([, set]) => set.size > 1).map(([name]) => name));
  });

  // Times from the app have no zone and are UTC.
  function when(iso: string): Date {
    return new Date(/(Z|[+-]\d\d:?\d\d)$/.test(iso) ? iso : iso.replace(' ', 'T') + 'Z');
  }

  function dayLabel(iso: string): string {
    const d = when(iso);
    const day = new Date();
    if (d.toDateString() === day.toDateString()) return 'Today';
    day.setDate(day.getDate() - 1);
    if (d.toDateString() === day.toDateString()) return 'Yesterday';
    return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric' });
  }

  const grouped = $derived.by(() => {
    const groups: { label: string; entries: AuditEntry[] }[] = [];
    for (const e of filtered) {
      const label = dayLabel(e.created_at);
      if (groups.at(-1)?.label !== label) groups.push({ label, entries: [] });
      groups.at(-1)!.entries.push(e);
    }
    return groups;
  });

  function subline(entry: AuditEntry): string {
    const phone = entry.device_name && entry.device_id && sharedNames.has(entry.device_name)
      ? `${entry.device_name} (${entry.device_id.slice(0, 8)})`
      : entry.device_name;
    return [entry.detail, phone, entry.ip_address].filter(Boolean).join(', ');
  }

  async function fetchLog() {
    loading = true;
    loadError = false;
    try {
      entries = await listAuditLog(200);
    } catch {
      loadError = true;
    } finally {
      loading = false;
    }
  }

  async function silentRefresh() {
    try {
      const fresh = await listAuditLog(200);
      if (fresh.length !== entries.length || fresh[0]?.id !== entries[0]?.id) entries = fresh;
      loadError = false;
    } catch { /* the next try may work */ }
  }

  async function handleClear() {
    clearing = true;
    try {
      await clearAuditLog();
      entries = [];
      toast.show('List cleared');
    } catch {
      toast.show("Couldn't clear the list", 'error');
    } finally {
      clearing = false;
      confirmClear = false;
    }
  }

  onMount(() => {
    fetchLog();
    pollInterval = setInterval(silentRefresh, 5000);
  });

  onDestroy(() => {
    clearInterval(pollInterval);
  });

  const selectClass = 'h-11 cursor-pointer appearance-none rounded-md border-0 bg-transparent pl-2 pr-7 text-sm text-text-secondary hover:text-text-primary';
</script>

<PageShell title="Activity">
  {#snippet toolbar()}
    {#if entries.length > 0}
      <div class="relative">
        <select data-testid="auditlog-filter-severity" bind:value={filterSeverity} aria-label="Level" class={selectClass}>
          <option value="all">All levels</option>
          <option value="info">Info</option>
          <option value="warning">Warnings</option>
          <option value="error">Errors</option>
        </select>
        <ChevronDown size={16} strokeWidth={1.75} class="pointer-events-none absolute right-1.5 top-1/2 -translate-y-1/2 text-text-secondary" />
      </div>
      <div class="relative">
        <select data-testid="auditlog-filter-category" bind:value={filterCategory} aria-label="Kind" class={selectClass}>
          <option value="all">All kinds</option>
          <option value="auth">Sign-ins</option>
          <option value="streaming">Playing</option>
          <option value="security">Safety</option>
          <option value="system">This computer</option>
        </select>
        <ChevronDown size={16} strokeWidth={1.75} class="pointer-events-none absolute right-1.5 top-1/2 -translate-y-1/2 text-text-secondary" />
      </div>
      <button data-testid="auditlog-clear-log-btn" class="btn-quiet" onclick={() => (confirmClear = true)}>Clear</button>
    {/if}
  {/snippet}

  {#if loading}
    <div class="h-48 shrink-0 rounded-xl bg-bg-surface" aria-hidden="true"></div>
  {:else if loadError}
    <div class="card flex flex-wrap items-center justify-between gap-4" role="alert">
      <p class="text-sm text-error">Couldn't load what happened.</p>
      <button class="btn" onclick={fetchLog}>Try again</button>
    </div>
  {:else if entries.length === 0}
    <div data-testid="auditlog-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="Nothing yet" body="Playing, new phones and anything unusual show up here." icon={Clock} />
    </div>
  {:else if filtered.length === 0}
    <div data-testid="auditlog-empty-state" class="flex flex-1 flex-col">
      <EmptyState title="Nothing matches" body="Try another level or kind.">
        <button class="btn" onclick={() => { filterSeverity = 'all'; filterCategory = 'all'; }}>Show everything</button>
      </EmptyState>
    </div>
  {:else}
    <div data-testid="auditlog-list" class="flex flex-col gap-6">
      {#each grouped as group (group.label)}
        <section>
          <h2 class="mb-3 text-base font-medium text-text-primary">{group.label}</h2>
          <div class="rows">
            {#each group.entries as entry (entry.id)}
              {@const Icon = iconFor(entry)}
              {@const sub = subline(entry)}
              <div data-testid="audit-log-row" data-entry-id={entry.id} class="row">
                <Icon size={20} strokeWidth={1.75} class="shrink-0 text-text-primary" />
                <div class="min-w-0 flex-1">
                  <p class="truncate text-base font-medium text-text-primary" title={entry.action}>{entry.action}</p>
                  {#if sub}<p class="truncate text-sm text-text-secondary" title={sub}>{sub}</p>{/if}
                </div>
                {#if entry.severity === 'warning' || entry.severity === 'error'}
                  <span class="flex shrink-0 items-center gap-2 text-sm {entry.severity === 'error' ? 'text-error' : 'text-warning'}">
                    <span class="h-2 w-2 rounded-full bg-current" aria-hidden="true"></span>
                    {entry.severity === 'error' ? 'Error' : 'Warning'}
                  </span>
                {/if}
                <time class="w-12 shrink-0 text-right text-sm text-text-secondary" title={when(entry.created_at).toLocaleString()}>
                  {when(entry.created_at).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}
                </time>
              </div>
            {/each}
          </div>
        </section>
      {/each}
    </div>
  {/if}
</PageShell>

{#if confirmClear}
  <Dialog title="Clear this list?" busy={clearing} onclose={() => (confirmClear = false)}>
    <p class="mt-3 text-sm text-text-secondary">You won't be able to see what happened before now. This can't be undone.</p>
    <div class="mt-6 flex flex-wrap gap-3">
      <button data-testid="confirm-auditlog-clear-btn" class="btn-danger" onclick={handleClear} disabled={clearing}>Clear list</button>
      <button data-testid="cancel-auditlog-clear-btn" data-autofocus class="btn" onclick={() => (confirmClear = false)} disabled={clearing}>Keep it</button>
    </div>
  </Dialog>
{/if}
