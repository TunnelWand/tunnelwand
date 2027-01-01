<script lang="ts">
  import { friendlyError } from '$lib/utils/errors';
  import { latestOnly } from '$lib/utils/latest';
  import { onMount, untrack } from 'svelte';
  import {
    Wifi, WifiOff, House, SlidersHorizontal, Play, Folder, Lock, KeyRound, X, Smartphone,
    Wrench, Database, Clock, Heart, List, Check, Copy, CircleAlert,
  } from 'lucide-svelte';
  import { page } from '$app/stores';
  import PageShell from '$lib/components/PageShell.svelte';
  import Dialog from '$lib/components/SettingsActivityDialog.svelte';
  import {
    getSettings, saveSettings, addVideoFolder, removeVideoFolder,
    checkPortAvailable, findAvailablePort, type Settings,
    hasDesktopPassword, getDesktopProfileName, setDesktopPassword, removeDesktopPassword,
    startServer, stopServer, getServerStatus, type ServerStatus,
    resetAppData, listTools, type ToolStatus,
  } from '$lib/api/tauri';
  import { clearFavorites } from '$lib/api/tauri';
  import { clearAuditLog } from '$lib/api/tauri';
  import { clearHistory } from '$lib/api/tauri';
  import { revokeAllDevices } from '$lib/api/tauri';
  import PinInput from '$lib/components/PinInput.svelte';
  import { toast } from '$lib/stores/toast';

  const PIN_LENGTH = 6;
  const isValidPin = (v: string) => new RegExp(`^\\d{${PIN_LENGTH}}$`).test(v);

  let loading = $state(true);
  let saving = $state(false);
  let saveError = $state('');
  let loadError = $state(false);

  // ── Groups ───────────────────────────────────────────────────
  const GROUPS = [
    { heading: 'This computer', items: [
      { id: 'sharing', label: 'Sharing', icon: Wifi },
      { id: 'folders', label: 'Folders', icon: Folder },
      { id: 'tools', label: 'Tools', icon: Wrench },
    ] },
    { heading: 'Safety', items: [
      { id: 'pin', label: 'PIN', icon: Lock },
      { id: 'phones', label: 'Phones signing in', icon: Smartphone },
    ] },
    { heading: 'You', items: [{ id: 'data', label: 'Your data', icon: Database }] },
  ];
  const IDS = GROUPS.flatMap((g) => g.items.map((i) => i.id));
  let group = $derived(IDS.includes($page.url.hash.slice(1)) ? $page.url.hash.slice(1) : 'sharing');

  let settings = $state<Settings>({
    server_name: 'TunnelWand Server',
    server_port: 3030,
    video_folders: [],
    auto_start_server: true,
    access_token_expiry_hours: 24,
    totp_enabled: false,
    dark_mode: true,
  });

  // Port status
  let portStatus = $state<'idle' | 'checking' | 'available' | 'unavailable'>('idle');
  let portMessage = $state('');

  // Add folder state
  let newFolder = $state('');
  let addingFolder = $state(false);
  let addFolderError = $state('');

  // Server state
  let serverStatus = $state<ServerStatus | null>(null);
  let serverLoading = $state(false);

  async function load() {
    loading = true;
    loadError = false;
    try {
      settings = await getSettings();
      serverStatus = await getServerStatus();
      // A running server holds its own port, so only check it while sharing is off.
      if (!serverStatus.running) await checkPort(settings.server_port);
    } catch {
      loadError = true;
    } finally {
      loading = false;
    }
  }

  onMount(load);

  async function handleToggleServer() {
    serverLoading = true;
    try {
      if (serverStatus?.running) {
        await stopServer();
      } else {
        await startServer();
      }
      serverStatus = await getServerStatus();
      portStatus = 'idle';
      toast.show(serverStatus.running ? 'Sharing is on' : 'Sharing is off');
    } catch (e) {
      saveError = friendlyError(e);
    } finally {
      serverLoading = false;
    }
  }

  async function save(updates: Partial<Settings>, done = 'Saved') {
    saving = true;
    saveError = '';
    try {
      const next = { ...settings, ...updates };
      await saveSettings(next);
      settings = next;
      toast.show(done);
      return true;
    } catch (e) {
      saveError = friendlyError(e);
      return false;
    } finally {
      saving = false;
    }
  }

  const startCheck = latestOnly();

  async function checkPort(port: number) {
    const isLatest = startCheck();
    portStatus = 'checking';
    portMessage = '';
    try {
      const result = await checkPortAvailable(port);
      if (!isLatest()) return;
      portStatus = result.available ? 'available' : 'unavailable';
      portMessage = result.message;
    } catch {
      if (!isLatest()) return;
      portStatus = 'unavailable';
      portMessage = "Couldn't check the port";
    }
  }

  // ── Port dialog ──────────────────────────────────────────────
  let portOpen = $state(false);
  let portDraft = $state('');
  let portError = $state('');
  const draftPort = $derived(/^\d+$/.test(portDraft.trim()) ? Number(portDraft) : 0);
  const draftValid = $derived(draftPort >= 1 && draftPort <= 65535);
  const ownPort = $derived(!!serverStatus?.running && draftPort === serverStatus.port);

  function openPort() {
    portDraft = String(settings.server_port);
    portError = '';
    portOpen = true;
    if (!ownPort) void checkPort(settings.server_port);
  }

  /** The dialog and the Port row share a status, so put it back to the saved port. */
  function closePort() {
    portOpen = false;
    startCheck();
    portStatus = 'idle';
    portMessage = '';
    if (!serverStatus?.running) void checkPort(settings.server_port);
  }

  function handlePortInput() {
    startCheck();
    portError = '';
    portStatus = 'idle';
    portMessage = '';
  }

  function handlePortChange() {
    if (draftValid && !ownPort) void checkPort(draftPort);
  }

  async function savePort() {
    if (!draftValid) { portError = 'Use a number from 1 to 65535.'; return; }
    if (await save({ server_port: draftPort }, 'Port saved')) {
      closePort();
    } else {
      portError = saveError;
    }
  }

  async function handleServerNameChange(e: Event) {
    const value = (e.target as HTMLInputElement).value.trim();
    if (value) await save({ server_name: value }, 'Name saved');
    else (e.target as HTMLInputElement).value = settings.server_name;
  }

  async function handleAccessTokenExpiryChange(e: Event) {
    const input = e.target as HTMLInputElement;
    const hours = parseInt(input.value);
    if (hours >= 1 && hours <= 720) await save({ access_token_expiry_hours: hours });
    else {
      input.value = String(settings.access_token_expiry_hours);
      toast.show('Use a number from 1 to 720', 'error');
    }
  }

  async function randomizePort() {
    portError = '';
    try {
      const port = await findAvailablePort(3000, 9000);
      if (port) {
        portDraft = String(port);
        await checkPort(port);
      } else {
        portError = 'No free port found.';
      }
    } catch {
      portError = "Couldn't look for a free port.";
    }
  }

  async function handleAddFolder() {
    const folder = newFolder.trim();
    if (!folder) return;
    addingFolder = true;
    addFolderError = '';
    try {
      const updated = await addVideoFolder(folder);
      settings = { ...settings, video_folders: updated };
      newFolder = '';
      toast.show('Folder added');
    } catch (e) {
      const raw = String(e);
      addFolderError = raw.startsWith('Already covered') ? raw : friendlyError(e);
    } finally {
      addingFolder = false;
    }
  }

  async function handleRemoveFolder(folder: string) {
    try {
      const updated = await removeVideoFolder(folder);
      settings = { ...settings, video_folders: updated };
      toast.show('Folder removed');
    } catch (e) {
      addFolderError = friendlyError(e);
    }
  }

  // ── Desktop Password ─────────────────────────────────────────
  let passwordSet = $state(false);
  let profileName = $state('');
  let newPassword = $state('');
  let confirmPassword = $state('');
  let passwordError = $state('');
  let passwordSuccess = $state('');
  let passwordRecoveryKey = $state('');
  let passwordRecoveryCopied = $state(false);
  let savingPassword = $state(false);
  let currentPin = $state('');
  let changingPin = $state(false);

  let removingPin = $state(false);

  /** Drops typed PINs and messages, not the recovery key. */
  function resetPinForm() {
    changingPin = false;
    removingPin = false;
    currentPin = '';
    newPassword = '';
    confirmPassword = '';
    passwordError = '';
    passwordSuccess = '';
  }

  // A half-typed PIN must not wait on another group.
  $effect(() => {
    group;
    untrack(() => resetPinForm());
  });

  onMount(async () => {
    passwordSet = await hasDesktopPassword().catch(() => false);
    profileName = (await getDesktopProfileName().catch(() => null)) ?? '';
  });

  async function handleSetPassword() {
    passwordError = '';
    passwordSuccess = '';
    passwordRecoveryKey = '';
    passwordRecoveryCopied = false;
    if (passwordSet && !isValidPin(currentPin)) { passwordError = 'Enter your current PIN.'; return; }
    if (!isValidPin(newPassword)) { passwordError = 'PIN must be exactly 6 digits.'; return; }
    if (newPassword !== confirmPassword) { passwordError = 'PINs do not match.'; return; }
    savingPassword = true;
    try {
      const result = await setDesktopPassword(newPassword, profileName.trim(), currentPin);
      passwordSet = true;
      changingPin = false;
      currentPin = '';
      newPassword = '';
      confirmPassword = '';
      passwordRecoveryKey = result.recovery_key;
      passwordSuccess = 'PIN saved. Write down the recovery key before you leave this screen.';
      toast.show('PIN saved');
    } catch (e) {
      passwordError = friendlyError(e);
    } finally {
      savingPassword = false;
    }
  }

  async function handleRemovePassword() {
    passwordError = '';
    passwordSuccess = '';
    if (!isValidPin(currentPin)) { passwordError = 'Enter your current PIN to remove it.'; return; }
    savingPassword = true;
    try {
      await removeDesktopPassword(currentPin);
      passwordSet = false;
      changingPin = false;
      currentPin = '';
      profileName = '';
      passwordRecoveryKey = '';
      passwordRecoveryCopied = false;
      removingPin = false;
      toast.show('PIN turned off');
    } catch (e) {
      passwordError = friendlyError(e);
    } finally {
      savingPassword = false;
    }
  }

  function handleLockApp() {
    sessionStorage.removeItem('tw_authed');
    window.location.replace('/');
  }

  async function copyPasswordRecoveryKey() {
    try {
      await navigator.clipboard.writeText(passwordRecoveryKey);
      passwordRecoveryCopied = true;
    } catch {
      passwordRecoveryCopied = false;
    }
  }

  // ── Clear Data ───────────────────────────────────────────────
  let clearingItem = $state<string | null>(null);
  // Which row is asking "are you sure?", or 'reset' for everything.
  let confirmClearKey = $state<string | null>(null);

  const CLEAR_ACTIONS = [
    {
      key: 'history', icon: Clock, label: 'Watch history',
      description: "What you've played, and how far you got",
      button: 'Clear', title: 'Clear watch history?', body: "This can't be undone.",
      confirm: 'Clear history', done: 'Watch history cleared', failed: "Couldn't clear watch history",
      fn: () => clearHistory(),
    },
    {
      key: 'favorites', icon: Heart, label: 'Favorites',
      description: 'Videos you saved',
      button: 'Clear', title: 'Clear favorites?', body: "This can't be undone.",
      confirm: 'Clear favorites', done: 'Favorites cleared', failed: "Couldn't clear favorites",
      fn: () => clearFavorites(),
    },
    {
      key: 'auditlog', icon: List, label: 'Activity',
      description: 'The list under What happened',
      button: 'Clear', title: 'Clear activity?', body: "This can't be undone.",
      confirm: 'Clear activity', done: 'Activity cleared', failed: "Couldn't clear activity",
      fn: () => clearAuditLog(),
    },
    {
      key: 'devices', icon: Smartphone, label: 'Phones',
      description: "They'll need to be added again",
      button: 'Remove all', title: 'Remove all phones?',
      body: "Every phone loses access and has to be added again.",
      confirm: 'Remove all phones', done: 'All phones removed', failed: "Couldn't remove the phones",
      fn: () => revokeAllDevices(),
      dangerous: true,
    },
  ] as const;

  const asking = $derived(CLEAR_ACTIONS.find((a) => a.key === confirmClearKey));

  async function handleClearItem(action: (typeof CLEAR_ACTIONS)[number]) {
    clearingItem = action.key;
    saveError = '';
    try {
      await action.fn();
      toast.show(action.done);
    } catch (e) {
      saveError = friendlyError(e);
      toast.show(action.failed, 'error');
    } finally {
      clearingItem = null;
      confirmClearKey = null;
    }
  }

  // ── External Tools ──────────────────────────────────────────
  let tools = $state<ToolStatus[]>([]);
  let toolsLoading = $state(true);
  let toolsError = $state('');

  onMount(async () => {
    try {
      tools = await listTools();
    } catch (e) {
      toolsError = friendlyError(e);
    } finally {
      toolsLoading = false;
    }
  });

  async function handleResetAll() {
    clearingItem = 'reset';
    saveError = '';
    try {
      await resetAppData();
      toast.show('Everything was cleared');
    } catch (e) {
      saveError = friendlyError(e);
      toast.show("Couldn't clear everything", 'error');
    } finally {
      clearingItem = null;
      confirmClearKey = null;
    }
  }
</script>

{#snippet toggle(on: boolean)}
  <span class="relative block h-8 w-13 rounded-full transition-colors {on ? 'bg-accent' : 'bg-border'}">
    <span class="absolute top-[3px] h-[26px] w-[26px] rounded-full bg-bg-raised transition-all {on ? 'left-[23px]' : 'left-[3px]'}"></span>
  </span>
{/snippet}

{#snippet problem(text: string)}
  <p class="flex items-start gap-2 break-words text-sm text-error" role="alert">
    <CircleAlert size={18} strokeWidth={1.75} class="mt-px shrink-0" />
    <span class="min-w-0">{text}</span>
  </p>
{/snippet}

<PageShell title="Settings">
  <div class="flex items-start gap-5">
    <nav aria-label="Settings groups" class="flex w-52 shrink-0 flex-col gap-1 rounded-xl bg-bg-surface p-3 min-[1100px]:w-64">
      {#each GROUPS as g, n (g.heading)}
        <p class="px-3.5 pb-1 text-sm text-text-secondary {n ? 'pt-3' : 'pt-1'}">{g.heading}</p>
        {#each g.items as item (item.id)}
          {@const Icon = item.icon}
          <a
            href="#{item.id}"
            data-sveltekit-replacestate
            data-sveltekit-noscroll
            data-testid="settings-group-{item.id}"
            aria-current={group === item.id ? 'page' : undefined}
            class="flex min-h-11 items-center gap-3.5 rounded-md px-3.5 text-base text-text-primary no-underline {group === item.id ? 'bg-bg-raised font-medium' : 'hover:bg-bg-hover'}"
          >
            <Icon size={18} strokeWidth={1.75} class="shrink-0" />{item.label}
          </a>
        {/each}
      {/each}
    </nav>

    <div class="flex min-w-0 flex-1 flex-col gap-4">
      {#if saveError}{@render problem(saveError)}{/if}

      {#if loading}
        <div class="h-64 rounded-xl bg-bg-surface" aria-hidden="true"></div>
      {:else if loadError}
        <div class="card flex flex-wrap items-center justify-between gap-4" role="alert">
          <p class="text-sm text-error">Couldn't load your settings.</p>
          <button class="btn" onclick={load}>Try again</button>
        </div>
      {:else if group === 'sharing'}
        <section data-testid="settings-section-server" class="rows" aria-label="Sharing">
          <div class="row">
            {#if serverStatus?.running}<Wifi size={20} strokeWidth={1.75} class="shrink-0" />{:else}<WifiOff size={20} strokeWidth={1.75} class="shrink-0" />{/if}
            <div class="min-w-0 flex-1">
              <p class="text-base font-medium">{serverStatus?.running ? 'Sharing is on' : 'Sharing is off'}</p>
              <p class="break-words text-sm text-text-secondary">{serverStatus?.running ? `${serverStatus.ip}:${serverStatus.port}` : "Phones can't connect"}</p>
            </div>
            <button data-testid="settings-server-toggle-btn" class={serverStatus?.running ? 'btn' : 'btn-primary'} onclick={handleToggleServer} disabled={serverLoading}>
              {serverStatus?.running ? 'Turn off' : 'Turn on'}
            </button>
          </div>

          <div class="row flex-wrap">
            <House size={20} strokeWidth={1.75} class="shrink-0" />
            <div class="min-w-36 flex-1">
              <label for="server-name" class="block text-base font-medium">This computer's name</label>
              <p class="text-sm text-text-secondary">What your phones see</p>
            </div>
            <input id="server-name" data-testid="settings-server-name-input" value={settings.server_name} onchange={handleServerNameChange} class="field max-w-64" />
          </div>

          <div class="row">
            <SlidersHorizontal size={20} strokeWidth={1.75} class="shrink-0" />
            <div class="min-w-0 flex-1">
              <p class="text-base font-medium">Port</p>
              {#if !serverStatus?.running && portStatus === 'unavailable'}
                <p class="break-words text-sm text-error">{portMessage}</p>
              {:else}
                <p class="text-sm text-text-secondary">Leave this alone unless another app needs {settings.server_port}</p>
              {/if}
            </div>
            <button data-testid="settings-server-port-btn" class="btn" aria-label="Change the port, now {settings.server_port}" onclick={openPort}>{settings.server_port}</button>
          </div>

          <div class="row">
            <Play size={20} strokeWidth={1.75} class="shrink-0" />
            <div class="min-w-0 flex-1">
              <p class="text-base font-medium">Start when TunnelWand opens</p>
              <p class="text-sm text-text-secondary">So it's ready without you</p>
            </div>
            <button
              data-testid="settings-autostart-toggle"
              aria-pressed={settings.auto_start_server}
              aria-label="Start sharing when TunnelWand opens"
              disabled={saving}
              onclick={() => save({ auto_start_server: !settings.auto_start_server })}
              class="shrink-0 cursor-pointer rounded-full border-0 bg-transparent"
            >{@render toggle(settings.auto_start_server)}</button>
          </div>
        </section>
      {:else if group === 'folders'}
        <section class="rows" aria-label="Folders">
          {#each settings.video_folders as folder (folder)}
            <div data-testid="settings-video-folder-item" class="row">
              <Folder size={20} strokeWidth={1.75} class="shrink-0" />
              <span class="min-w-0 flex-1 truncate text-sm" title={folder}>{folder}</span>
              <button data-testid="settings-remove-folder-btn" class="btn" onclick={() => handleRemoveFolder(folder)} aria-label="Remove folder {folder}">Remove</button>
            </div>
          {:else}
            <div class="row"><p class="text-sm text-text-secondary">No video folders yet.</p></div>
          {/each}
          <div class="row">
            <input
              data-testid="settings-add-folder-input"
              bind:value={newFolder}
              aria-label="Folder path"
              placeholder="/home/user/Videos"
              onkeydown={(e) => e.key === 'Enter' && handleAddFolder()}
              class="field min-w-0 flex-1"
            />
            <button data-testid="settings-add-folder-btn" class="btn-primary" onclick={handleAddFolder} disabled={addingFolder || !newFolder.trim()}>Add</button>
          </div>
        </section>
        {#if addFolderError}{@render problem(addFolderError)}{/if}
      {:else if group === 'tools'}
        <section data-testid="settings-section-external-tools" class="rows" aria-label="Tools">
          {#if toolsLoading}
            <div class="row"><p class="text-sm text-text-secondary">Checking what's installed</p></div>
          {:else if toolsError}
            <div class="row">{@render problem(toolsError)}</div>
          {:else}
            {#each tools as tool (tool.name)}
              <div data-testid="settings-tool-{tool.name}-row" class="row">
                <Wrench size={20} strokeWidth={1.75} class="shrink-0" />
                <div class="min-w-0 flex-1">
                  <p class="text-base font-medium">{tool.name}</p>
                  {#if tool.found}
                    <p class="truncate text-sm text-text-secondary" title={tool.path ?? ''}>{tool.version ?? tool.path}</p>
                  {:else if tool.install_hint}
                    <p class="break-words text-sm text-text-secondary">{tool.install_hint}</p>
                  {/if}
                </div>
                <span class="shrink-0 text-sm {tool.found ? 'text-text-secondary' : 'text-warning'}">{tool.found ? 'Installed' : 'Not installed'}</span>
              </div>
            {:else}
              <div class="row"><p class="text-sm text-text-secondary">No extra tools to show.</p></div>
            {/each}
          {/if}
        </section>
        <p class="text-sm text-text-secondary">Used for thumbnails, clips and document previews. Without them those parts do less.</p>
      {:else if group === 'pin'}
        <div data-testid="settings-section-security" class="flex flex-col gap-4">
          {#if passwordSuccess}<p class="text-sm text-text-primary" role="status">{passwordSuccess}</p>{/if}
          {#if passwordRecoveryKey}
            <div class="card flex flex-col gap-3">
              <h2 class="text-base font-medium">Recovery key</h2>
              <p class="text-sm text-text-secondary">It's shown only now. You need it if you forget the PIN.</p>
              <p class="rounded-md bg-bg-raised p-3 font-mono text-sm break-all select-all">{passwordRecoveryKey}</p>
              <div class="flex flex-wrap gap-3">
                <button data-testid="settings-copy-recovery-key-btn" type="button" class="btn" onclick={copyPasswordRecoveryKey}>
                  {#if passwordRecoveryCopied}<Check size={18} strokeWidth={1.75} /> Copied{:else}<Copy size={18} strokeWidth={1.75} /> Copy key{/if}
                </button>
                <button type="button" class="btn-quiet" onclick={() => { passwordRecoveryKey = ''; passwordSuccess = ''; }}>I've saved it</button>
              </div>
            </div>
          {/if}

          {#if passwordSet && !changingPin}
            <section class="rows" aria-label="PIN">
              <div class="row">
                <Lock size={20} strokeWidth={1.75} class="shrink-0" />
                <div class="min-w-0 flex-1">
                  <p class="text-base font-medium">PIN is on</p>
                  <p class="text-sm text-text-secondary">Asked each time TunnelWand opens</p>
                </div>
                <button data-testid="settings-change-pin-btn" class="btn" onclick={() => { resetPinForm(); changingPin = true; }}>Change</button>
              </div>
              <div class="row">
                <KeyRound size={20} strokeWidth={1.75} class="shrink-0" />
                <div class="min-w-0 flex-1">
                  <p class="text-base font-medium">Lock it now</p>
                  <p class="text-sm text-text-secondary">Your phones keep playing</p>
                </div>
                <button data-testid="settings-lock-app-btn" class="btn" onclick={handleLockApp}>Lock</button>
              </div>
              <div class="row">
                <X size={20} strokeWidth={1.75} class="shrink-0" />
                <div class="min-w-0 flex-1">
                  <p class="text-base font-medium">Turn off the PIN</p>
                  <p class="text-sm text-text-secondary">Anyone can open TunnelWand</p>
                </div>
                <button data-testid="settings-remove-pin-btn" class="btn-danger" onclick={() => { resetPinForm(); removingPin = true; }}>Turn off</button>
              </div>
            </section>
          {:else}
            <section class="card flex flex-col gap-5" aria-label={passwordSet ? 'Change the PIN' : 'Set a PIN'}>
              <div>
                <h2 class="text-lg font-medium">{passwordSet ? 'Change the PIN' : 'Set a PIN'}</h2>
                <p class="text-sm text-text-secondary">You'll be asked for it each time TunnelWand opens. Your phones don't need it.</p>
              </div>
              {#if passwordSet}
                <div class="flex w-fit flex-col gap-2">
                  <span class="text-sm text-text-secondary">Current PIN</span>
                  <PinInput bind:value={currentPin} testid="settings-current-pin" disabled={savingPassword} />
                </div>
              {/if}
              <label class="flex max-w-md flex-col gap-2">
                <span class="text-sm text-text-secondary">Your name, shown above the PIN. Optional</span>
                <input data-testid="settings-profile-name-input" bind:value={profileName} type="text" maxlength="40" class="field" />
              </label>
              <div class="flex w-fit flex-col gap-2">
                <span class="text-sm text-text-secondary">Choose 6 digits</span>
                <PinInput bind:value={newPassword} testid="settings-new-pin" disabled={savingPassword} />
              </div>
              <div class="flex w-fit flex-col gap-2">
                <span class="text-sm text-text-secondary">Same 6 again</span>
                <PinInput bind:value={confirmPassword} testid="settings-confirm-pin" disabled={savingPassword} />
              </div>
              {#if passwordError}{@render problem(passwordError)}{/if}
              <div class="flex flex-wrap gap-3">
                <button data-testid="settings-set-pin-btn" class="btn-primary" onclick={handleSetPassword} disabled={savingPassword}>
                  {passwordSet ? 'Save PIN' : 'Set PIN'}
                </button>
                {#if passwordSet}<button class="btn-quiet" onclick={resetPinForm} disabled={savingPassword}>Cancel</button>{/if}
              </div>
            </section>
          {/if}
        </div>
      {:else if group === 'phones'}
        <section class="rows" aria-label="Phones signing in">
          <div class="row flex-wrap">
            <Clock size={20} strokeWidth={1.75} class="shrink-0" />
            <div class="min-w-48 flex-1">
              <label for="key-hours" class="block text-base font-medium">Renew each phone's access key every</label>
              <p class="text-sm text-text-secondary">It happens by itself. Phones stay added until you remove them. 1 to 720 hours</p>
            </div>
            <span class="flex items-center gap-3 text-base">
              <input
                id="key-hours"
                data-testid="settings-token-expiry-input"
                type="number"
                value={settings.access_token_expiry_hours}
                onchange={handleAccessTokenExpiryChange}
                min="1"
                max="720"
                class="field !w-20 text-center [appearance:textfield] [&::-webkit-inner-spin-button]:appearance-none [&::-webkit-outer-spin-button]:appearance-none"
              />
              hours
            </span>
          </div>
        </section>
      {:else}
        <section data-testid="settings-section-clear-data" class="rows" aria-label="Your data">
          {#each CLEAR_ACTIONS as action (action.key)}
            {@const Icon = action.icon}
            <div data-testid="settings-clear-{action.key}-row" class="row">
              <Icon size={20} strokeWidth={1.75} class="shrink-0" />
              <div class="min-w-0 flex-1">
                <p class="text-base font-medium">{action.label}</p>
                <p class="text-sm text-text-secondary">{action.description}</p>
              </div>
              <button
                data-testid="settings-clear-{action.key}-btn"
                class={'dangerous' in action ? 'btn-danger' : 'btn'}
                aria-label="{action.button} {action.label.toLowerCase()}"
                onclick={() => (confirmClearKey = action.key)}
                disabled={clearingItem !== null}
              >{action.button}</button>
            </div>
          {/each}
          <div class="row">
            <Database size={20} strokeWidth={1.75} class="shrink-0" />
            <div class="min-w-0 flex-1">
              <p class="text-base font-medium">Everything above, and more</p>
              <p class="text-sm text-text-secondary">Messages, clips, downloads and playlists too</p>
            </div>
            <button data-testid="settings-reset-all-btn" class="btn-danger" onclick={() => (confirmClearKey = 'reset')} disabled={clearingItem !== null}>Reset all</button>
          </div>
        </section>
        <p class="text-sm text-text-secondary">Your video files, library and settings stay.</p>
        <p data-testid="settings-section-activity" class="flex flex-wrap gap-4 text-sm">
          <a href="/auditlog" data-testid="settings-link-auditlog" class="text-text-primary underline">See what happened</a>
          <a href="/notifications" data-testid="settings-link-notifications" class="text-text-primary underline">See notifications</a>
        </p>
      {/if}
    </div>
  </div>
</PageShell>

{#if portOpen}
  <Dialog title="Change the port" busy={saving} onclose={closePort}>
    <p class="mt-3 text-sm text-text-secondary">Your phones may need to connect again.</p>
    <label for="port" class="mt-5 mb-2 block text-sm text-text-secondary">Port</label>
    <div class="flex gap-2.5">
      <input
        id="port"
        data-autofocus
        data-testid="settings-server-port-input"
        inputmode="numeric"
        bind:value={portDraft}
        oninput={handlePortInput}
        onchange={handlePortChange}
        onkeydown={(e) => e.key === 'Enter' && savePort()}
        class="field min-w-0 flex-1"
      />
      <button data-testid="settings-randomize-port-btn" class="btn" onclick={randomizePort}>Find a free one</button>
    </div>
    <div class="mt-3 min-h-5 text-sm" aria-live="polite">
      {#if portError}
        {@render problem(portError)}
      {:else if ownPort}
        <p class="text-text-secondary">TunnelWand is using this port now.</p>
      {:else if portStatus === 'checking'}
        <p class="text-text-secondary">Checking</p>
      {:else if portStatus === 'available'}
        <p class="flex items-center gap-2"><Check size={18} strokeWidth={1.75} />Free to use</p>
      {:else if portStatus === 'unavailable'}
        {@render problem(portMessage)}
      {/if}
    </div>
    <div class="mt-6 flex flex-wrap gap-3">
      <button data-testid="settings-save-port-btn" class="btn-primary" onclick={savePort} disabled={saving || !draftValid}>Save</button>
      <button class="btn-quiet" onclick={closePort} disabled={saving}>Cancel</button>
    </div>
  </Dialog>
{/if}

{#if removingPin}
  <Dialog title="Turn off the PIN?" busy={savingPassword} onclose={resetPinForm}>
    <p class="mt-3 text-sm text-text-secondary">Anyone who uses this computer can then open TunnelWand. Enter your current PIN to turn it off.</p>
    <div class="mt-5 flex flex-col gap-3">
      <PinInput bind:value={currentPin} testid="settings-current-pin" disabled={savingPassword} autofocus />
      {#if passwordError}{@render problem(passwordError)}{/if}
    </div>
    <div class="mt-6 flex flex-wrap gap-3">
      <button data-testid="settings-confirm-remove-pin-btn" class="btn-danger" onclick={handleRemovePassword} disabled={savingPassword}>Turn off PIN</button>
      <button class="btn" onclick={resetPinForm} disabled={savingPassword}>Keep it</button>
    </div>
  </Dialog>
{/if}

{#if asking}
  <Dialog title={asking.title} busy={clearingItem !== null} onclose={() => (confirmClearKey = null)}>
    <p class="mt-3 text-sm text-text-secondary">{asking.body}</p>
    <div class="mt-6 flex flex-wrap gap-3">
      <button data-testid="settings-confirm-clear-{asking.key}-btn" class="btn-danger" onclick={() => handleClearItem(asking)} disabled={clearingItem !== null}>{asking.confirm}</button>
      <button data-testid="settings-cancel-clear-{asking.key}-btn" data-autofocus class="btn" onclick={() => (confirmClearKey = null)} disabled={clearingItem !== null}>Keep it</button>
    </div>
  </Dialog>
{/if}

{#if confirmClearKey === 'reset'}
  <Dialog title="Clear everything?" busy={clearingItem !== null} onclose={() => (confirmClearKey = null)}>
    <p class="mt-3 text-sm text-text-secondary">History, favorites, activity, messages, clips, downloads and playlists go, and every phone has to be added again. This can't be undone.</p>
    <div class="mt-6 flex flex-wrap gap-3">
      <button data-testid="settings-confirm-reset-all-btn" class="btn-danger" onclick={handleResetAll} disabled={clearingItem !== null}>Reset all</button>
      <button data-testid="settings-cancel-reset-all-btn" data-autofocus class="btn" onclick={() => (confirmClearKey = null)} disabled={clearingItem !== null}>Keep it</button>
    </div>
  </Dialog>
{/if}
