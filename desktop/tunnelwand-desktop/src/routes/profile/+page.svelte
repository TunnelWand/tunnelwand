<script lang="ts">
  import { onMount } from 'svelte';
  import { User, LogOut, Monitor, Smartphone, Lock, Link2, CircleAlert } from 'lucide-svelte';
  import { toast } from '$lib/stores/toast';
  import PageShell from '$lib/components/PageShell.svelte';
  import { BACKEND_URL } from '$lib/api/config';
  import {
    accountChanges,
    accountFetch,
    backendGoogleLogin,
    backendLogin,
    backendSignup,
    cancelGoogleLogin,
    clearGoogleError,
    connectGoogle,
    forgetAccountSession,
    googleFlow,
    hasAccountSession,
    logoutAccount,
    requestPasswordReset
  } from '$lib/api/account';
  import { formatDate } from '$lib/utils/format';

  let email = $state(sessionStorage.getItem('tw_email') ?? '');
  let username = $state('');
  let loadError = $state(false);
  let token = $state(sessionStorage.getItem('tw_account_token') ?? '');
  let authType = $state<'account' | 'guest' | 'local'>(
    sessionStorage.getItem('tw_account_token') ? 'account' : sessionStorage.getItem('tw_authed') === 'guest' ? 'guest' : 'local'
  );

  interface Session {
    id: string;
    platform: string;
    ip_address: string;
    created_at: string;
  }
  let sessions = $state<Session[]>([]);
  let loading = $state(true);
  let signingOut = $state(false);
  let accountMode = $state<'login' | 'create'>('login');
  let accountEmail = $state('');
  let accountUsername = $state('');
  let accountPassword = $state('');
  let accountLoading = $state(false);
  let accountError = $state('');
  let accountNotice = $state('');
  let sessionNotice = $state('');
  let hasPassword = $state(false);
  let googleLinked = $state(false);
  let connectPassword = $state('');
  const busy = $derived(accountLoading || $googleFlow.waiting);

  // Runs now and after every sign-in or connection, including one started
  // before the person left this page and came back.
  onMount(() => accountChanges.subscribe(() => void showAccount()));

  async function showAccount() {
    const stored = sessionStorage.getItem('tw_account_token');
    if (stored) {
      token = stored;
      email = sessionStorage.getItem('tw_email') ?? '';
      sessionNotice = sessionStorage.getItem('tw_account_notice') ?? '';
      authType = 'account';
      accountEmail = '';
      accountUsername = '';
      accountPassword = '';
      connectPassword = '';
    }
    if (token && BACKEND_URL) {
      loading = true;
      loadError = false;
      const profile = await accountFetch('/api/v1/me').catch(() => null);
      if (profile?.ok) {
        const j = await profile.json().catch(() => ({}));
        if (j.data) {
          email = j.data.email ?? email;
          username = j.data.username ?? '';
          hasPassword = j.data.has_password === true;
          googleLinked = j.data.google_linked === true;
        }
        const sessionRes = await accountFetch('/api/v1/me/sessions').catch(() => null);
        const sessionJson = await sessionRes?.json().catch(() => ({}));
        if (Array.isArray(sessionJson?.data)) sessions = sessionJson.data;
        else loadError = true;
      } else if (!hasAccountSession()) {
        // The server rejected the session. An unreachable backend keeps it.
        clearAccountSession();
      } else {
        loadError = true;
      }
    }
    loading = false;
  }

  function platformIcon(platform: string) {
    return platform === 'desktop' ? Monitor : Smartphone;
  }

  function platformName(platform: string) {
    if (platform === 'desktop') return 'Computer';
    if (platform === 'mobile' || platform === 'android' || platform === 'ios') return 'Phone';
    return platform.charAt(0).toUpperCase() + platform.slice(1);
  }

  function clearMessages() {
    accountError = '';
    accountNotice = '';
    clearGoogleError();
  }

  async function forgotPassword() {
    clearMessages();
    if (!accountEmail.trim()) {
      accountError = 'Enter your email to get a reset link.';
      return;
    }
    accountLoading = true;
    try {
      accountNotice = await requestPasswordReset(accountEmail.trim());
    } catch (e) {
      accountError = e instanceof Error ? e.message : String(e);
    } finally {
      accountLoading = false;
    }
  }

  async function connectWithPassword() {
    clearMessages();
    if (!accountEmail.trim() || !accountPassword) {
      accountError = 'Email and password are required.';
      return;
    }
    if (accountMode === 'create' && !accountUsername.trim()) {
      accountError = 'Username is required.';
      return;
    }
    accountLoading = true;
    try {
      if (accountMode === 'login') {
        await backendLogin(accountEmail.trim(), accountPassword);
      } else {
        await backendSignup(accountEmail.trim(), accountUsername.trim(), accountPassword);
      }
    } catch (e) {
      accountError = e instanceof Error ? e.message : String(e);
    } finally {
      accountLoading = false;
    }
  }

  function connectWithGoogle() {
    clearMessages();
    void backendGoogleLogin();
  }

  function addGoogle() {
    clearMessages();
    if (!connectPassword) {
      accountError = 'Enter your account password.';
      return;
    }
    void connectGoogle(connectPassword);
  }

  function clearAccountSession(updateType = true) {
    token = '';
    email = '';
    username = '';
    sessions = [];
    sessionNotice = '';
    hasPassword = false;
    googleLinked = false;
    forgetAccountSession();
    if (sessionStorage.getItem('tw_authed') === '1') {
      sessionStorage.setItem('tw_authed', 'local');
    }
    if (updateType) {
      authType = sessionStorage.getItem('tw_authed') === 'guest' ? 'guest' : 'local';
    }
  }

  function unlinkAccount() {
    // Revokes the session on the server; the local state is cleared at once.
    void logoutAccount();
    clearAccountSession();
    toast.show('Account disconnected');
  }

  async function signOut() {
    signingOut = true;
    await logoutAccount();
    sessionStorage.removeItem('tw_authed');
    window.location.replace('/');
  }
</script>

{#snippet googleWaiting()}
  {#if $googleFlow.waiting}
    <div data-testid="google-waiting" class="flex flex-wrap items-center gap-2 text-sm text-text-secondary" role="status">
      <span class="dot"></span>
      <span>Finish signing in with Google in your browser.</span>
      {#if $googleFlow.cancellable}
        <button type="button" class="btn-quiet" onclick={() => void cancelGoogleLogin()}>Cancel</button>
      {/if}
    </div>
  {/if}
{/snippet}

{#snippet problem()}
  {#if accountError || $googleFlow.error}
    <p class="flex items-start gap-2 text-sm text-error" role="alert">
      <CircleAlert size={18} strokeWidth={1.75} class="mt-px shrink-0" />
      <span class="min-w-0 break-words">{accountError || $googleFlow.error}</span>
    </p>
  {/if}
{/snippet}

{#snippet appRows()}
  <div class="row">
    <Lock size={20} strokeWidth={1.75} class="shrink-0" />
    <div class="min-w-0 flex-1">
      <p class="text-base font-medium">PIN and security</p>
      <p class="text-sm text-text-secondary">Lock the app or change the PIN</p>
    </div>
    <a href="/settings#pin" class="btn">Open</a>
  </div>
  <div class="row">
    <LogOut size={20} strokeWidth={1.75} class="shrink-0" />
    <div class="min-w-0 flex-1">
      <p class="text-base font-medium">Sign out</p>
      <p class="text-sm text-text-secondary">Goes back to the start screen. Your videos, phones and history stay on this computer</p>
    </div>
    <button data-testid="signout-btn" class="btn" onclick={signOut} disabled={signingOut}>Sign out</button>
  </div>
{/snippet}

<PageShell title="Account">
  {#if authType !== 'account'}
    <!--
      This is the app's one entry point for the cloud TunnelWand account
      (sign in / create account). The desktop lock screen only handles the
      local PIN, so linking or managing a cloud account always happens here.
    -->
    {#if authType === 'guest'}
      <p class="shrink-0 text-sm text-text-secondary">You're using TunnelWand as a guest.</p>
    {/if}
    <div class="grid shrink-0 grid-cols-2 items-start gap-5">
      <div data-testid="link-account-card" class="card">
        <form class="flex flex-col gap-4" novalidate onsubmit={(e) => { e.preventDefault(); if (!busy) void connectWithPassword(); }}>
          <label class="flex flex-col gap-1.5">
            <span class="text-sm text-text-secondary">Email</span>
            <input bind:value={accountEmail} type="email" autocomplete="email" class="field" />
          </label>
          {#if accountMode === 'create'}
            <label class="flex flex-col gap-1.5">
              <span class="text-sm text-text-secondary">Username</span>
              <input bind:value={accountUsername} type="text" autocomplete="username" class="field" />
            </label>
          {/if}
          <label class="flex flex-col gap-1.5">
            <span class="text-sm text-text-secondary">Password</span>
            <input bind:value={accountPassword} type="password" autocomplete={accountMode === 'create' ? 'new-password' : 'current-password'} class="field" />
          </label>

          {@render problem()}
          {#if accountNotice}
            <p data-testid="forgot-password-notice" class="break-words text-sm text-text-primary" role="status">{accountNotice}</p>
          {/if}

          <div class="mt-2 flex flex-wrap items-center gap-2">
            <button type="submit" class="btn-primary" disabled={busy}>
              {accountMode === 'login' ? 'Sign in' : 'Create account'}
            </button>
            <button type="button" class="btn-quiet" onclick={() => { accountMode = accountMode === 'login' ? 'create' : 'login'; clearMessages(); }}>
              {accountMode === 'login' ? 'Create an account' : 'Sign in instead'}
            </button>
          </div>
          <!-- Also in create mode: somebody else may have signed up with this
               address, and a reset takes that account over. -->
          <button type="button" data-testid="forgot-password-btn" class="btn-quiet self-start !px-0" onclick={forgotPassword} disabled={busy}>
            Forgot password?
          </button>
        </form>
      </div>

      <div class="card flex flex-col gap-4">
        <h2 class="text-lg font-medium">Or use one you have</h2>
        <button data-testid="google-signin-btn" class="btn w-full" onclick={connectWithGoogle} disabled={busy}>Continue with Google</button>
        {@render googleWaiting()}
      </div>
    </div>
    <p class="shrink-0 text-sm text-text-secondary">You don't need an account. Everything works without one.</p>
    <div class="rows shrink-0">{@render appRows()}</div>
  {:else}
    {#if sessionNotice}
      <p data-testid="account-notice" class="card flex shrink-0 items-start gap-2 text-sm text-warning">
        <CircleAlert size={18} strokeWidth={1.75} class="mt-px shrink-0" />
        <span class="min-w-0 break-words">{sessionNotice}</span>
      </p>
    {/if}
    {#if loadError}
      <div class="card flex shrink-0 flex-wrap items-center justify-between gap-4" role="alert">
        <p class="text-sm text-error">Couldn't reach your account.</p>
        <button class="btn" onclick={showAccount}>Try again</button>
      </div>
    {/if}

    <div class="rows shrink-0">
      <div data-testid="link-account-card" class="row">
        <User size={20} strokeWidth={1.75} class="shrink-0" />
        <div class="min-w-0 flex-1">
          <p class="truncate text-base font-medium" title={username || email}>{username || email || 'TunnelWand account'}</p>
          <p class="truncate text-sm text-text-secondary" title={email}>{email}{googleLinked ? '. Google sign-in connected' : ''}</p>
        </div>
        <button class="btn" onclick={unlinkAccount}>Disconnect</button>
      </div>

      {#if hasPassword && !googleLinked}
        <div data-testid="connect-google" class="row flex-wrap">
          <Link2 size={20} strokeWidth={1.75} class="shrink-0" />
          <div class="min-w-48 flex-1">
            <p class="text-base font-medium">Connect Google</p>
            <p class="break-words text-sm text-text-secondary">Also sign in with the Google account of {email}. Your password keeps working.</p>
          </div>
          <input bind:value={connectPassword} type="password" aria-label="Account password" placeholder="Account password" class="field !w-52" />
          <button data-testid="connect-google-btn" class="btn" onclick={addGoogle} disabled={busy}>Connect</button>
        </div>
      {/if}
      {#if accountError || $googleFlow.error || $googleFlow.waiting}
        <div class="row flex-col !items-start !gap-2">
          {@render problem()}
          {@render googleWaiting()}
        </div>
      {/if}

      {#if loading}
        <div class="row" aria-hidden="true"><div class="h-5 w-48 rounded-sm bg-bg-hover"></div></div>
      {:else}
        {#each sessions as s (s.id)}
          {@const Icon = platformIcon(s.platform)}
          <div class="row">
            <Icon size={20} strokeWidth={1.75} class="shrink-0" />
            <div class="min-w-0 flex-1">
              <p class="text-base font-medium">{platformName(s.platform)}</p>
              <p class="truncate text-sm text-text-secondary">Signed in {formatDate(s.created_at)}{s.ip_address ? `, ${s.ip_address}` : ''}</p>
            </div>
          </div>
        {:else}
          {#if !loadError}
            <div class="row"><p class="text-sm text-text-secondary">No sign-ins found.</p></div>
          {/if}
        {/each}
      {/if}

      {@render appRows()}
    </div>
  {/if}
</PageShell>
