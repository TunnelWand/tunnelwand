/**
 * v1.0 page smoke tests
 *
 * Verifies that every SvelteKit route added/kept during the v1.0 wiring
 * pass renders without throwing. These are quick "did the bundle load + the
 * page mount" checks; they do NOT exercise Tauri commands or the HTTP API
 * (those are covered by scripts/api-smoke-test.sh).
 */

// Routes that should render after the desktop is unlocked. We assume the
// user is already past login; if not, individual tests will surface that.
const V1_ROUTES = [
  '/auditlog',
  '/browser',
  '/chat',
  '/clips',
  '/downloads',
  '/favorites',
  '/fileshare',
  '/history',
  '/library',
  '/notifications',
  '/pair',
  '/playlists',
  '/profile',
  '/search',
  '/settings',
  '/watchtogether',
];

describe('v1.0 SvelteKit pages render', () => {
  for (const route of V1_ROUTES) {
    it(`renders ${route}`, async () => {
      await browser.execute((path) => {
        // Navigate via history API; SvelteKit picks it up via the router.
        history.pushState({}, '', path);
        window.dispatchEvent(new PopStateEvent('popstate'));
      }, route);

      // Wait for SvelteKit's main outlet to be present and stable.
      const main = await $('main, [data-testid="page-shell"], body');
      await expect(main).toBeDisplayed();

      // Allow any async data fetches to settle without throwing.
      await browser.pause(150);

      // No global error overlay should be visible.
      const errorOverlay = await $('[data-testid="error-overlay"]');
      if (await errorOverlay.isExisting()) {
        expect(await errorOverlay.isDisplayed()).toBe(false);
      }
    });
  }
});
