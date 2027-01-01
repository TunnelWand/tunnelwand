<script lang="ts">
  import { ArrowUpRight, CircleAlert, KeyRound, Smartphone } from 'lucide-svelte';
  import { onDestroy, onMount, tick } from 'svelte';
  import {
    getDesktopProfileName,
    getMobileRecoveryChallengeStatus,
    getUnreadableSettingsPath,
    hasDesktopPassword,
    resetDesktopPasswordWithRecoveryKey,
    resetDesktopPasswordWithMobileApproval,
    resetLocalAppProfile,
    setDesktopPassword,
    startMobileRecoveryChallenge,
    type MobileRecoveryChallengeStatus,
    verifyDesktopPassword
  } from '$lib/api/tauri';
  import PinInput from '$lib/components/PinInput.svelte';
  import Logo from '$lib/components/Logo.svelte';
  import { getServerStatus } from '$lib/api/server';
  import { logoutAccount } from '$lib/api/account';
  import { friendlyError } from '$lib/utils/errors';

  const WRONG_PIN = 'That PIN didn’t match.';
  const PIN_LENGTH = 6;
  const isValidPin = (v: string) => new RegExp(`^\\d{${PIN_LENGTH}}$`).test(v);

  // Props passed from layout
  let { onAuthenticated }: { onAuthenticated: () => void } = $props();

  // This screen only ever gates *local* access to this desktop install — a
  // PIN unlock for returning users, or first-run PIN creation. Linking a
  // cloud TunnelWand account is a separate, later step handled from Profile
  // (see profile/+page.svelte) once the user is already inside the app.
  let ready = $state(false);
  let pin = $state('');
  let loading = $state(false);
  let error = $state('');
  let successMessage = $state('');
  // Set when settings.json could not be read: there is no PIN to check against.
  let unreadablePath = $state<string | null>(null);
  let view = $state<'login' | 'create' | 'recover' | 'reset-profile' | 'recovery-key-created' | 'unreadable'>('login');
  let showGuestDialog = $state(false);
  // Which way back in is on screen while recovering.
  let method = $state<'choose' | 'phone' | 'key'>('choose');
  let copyFailed = $state(false);
  let afterReset = $state(false);
  let sharing = $state<boolean | null>(null);
  let localPasswordSet = $state(false);
  let profileName = $state('');
  let setupName = $state('');
  let newPin = $state('');
  let confirmPin = $state('');
  let generatedRecoveryKey = $state('');
  let copiedRecoveryKey = $state(false);
  let recoveryKey = $state('');
  let resetPassword = $state('');
  let resetConfirmPassword = $state('');
  let resetPhrase = $state('');
  let recoveryLoading = $state(false);
  let mobileChallenge = $state<MobileRecoveryChallengeStatus | null>(null);
  let mobileResetPassword = $state('');
  let mobileResetConfirmPassword = $state('');
  let mobileApprovalPolling: ReturnType<typeof setInterval> | null = null;

  onMount(async () => {
    getServerStatus().then((s) => (sharing = s.running)).catch(() => (sharing = null));
    const passwordSet = await hasDesktopPassword().catch(() => true);
    localPasswordSet = passwordSet;
    unreadablePath = await getUnreadableSettingsPath().catch(() => null);
    if (unreadablePath) {
      view = 'unreadable';
    } else if (passwordSet) {
      profileName = (await getDesktopProfileName().catch(() => null)) ?? '';
      view = 'login';
    } else {
      view = 'create';
    }
    ready = true;
  });

  onDestroy(() => {
    stopMobileApprovalPolling();
  });

  async function handleLogin() {
    if (!isValidPin(pin)) {
      error = 'Enter your 6-digit PIN.';
      return;
    }
    loading = true;
    error = '';
    successMessage = '';
    try {
      const ok = await verifyDesktopPassword(pin);
      if (!ok) {
        error = WRONG_PIN;
        pin = '';
        return;
      }
      sessionStorage.setItem('tw_authed', 'local');
      onAuthenticated();
    } catch (e) {
      error = friendlyError(e);
    } finally {
      loading = false;
      // The boxes lose focus while disabled; put it back after a wrong PIN.
      if (error === WRONG_PIN) {
        await tick();
        document.querySelector<HTMLInputElement>('[data-testid="login-pin-0"]')?.focus();
      }
    }
  }

  function handleGuest() {
    showGuestDialog = true;
  }

  function confirmGuest() {
    sessionStorage.setItem('tw_authed', 'guest');
    onAuthenticated();
  }

  async function handleCreate() {
    error = '';
    successMessage = '';
    if (!isValidPin(newPin)) { error = 'PIN must be exactly 6 digits.'; return; }
    if (newPin !== confirmPin) { error = 'PINs do not match.'; return; }
    loading = true;
    try {
      const result = await setDesktopPassword(newPin, setupName.trim());
      localPasswordSet = true;
      profileName = setupName.trim();
      showRecoveryKey(result.recovery_key);
    } catch (e) {
      error = friendlyError(e);
    } finally {
      loading = false;
    }
  }

  function handleKeydown(e: KeyboardEvent) {
    if (showGuestDialog) {
      if (e.key === 'Escape') showGuestDialog = false;
      return;
    }
    if (e.key === 'Enter') {
      if (view === 'login') handleLogin();
      else if (view === 'create') handleCreate();
    }
  }

  function openRecovery() {
    error = '';
    successMessage = '';
    recoveryKey = '';
    resetPassword = '';
    resetConfirmPassword = '';
    resetPhrase = '';
    mobileChallenge = null;
    mobileResetPassword = '';
    mobileResetConfirmPassword = '';
    stopMobileApprovalPolling();
    method = 'choose';
    view = 'recover';
  }

  function showMethod(next: 'choose' | 'phone' | 'key') {
    error = '';
    successMessage = '';
    method = next;
    if (next === 'phone' && !mobileChallenge) startMobileApproval();
  }

  function toResetProfile() {
    error = '';
    successMessage = '';
    resetPhrase = '';
    view = 'reset-profile';
  }

  function focusOnMount(node: HTMLElement) {
    node.focus();
  }

  function showRecoveryKey(recoveryKey: string) {
    generatedRecoveryKey = recoveryKey;
    copiedRecoveryKey = false;
    copyFailed = false;
    afterReset = view === 'recover';
    view = 'recovery-key-created';
  }

  async function copyRecoveryKey() {
    try {
      await navigator.clipboard.writeText(generatedRecoveryKey);
      copiedRecoveryKey = true;
      copyFailed = false;
    } catch {
      copiedRecoveryKey = false;
      copyFailed = true;
    }
  }

  function finishRecoveryKey() {
    sessionStorage.setItem('tw_authed', 'local');
    onAuthenticated();
  }

  async function handleRecoveryKeyReset() {
    error = '';
    successMessage = '';
    if (!recoveryKey.trim()) { error = 'Enter your recovery key.'; return; }
    if (!isValidPin(resetPassword)) { error = 'PIN must be exactly 6 digits.'; return; }
    if (resetPassword !== resetConfirmPassword) { error = 'PINs do not match.'; return; }

    recoveryLoading = true;
    try {
      const result = await resetDesktopPasswordWithRecoveryKey(recoveryKey, resetPassword);
      localPasswordSet = true;
      pin = '';
      recoveryKey = '';
      resetPassword = '';
      resetConfirmPassword = '';
      showRecoveryKey(result.recovery_key);
    } catch (e) {
      error = friendlyError(e);
    } finally {
      recoveryLoading = false;
    }
  }

  async function handleResetProfile() {
    error = '';
    successMessage = '';
    if (resetPhrase !== 'RESET') {
      error = 'Type RESET to confirm.';
      return;
    }

    recoveryLoading = true;
    try {
      await resetLocalAppProfile();
      sessionStorage.removeItem('tw_authed');
      await logoutAccount();
      // A full reload: nothing of the previous owner's last screen survives.
      window.location.replace('/');
    } catch (e) {
      error = friendlyError(e);
    } finally {
      recoveryLoading = false;
    }
  }

  function stopMobileApprovalPolling() {
    if (mobileApprovalPolling) {
      clearInterval(mobileApprovalPolling);
      mobileApprovalPolling = null;
    }
  }

  async function refreshMobileChallengeStatus() {
    if (!mobileChallenge || mobileChallenge.approved || mobileChallenge.expired) return;
    try {
      mobileChallenge = await getMobileRecoveryChallengeStatus(mobileChallenge.challenge_id);
      if (mobileChallenge.approved || mobileChallenge.expired) {
        stopMobileApprovalPolling();
      }
    } catch (e) {
      stopMobileApprovalPolling();
      error = friendlyError(e);
    }
  }

  async function startMobileApproval() {
    error = '';
    successMessage = '';
    recoveryLoading = true;
    mobileResetPassword = '';
    mobileResetConfirmPassword = '';
    stopMobileApprovalPolling();
    try {
      mobileChallenge = await startMobileRecoveryChallenge();
      mobileApprovalPolling = setInterval(refreshMobileChallengeStatus, 2_000);
    } catch (e) {
      error = friendlyError(e);
    } finally {
      recoveryLoading = false;
    }
  }

  async function handleMobileApprovalReset() {
    error = '';
    successMessage = '';
    if (!mobileChallenge?.approved) { error = 'Approve this request from your paired phone first.'; return; }
    if (!isValidPin(mobileResetPassword)) { error = 'PIN must be exactly 6 digits.'; return; }
    if (mobileResetPassword !== mobileResetConfirmPassword) { error = 'PINs do not match.'; return; }

    recoveryLoading = true;
    try {
      const result = await resetDesktopPasswordWithMobileApproval(
        mobileChallenge.challenge_id,
        mobileResetPassword,
      );
      localPasswordSet = true;
      pin = '';
      mobileResetPassword = '';
      mobileResetConfirmPassword = '';
      mobileChallenge = null;
      showRecoveryKey(result.recovery_key);
    } catch (e) {
      error = friendlyError(e);
    } finally {
      recoveryLoading = false;
    }
  }

  function formatChallengeExpiry(expiresAt: number): string {
    const remaining = Math.max(0, expiresAt - Math.floor(Date.now() / 1000));
    const minutes = Math.floor(remaining / 60);
    const seconds = remaining % 60;
    return `${minutes} min ${seconds} s`;
  }
</script>

{#snippet errorLine(testid: string)}
  {#if error}
    <p data-testid={testid} role="alert" class="flex items-center gap-2 text-sm text-error">
      <CircleAlert size={18} strokeWidth={1.75} class="shrink-0" />{error}
    </p>
  {/if}
{/snippet}

{#snippet heading(title: string, body?: string)}
  <h1 class="text-2xl font-medium tracking-tight text-balance">{title}</h1>
  {#if body}<p class="mt-5 max-w-[42ch] text-base text-text-secondary">{body}</p>{/if}
{/snippet}

{#snippet pinField(label: string)}
  <span class="mb-2 block text-sm text-text-secondary">{label}</span>
{/snippet}

<div
  class="login relative flex h-screen w-full flex-col overflow-y-auto overflow-x-hidden"
  onkeydown={handleKeydown}
  role="presentation"
>
  <header class="flex shrink-0 items-center justify-between gap-4 px-10 pt-9">
    <span class="flex items-center gap-2.5" role="img" aria-label="TunnelWand">
      <Logo size={26} />
      <span class="text-lg font-medium" aria-hidden="true">tunnelwand</span>
    </span>
    {#if view === 'login' && ready && sharing !== null}
      <span class="flex items-center gap-2 text-sm">
        <span class="dot {sharing ? '' : 'dot-off'}"></span>{sharing ? 'Sharing on' : 'Sharing off'}
      </span>
    {/if}
  </header>

  {#if !ready}
    <!-- Nothing for the first moment. -->
  {:else if view === 'login'}
    <main class="flex flex-1 flex-col items-center justify-center gap-7 px-6 py-10 text-center">
      <h1 class="max-w-full text-2xl font-medium tracking-tight break-words">
        {#if error === WRONG_PIN}
          Not quite. Try again
        {:else if profileName}
          Hello, <span data-testid="unlock-profile-name">{profileName}</span>
        {:else}
          Welcome back
        {/if}
      </h1>
      <div class="pins" class:wrong={error === WRONG_PIN}>
        <span class="sr-only">Enter your 6-digit PIN</span>
        <PinInput bind:value={pin} testid="login-pin" autofocus disabled={loading} onComplete={handleLogin} />
      </div>
      {@render errorLine('login-error')}
      <div class="flex flex-col items-center gap-2">
        <button data-testid="login-btn" class="btn" onclick={handleLogin} disabled={loading}>Unlock</button>
        <button type="button" class="btn-quiet" onclick={openRecovery}>Forgot PIN?</button>
      </div>
    </main>
    <p class="shrink-0 px-6 pb-14 text-center text-base text-text-secondary">
      {sharing ? 'Your phones can keep playing while this is locked.' : ''}
    </p>

  {:else}
    <main class="grid flex-1 grid-cols-[minmax(0,47fr)_minmax(0,56fr)] gap-10 px-10 pt-12 pb-16 min-[1100px]:gap-22 min-[1100px]:pr-16 min-[1100px]:pl-24">
      {#if view === 'recover' && method === 'choose'}
        <div class="flex min-w-0 flex-col items-start pt-20">
          {@render heading('Let’s get you back in', 'Either way, you choose a new PIN. Nothing else changes.')}
          <div class="mt-6">{@render errorLine('recovery-error')}</div>
          <div class="mt-auto flex flex-wrap gap-3 pt-8">
            <button type="button" class="btn-quiet -ml-3" onclick={() => { error = ''; successMessage = ''; view = 'login'; }}>Back</button>
            <button type="button" class="btn-quiet" onclick={toResetProfile}>I have neither</button>
          </div>
        </div>
        <div class="card grid min-w-0 auto-rows-fr gap-4 !p-5">
          <button type="button" class="choice" onclick={() => showMethod('phone')}>
            <span class="flex justify-between"><Smartphone size={28} strokeWidth={1.25} /><ArrowUpRight size={20} strokeWidth={1.75} /></span>
            <span>
              <span class="block text-lg font-medium">Use your phone</span>
              <span class="mt-1 block text-sm text-text-secondary">Only a phone you allowed to approve resets.</span>
            </span>
          </button>
          <button type="button" class="choice" onclick={() => showMethod('key')}>
            <span class="flex justify-between"><KeyRound size={28} strokeWidth={1.25} /><ArrowUpRight size={20} strokeWidth={1.75} /></span>
            <span>
              <span class="block text-lg font-medium">Use your recovery key</span>
              <span class="mt-1 block text-sm text-text-secondary">The long code you saved.</span>
            </span>
          </button>
        </div>

      {:else if view === 'recover' && method === 'phone'}
        {@const approved = mobileChallenge?.approved}
        <div class="flex min-w-0 flex-col items-start pt-20">
          {#if approved}
            {@render heading('Approved', 'Choose a new PIN. The old one stops working.')}
          {:else}
            {@render heading('Approve it on your phone')}
            <ol class="mt-8 w-full max-w-[420px] border-t border-border">
              {#each ['Open TunnelWand on your phone', 'In Settings, tap Desktop recovery approvals', 'If the codes match, tap Approve'] as step, i}
                <li class="flex gap-5 border-b border-border py-4 text-sm last:border-b-0">
                  <span class="text-text-secondary">{i + 1}</span>{step}
                </li>
              {/each}
            </ol>
          {/if}
          <div class="mt-6">{@render errorLine('recovery-error')}</div>
          <div class="mt-auto flex flex-wrap items-center gap-3 pt-8">
            {#if approved}
              <button type="button" class="btn-primary" onclick={handleMobileApprovalReset} disabled={recoveryLoading}>
                {recoveryLoading ? 'Setting PIN…' : 'Set PIN'}
              </button>
            {/if}
            <button type="button" class="btn-quiet {approved ? '' : '-ml-3'}" onclick={() => showMethod('choose')}>Back</button>
            {#if !approved}
              <button type="button" class="btn-quiet" onclick={() => showMethod('key')}>Use a key instead</button>
            {/if}
          </div>
        </div>
        <div class="card flex min-w-0 flex-col items-center justify-center gap-5 text-center">
          {#if !mobileChallenge}
            {#if recoveryLoading}
              <p class="text-sm text-text-secondary">Getting a code…</p>
            {:else}
              <button type="button" class="btn" onclick={startMobileApproval}>Try again</button>
            {/if}
          {:else if approved}
            <p class="flex items-center gap-2 text-sm"><span class="dot"></span>Approved by {mobileChallenge.approved_by_device_name ?? 'your phone'}</p>
            <div>
              {@render pinField('New PIN')}
              <div class="pins"><PinInput bind:value={mobileResetPassword} testid="mobile-new-pin" autofocus disabled={recoveryLoading} /></div>
            </div>
            <div>
              {@render pinField('Same 6 again')}
              <div class="pins"><PinInput bind:value={mobileResetConfirmPassword} testid="mobile-confirm-pin" disabled={recoveryLoading} /></div>
            </div>
          {:else}
            <p class="text-base text-text-secondary">Your phone shows this code</p>
            <p class="text-2xl font-medium tracking-wide">{mobileChallenge.code}</p>
            {#if mobileChallenge.expired}
              <p class="text-sm text-error">This request expired.</p>
              <button type="button" class="btn" onclick={startMobileApproval} disabled={recoveryLoading}>Start a new request</button>
            {:else}
              <p class="flex items-center gap-2 text-base font-medium"><span class="dot"></span>Waiting for your phone</p>
              <p class="text-base text-text-secondary">{formatChallengeExpiry(mobileChallenge.expires_at)} left</p>
            {/if}
          {/if}
        </div>

      {:else if view === 'recover'}
        <div class="flex min-w-0 flex-col items-start pt-20">
          {@render heading('Enter your recovery key', 'It starts with TW. Check your password manager, or wherever you wrote it down.')}
          <div class="mt-6">{@render errorLine('recovery-error')}</div>
          <div class="mt-auto flex flex-wrap items-center gap-3 pt-8">
            <button data-testid="reset-with-recovery-key" class="btn-primary" onclick={handleRecoveryKeyReset} disabled={recoveryLoading}>
              {recoveryLoading ? 'Setting PIN…' : 'Set new PIN'}
            </button>
            <button type="button" class="btn-quiet" onclick={() => showMethod('choose')}>Back</button>
          </div>
        </div>
        <div class="card flex min-w-0 flex-col items-center justify-center gap-6">
          <label class="w-full">
            <span class="mb-2 block text-sm text-text-secondary">Recovery key</span>
            <textarea
              data-testid="recovery-key"
              bind:value={recoveryKey}
              use:focusOnMount
              rows="2"
              spellcheck="false"
              autocomplete="off"
              placeholder="TW-XXXX-XXXX-..."
              class="field resize-none break-all"
              onkeydown={(e) => e.key === 'Enter' && e.preventDefault()}
            ></textarea>
          </label>
          <div>
            {@render pinField('New PIN')}
            <div class="pins"><PinInput bind:value={resetPassword} testid="recovery-new-pin" disabled={recoveryLoading} /></div>
          </div>
          <div>
            {@render pinField('Same 6 again')}
            <div class="pins"><PinInput bind:value={resetConfirmPassword} testid="recovery-confirm-pin" disabled={recoveryLoading} /></div>
          </div>
        </div>

      {:else if view === 'unreadable'}
        <div class="flex min-w-0 flex-col items-start pt-20">
          {@render heading('Your settings can’t be read', 'TunnelWand stays locked, because it can’t tell whether you set a PIN. Your file hasn’t been changed.')}
          <div class="mt-auto pt-8">
            <button data-testid="unreadable-start-over" class="btn-quiet -ml-3" onclick={toResetProfile}>Start over instead</button>
          </div>
        </div>
        <div class="card flex min-w-0 flex-col justify-center gap-4" data-testid="settings-unreadable">
          <p class="text-base">Repair or restore this file, then quit TunnelWand and open it again.</p>
          <p class="text-sm break-all select-all">{unreadablePath}</p>
        </div>

      {:else if view === 'reset-profile'}
        <div class="flex min-w-0 flex-col items-start pt-20">
          {@render heading('Start over', 'This removes your settings, phones, history, favorites and PIN from this computer, and signs you out. You can’t undo it.')}
          <div class="mt-6">{@render errorLine('reset-profile-error')}</div>
          <div class="mt-auto flex flex-wrap items-center gap-3 pt-8">
            <button data-testid="reset-profile-btn" class="btn-danger" onclick={handleResetProfile} disabled={recoveryLoading}>
              {recoveryLoading ? 'Resetting…' : 'Reset this computer'}
            </button>
            <button type="button" class="btn-quiet" onclick={() => { error = ''; successMessage = ''; method = 'choose'; view = unreadablePath ? 'unreadable' : 'recover'; }}>Back</button>
          </div>
        </div>
        <div class="card flex min-w-0 flex-col items-center justify-center">
          <label class="w-full max-w-[420px]" for="reset-profile-confirm">
            <span class="mb-2 block text-sm text-text-secondary">Type RESET to confirm</span>
            <input
              id="reset-profile-confirm"
              data-testid="reset-profile-confirm"
              bind:value={resetPhrase}
              type="text"
              autocomplete="off"
              class="field"
            />
          </label>
        </div>

      {:else if view === 'recovery-key-created'}
        <div class="flex min-w-0 flex-col items-start pt-20">
          {@render heading(
            afterReset ? 'Save your new key' : 'Save your recovery key',
            'You’ll need it if you forget your PIN. It isn’t shown again after you leave this screen.',
          )}
          <div class="mt-auto pt-8">
            <button data-testid="saved-recovery-key" class="btn-primary" onclick={finishRecoveryKey}>I’ve saved it, open TunnelWand</button>
          </div>
        </div>
        <div class="card flex min-w-0 flex-col items-center gap-6 !p-9">
          <h2 class="self-start text-sm text-text-secondary">{afterReset ? 'Your new recovery key' : 'Your recovery key'}</h2>
          <p class="my-auto max-w-[18ch] text-center text-lg font-medium break-words select-all">{generatedRecoveryKey}</p>
          {#if copyFailed}
            <p class="text-sm text-error" role="alert">Couldn’t copy. Select the key and copy it yourself.</p>
          {/if}
          <button data-testid="copy-recovery-key" class="btn w-full" onclick={copyRecoveryKey} aria-live="polite">
            {copiedRecoveryKey ? 'Copied' : 'Copy key'}
          </button>
        </div>

      {:else}
        <!-- First run: no PIN on this computer yet. -->
        <div class="flex min-w-0 flex-col items-start pt-20">
          {@render heading('Set a PIN', 'You’ll be asked for it each time TunnelWand opens. Your phones don’t need it.')}
          <p class="mt-4 max-w-[42ch] text-sm text-text-secondary">Have a TunnelWand account? You can sign in later, under Settings.</p>
          <div class="mt-6 flex flex-col gap-2">
            {#if successMessage}
              <p data-testid="create-success" class="text-sm text-success">{successMessage}</p>
            {/if}
            {@render errorLine('create-error')}
          </div>
          <div class="mt-auto flex flex-wrap items-center gap-3 pt-8">
            <button data-testid="create-account-btn" class="btn-primary" onclick={handleCreate} disabled={loading}>
              {loading ? 'Setting PIN…' : 'Set PIN'}
            </button>
            <button data-testid="skip-guest-btn" class="btn-quiet" onclick={handleGuest}>Skip for now</button>
          </div>
        </div>
        <div class="card flex min-w-0 flex-col items-center justify-center gap-8">
          <label class="w-full max-w-[448px]">
            <span class="mb-2 block text-sm text-text-secondary">Your name, shown above the PIN. Optional</span>
            <input data-testid="create-pin-name" bind:value={setupName} type="text" maxlength="40" class="field" />
          </label>
          <div class="w-full max-w-[448px]">
            {@render pinField('Choose 6 digits')}
            <div class="pins start"><PinInput bind:value={newPin} testid="create-pin" autofocus disabled={loading} /></div>
          </div>
          <div class="w-full max-w-[448px]">
            {@render pinField('Same 6 again')}
            <div class="pins start"><PinInput bind:value={confirmPin} testid="create-pin-confirm" disabled={loading} onComplete={handleCreate} /></div>
          </div>
        </div>
      {/if}
    </main>
  {/if}

  {#if showGuestDialog}
    <div
      data-testid="guest-dialog"
      class="scrim"
      role="presentation"
      onclick={(e) => e.target === e.currentTarget && (showGuestDialog = false)}
    >
      <div class="dialog" role="dialog" aria-modal="true" aria-labelledby="guest-title">
        <h2 id="guest-title" class="text-lg font-medium">Continue without a PIN?</h2>
        <p class="mt-3 text-sm text-text-secondary">
          Everything on this computer works without a PIN or an account. Anyone who opens TunnelWand here can use it.
        </p>
        <div class="mt-6 flex flex-wrap justify-end gap-3">
          <button data-testid="confirm-guest-btn" class="btn" onclick={confirmGuest}>Continue without a PIN</button>
          <button data-testid="setup-account-btn" class="btn-primary" use:focusOnMount onclick={() => { showGuestDialog = false; view = 'create'; }}>Set a PIN</button>
        </div>
      </div>
    </div>
  {/if}
</div>

<style>
  .pins :global(input) {
    width: clamp(40px, 4.4vw, 56px);
    height: clamp(52px, 5.4vw, 68px);
  }
  .pins :global(div) {
    gap: 10px;
  }
  .pins.start :global(div) {
    justify-content: flex-start;
  }
  .pins.wrong :global(input) {
    border-color: var(--color-text-primary);
  }
  .choice {
    display: flex;
    min-width: 0;
    min-height: 180px;
    flex-direction: column;
    justify-content: space-between;
    gap: 16px;
    padding: 28px;
    border: 0;
    border-radius: 18px;
    background: var(--color-bg-raised);
    text-align: left;
    cursor: pointer;
  }
  .choice:hover {
    box-shadow: 0 0 0 1px var(--color-border);
  }
</style>
