/**
 * Navigation: the rail has five sections; everything else is a tab inside one.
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

async function open(section, tab) {
  await $(`[data-testid="nav-${section}"]`).click();
  if (tab) await $(`[data-testid="nav-${tab}"]`).click();
}

async function expectPath(path) {
  await browser.waitUntil(async () => new URL(await browser.getUrl()).pathname === path, {
    timeout: 5000,
    timeoutMsg: `expected to be on ${path}`
  });
}

describe('Navigation — rail', () => {
  before(loginAsGuest);

  it('shows the five sections', async () => {
    for (const item of ['home', 'library', 'devices', 'activity', 'settings']) {
      await expect($(`[data-testid="nav-${item}"]`)).toBeDisplayed();
    }
  });
});

describe('Navigation — sections and tabs', () => {
  before(loginAsGuest);

  const routes = [
    ['home', null, '/'],
    ['library', null, '/library'],
    ['library', 'favorites', '/favorites'],
    ['library', 'history', '/history'],
    ['library', 'playlists', '/playlists'],
    ['library', 'watch-together', '/watchtogether'],
    ['library', 'folders', '/browser'],
    ['devices', null, '/pair'],
    ['devices', 'messages', '/chat'],
    ['devices', 'shared-files', '/fileshare'],
    ['devices', 'downloads', '/downloads'],
    ['activity', null, '/auditlog'],
    ['activity', 'notifications', '/notifications'],
    ['activity', 'clips', '/clips'],
    ['settings', null, '/settings'],
    ['settings', 'account', '/profile']
  ];
  for (const [section, tab, path] of routes) {
    it(`opens ${path}`, async () => {
      await open(section, tab);
      await expectPath(path);
    });
  }
});
