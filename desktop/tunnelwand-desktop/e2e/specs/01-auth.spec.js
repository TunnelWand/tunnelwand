/**
 * Auth flow: the start screen (unlock view or first-run PIN setup), guest mode,
 * and the optional TunnelWand account under Settings → Account.
 *
 * No backend needed: these check validation that happens locally. The account
 * block is LAST on purpose, because reaching it signs in as a guest and leaves
 * the start screen for the rest of the file.
 */

describe('Auth — screen renders', () => {
  it('shows the TunnelWand logo', async () => {
    // The login card always contains "TunnelWand" text
    const logo = await $('[aria-label="TunnelWand"]');
    await expect(logo).toBeDisplayed();
  });

  it('shows either the unlock view or first-run PIN setup', async () => {
    const unlock = await $('[data-testid="login-btn"]').isExisting();
    const setup = await $('[data-testid="create-account-btn"]').isExisting();
    expect(unlock || setup).toBe(true);
  });
});

describe('Auth — unlock view (returning user, local PIN already set)', () => {
  // Only reachable once a local desktop PIN has been created; skip gracefully
  // when a fresh profile shows the "Set a PIN" view instead.
  it('shows the PIN input, Unlock button, and Forgot PIN link', async () => {
    if (!(await $('[data-testid="login-btn"]').isExisting())) return;
    await expect($('[data-testid="login-pin-0"]')).toBeDisplayed();
    await expect($('[data-testid="login-btn"]')).toBeDisplayed();
    await expect($('button=Forgot PIN?')).toBeDisplayed();
  });

  it('shows an error when submitting an incomplete PIN', async () => {
    if (!(await $('[data-testid="login-btn"]').isExisting())) return;

    await $('[data-testid="login-pin-0"]').setValue('1');
    await $('[data-testid="login-btn"]').click();

    const error = await $('[data-testid="login-error"]');
    await expect(error).toBeDisplayed();
    expect(await error.getText()).toMatch(/pin/i);
  });

  it('shows an error for an incorrect 6-digit PIN', async () => {
    if (!(await $('[data-testid="login-btn"]').isExisting())) return;

    // Filling the 6th digit auto-submits via PinInput's onComplete.
    for (let i = 0; i < 6; i++) {
      await $(`[data-testid="login-pin-${i}"]`).setValue('9');
    }

    const error = await $('[data-testid="login-error"]');
    await expect(error).toBeDisplayed();
    expect(await error.getText()).toMatch(/pin/i);
  });
});

describe('Auth — create desktop PIN view (first run, no local PIN yet)', () => {
  it('PIN setup shows the name field and both PIN inputs', async () => {
    if (!(await $('[data-testid="create-account-btn"]').isExisting())) return;
    await expect($('[data-testid="create-pin-name"]')).toBeDisplayed();
    await expect($('[data-testid="create-pin-0"]')).toBeDisplayed();
    await expect($('[data-testid="create-pin-confirm-0"]')).toBeDisplayed();
    await expect($('[data-testid="create-account-btn"]')).toBeDisplayed();
  });

  it('PIN setup rejects fewer than 6 digits', async () => {
    if (!(await $('[data-testid="create-account-btn"]').isExisting())) return;
    // Fill only 3 of 6 boxes, leave confirm empty, then submit.
    for (let i = 0; i < 3; i++) {
      await $(`[data-testid="create-pin-${i}"]`).setValue(`${i + 1}`);
    }
    await $('[data-testid="create-account-btn"]').click();
    const error = await $('[data-testid="create-error"]');
    await expect(error).toBeDisplayed();
    expect(await error.getText()).toMatch(/pin|digit/i);
  });

  it('PIN setup rejects mismatched PINs', async () => {
    if (!(await $('[data-testid="create-account-btn"]').isExisting())) return;
    for (let i = 0; i < 6; i++) {
      await $(`[data-testid="create-pin-${i}"]`).setValue('1');
    }
    // Filling the 6th confirm digit auto-submits; the mismatch error appears.
    for (let i = 0; i < 6; i++) {
      await $(`[data-testid="create-pin-confirm-${i}"]`).setValue('2');
    }
    const error = await $('[data-testid="create-error"]');
    await expect(error).toBeDisplayed();
    expect(await error.getText()).toMatch(/match/i);
  });
});

describe('Auth — guest mode dialog', () => {
  // Ensure we can see the skip button (either view)
  it('opens guest dialog when clicking Skip', async () => {
    const skipBtn = await $('[data-testid="skip-guest-btn"]');
    await skipBtn.click();

    const dialog = await $('[data-testid="guest-dialog"]');
    await expect(dialog).toBeDisplayed();
  });

  it('guest dialog shows correct heading', async () => {
    // Dialog should already be open from previous test, but re-open if not
    let dialog = await $('[data-testid="guest-dialog"]');
    if (!(await dialog.isDisplayed())) {
      await $('[data-testid="skip-guest-btn"]').click();
    }
    const h2 = await $('[data-testid="guest-dialog"] h2');
    await expect(h2).toHaveText('Continue without a PIN?');
  });

  it('guest dialog has Continue without a PIN and Set a PIN buttons', async () => {
    let dialog = await $('[data-testid="guest-dialog"]');
    if (!(await dialog.isDisplayed())) {
      await $('[data-testid="skip-guest-btn"]').click();
    }
    await expect($('[data-testid="confirm-guest-btn"]')).toBeDisplayed();
    await expect($('[data-testid="setup-account-btn"]')).toBeDisplayed();
  });

  it('Set Up Account button closes the dialog', async () => {
    let dialog = await $('[data-testid="guest-dialog"]');
    if (!(await dialog.isDisplayed())) {
      await $('[data-testid="skip-guest-btn"]').click();
    }
    await $('[data-testid="setup-account-btn"]').click();
    await browser.waitUntil(
      async () => !(await $('[data-testid="guest-dialog"]').isDisplayed()),
      { timeout: 3000 }
    );
    await expect($('[data-testid="guest-dialog"]')).not.toBeDisplayed();
  });
});

// ── The optional TunnelWand account, on Settings → Account (/profile). Reaching
// it needs the app shell, so these enter as a guest when first-run setup is
// showing, and skip when only the unlock view (unknown PIN) is reachable.
async function reachLinkAccountCard() {
  const nav = await $('nav[aria-label="Main"]');
  if (!((await nav.isExisting()) && (await nav.isDisplayed()))) {
    const skipBtn = await $('[data-testid="skip-guest-btn"]');
    if (!(await skipBtn.isExisting())) return null;
    await skipBtn.click();
    const dialog = await $('[data-testid="guest-dialog"]');
    await browser.waitUntil(() => dialog.isDisplayed(), { timeout: 3000 });
    await $('[data-testid="confirm-guest-btn"]').click();
    await browser.waitUntil(() => $('nav[aria-label="Main"]').isExisting(), { timeout: 5000 });
  }

  await $('[data-testid="nav-settings"]').click();
  await $('[data-testid="nav-account"]').click();
  await browser.waitUntil(async () => (await browser.getUrl()).includes('/profile'), { timeout: 5000 });

  const card = await $('[data-testid="link-account-card"]');
  await card.waitForExist({ timeout: 5000 }).catch(() => {});
  // A linked account shows a row with no form.
  return (await card.isExisting()) && (await card.$('input[type="email"]').isExisting()) ? card : null;
}

async function cardButton(card, text) {
  for (const btn of await card.$$('button')) {
    if ((await btn.getText()).trim() === text) return btn;
  }
  return null;
}

describe('Auth — optional TunnelWand account', () => {
  it('shows email and password fields and a way to create an account', async () => {
    const card = await reachLinkAccountCard();
    if (!card) return;
    await expect(card.$('input[type="email"]')).toBeDisplayed();
    await expect(card.$('input[type="password"]')).toBeDisplayed();
    expect(await cardButton(card, 'Sign in')).not.toBeNull();
    expect(await cardButton(card, 'Create an account')).not.toBeNull();
  });

  it('shows an error when submitting empty email and password', async () => {
    const card = await reachLinkAccountCard();
    if (!card) return;
    await (await cardButton(card, 'Sign in')).click();
    const error = await card.$('.text-error');
    await expect(error).toBeDisplayed();
    expect(await error.getText()).toMatch(/email/i);
  });

  it('switching to create shows the username field, and back hides it', async () => {
    const card = await reachLinkAccountCard();
    if (!card) return;
    await (await cardButton(card, 'Create an account')).click();
    await expect(card.$('input[autocomplete="username"]')).toBeDisplayed();
    await (await cardButton(card, 'Sign in instead')).click();
    expect(await card.$('input[autocomplete="username"]').isExisting()).toBe(false);
  });
});
