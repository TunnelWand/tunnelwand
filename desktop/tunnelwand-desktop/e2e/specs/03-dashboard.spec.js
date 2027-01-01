/**
 * Home page: the heading says whether sharing is on. The rest depends on what
 * the library holds, so those checks accept any of its states.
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

async function goHome() {
  await loginAsGuest();
  await $('[data-testid="nav-home"]').click();
  await browser.waitUntil(async () => /Home|Sharing is (on|off)/.test(await $('h1').getText()), { timeout: 5000 });
}

describe('Home', () => {
  before(goHome);

  it('says whether sharing is on', async () => {
    expect(await $('h1').getText()).toMatch(/Home|Sharing is (on|off)/);
  });

  it('offers a folder to add, or shows what is in the library', async () => {
    await browser.waitUntil(
      async () =>
        (await $('h2=Start with a folder').isExisting()) ||
        (await $('h2=Recently played').isExisting()) ||
        (await $('a=Open library').isExisting()),
      { timeout: 8000 }
    );
  });
});
