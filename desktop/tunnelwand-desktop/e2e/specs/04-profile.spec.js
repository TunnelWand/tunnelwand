/**
 * Settings → Account (/profile) as a guest, then sign out.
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

async function goToAccount() {
  await loginAsGuest();
  await $('[data-testid="nav-settings"]').click();
  await $('[data-testid="nav-account"]').click();
  await browser.waitUntil(async () => (await browser.getUrl()).includes('/profile'), { timeout: 5000 });
}

describe('Account — guest', () => {
  before(goToAccount);

  it('is under the Settings heading', async () => {
    await expect($('h1')).toHaveText('Settings');
  });

  it('says no account is needed', async () => {
    await expect($('p*=You don\'t need an account')).toBeDisplayed();
  });

  it('links to the PIN settings', async () => {
    await expect($('a[href="/settings#pin"]')).toBeExisting();
  });
});

describe('Account — sign out', () => {
  before(goToAccount);

  it('returns to the start screen', async () => {
    await $('[data-testid="signout-btn"]').click();
    await browser.waitUntil(
      async () =>
        (await $('[data-testid="login-btn"]').isExisting()) ||
        (await $('[data-testid="create-account-btn"]').isExisting()),
      { timeout: 8000 }
    );
  });
});
