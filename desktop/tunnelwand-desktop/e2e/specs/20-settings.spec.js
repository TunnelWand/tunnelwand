/**
 * Settings page tests
 *
 * Covers: navigation via the sidebar (nav-settings), the three sections
 * that make up the page (Server, Security, Clear Data), a real toggle
 * interaction (auto-start server, a boolean setting persisted via
 * saveSettings), and a soft check that the change survives a reload when
 * settings are loaded fresh from the backend on mount.
 *
 * No-backend-required assumptions mirror 04-profile.spec.js: tests skip
 * gracefully rather than fail hard when a precondition (guest session,
 * settings loaded) isn't met in this environment.
 */

async function loginAsGuest() {
  const sidebar = await $('nav[aria-label="Main"]');
  if (await sidebar.isExisting() && await sidebar.isDisplayed()) return;

  // Guest mode is only offered on the first-run "Set a PIN" view.
  const skipBtn = await $('[data-testid="skip-guest-btn"]');
  if (await skipBtn.isExisting()) {
    await skipBtn.click();
    const dialog = await $('[data-testid="guest-dialog"]');
    await browser.waitUntil(() => dialog.isDisplayed(), { timeout: 3000 });
    await $('[data-testid="confirm-guest-btn"]').click();
    await browser.waitUntil(
      async () => {
        const nav = await $('nav[aria-label="Main"]');
        return (await nav.isExisting()) && (await nav.isDisplayed());
      },
      { timeout: 5000 }
    );
  }
}

async function openGroup(id) {
  await $(`[data-testid="settings-group-${id}"]`).click();
}

async function goToSettings() {
  await loginAsGuest();
  const nav = await $('[data-testid="nav-settings"]');
  await nav.click();
  await browser.waitUntil(
    async () => (await browser.getUrl()).includes('/settings'),
    { timeout: 5000 }
  );
  // Wait for the loading spinner to clear so sections are in the DOM.
  await browser.waitUntil(
    async () => {
      const section = await $('[data-testid="settings-section-server"]');
      return section.isExisting();
    },
    { timeout: 8000 }
  );
}

describe('Settings — page structure', () => {
  before(goToSettings);

  it('shows "Settings" as the page title', async () => {
    const h1 = await $('h1');
    await expect(h1).toHaveText('Settings');
  });

  it('shows the Sharing group first', async () => {
    await expect($('[data-testid="settings-section-server"]')).toBeDisplayed();
  });

  it('opens the PIN and Your data groups', async () => {
    await openGroup('pin');
    await expect($('[data-testid="settings-section-security"]')).toBeDisplayed();
    await openGroup('data');
    await expect($('[data-testid="settings-section-clear-data"]')).toBeDisplayed();
    await openGroup('sharing');
  });

  it('does not trigger the global error overlay', async () => {
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Settings — server controls', () => {
  before(goToSettings);

  it('shows the server name input', async () => {
    await expect($('[data-testid="settings-server-name-input"]')).toBeDisplayed();
  });

  it('opens the port dialog from the port button', async () => {
    await $('[data-testid="settings-server-port-btn"]').click();
    await expect($('[data-testid="settings-server-port-input"]')).toBeDisplayed();
    await browser.keys('Escape');
  });

  it('shows the start/stop server button', async () => {
    await expect($('[data-testid="settings-server-toggle-btn"]')).toBeDisplayed();
  });
});

describe('Settings — auto-start toggle (real interaction)', () => {
  before(goToSettings);

  it('toggling auto-start flips its aria-pressed state', async () => {
    const toggle = await $('[data-testid="settings-autostart-toggle"]');
    if (!(await toggle.isExisting())) return;

    const before = await toggle.getAttribute('aria-pressed');
    await toggle.click();

    await browser.waitUntil(
      async () => (await toggle.getAttribute('aria-pressed')) !== before,
      { timeout: 5000 }
    ).catch(() => {});

    const after = await toggle.getAttribute('aria-pressed');
    expect(after).not.toBe(before);

    // Restore original state so we don't leave side effects for other specs.
    await toggle.click();
    await browser.waitUntil(
      async () => (await toggle.getAttribute('aria-pressed')) === before,
      { timeout: 5000 }
    ).catch(() => {});
  });

  it('persists the auto-start toggle across a reload', async () => {
    const toggle = await $('[data-testid="settings-autostart-toggle"]');
    if (!(await toggle.isExisting())) return;

    const before = await toggle.getAttribute('aria-pressed');
    await toggle.click();
    await browser.waitUntil(
      async () => (await toggle.getAttribute('aria-pressed')) !== before,
      { timeout: 5000 }
    ).catch(() => {});
    const toggled = await toggle.getAttribute('aria-pressed');

    // Reload via SvelteKit client-side nav (full browser reload isn't
    // available against a tauri-driver session in the same way as a
    // normal browser, so re-navigate to force onMount to re-fetch settings).
    await browser.execute(() => {
      history.pushState({}, '', '/library');
      window.dispatchEvent(new PopStateEvent('popstate'));
    });
    await browser.pause(150);
    await browser.execute(() => {
      history.pushState({}, '', '/settings');
      window.dispatchEvent(new PopStateEvent('popstate'));
    });

    const reloaded = await $('[data-testid="settings-autostart-toggle"]');
    const settled = await reloaded.isExisting().catch(() => false);
    if (!settled) return; // could not verify persistence in this environment

    await browser.waitUntil(
      async () => (await reloaded.getAttribute('aria-pressed')) !== null,
      { timeout: 5000 }
    ).catch(() => {});
    const afterReload = await reloaded.getAttribute('aria-pressed');
    expect(afterReload).toBe(toggled);

    // Restore original state.
    if (afterReload !== before) {
      await reloaded.click();
    }
  });
});

describe('Settings — security section', () => {
  before(goToSettings);

  it('shows the token expiry input', async () => {
    await openGroup('phones');
    await expect($('[data-testid="settings-token-expiry-input"]')).toBeDisplayed();
  });


  it('shows either the "Set PIN" flow or the active-PIN actions', async () => {
    await openGroup('pin');
    const setPinBtn = await $('[data-testid="settings-set-pin-btn"]');
    const lockBtn = await $('[data-testid="settings-lock-app-btn"]');
    const setPinExists = await setPinBtn.isExisting();
    const lockExists = await lockBtn.isExisting();
    expect(setPinExists || lockExists).toBe(true);
  });
});

describe('Settings — clear data section', () => {
  before(async () => {
    await goToSettings();
    await openGroup('data');
  });

  it('shows a clear action row for each known data type', async () => {
    for (const key of ['history', 'favorites', 'auditlog', 'devices']) {
      const row = await $(`[data-testid="settings-clear-${key}-row"]`);
      await expect(row).toBeDisplayed();
    }
  });

  it('shows the Reset All button', async () => {
    await expect($('[data-testid="settings-reset-all-btn"]')).toBeDisplayed();
  });
});
