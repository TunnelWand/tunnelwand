/**
 * Favorites page interaction coverage.
 *
 * `/favorites` lists favorited videos sourced via `$lib/api/tauri`
 * (`listFavorites` / `removeFavorite`), backed by the desktop HTTP server's
 * `GET/POST/DELETE /api/v1/favorites` and `GET /api/v1/favorites/status`
 * endpoints. Removing a favorite is only exercised if one already exists in
 * the list — skipped gracefully otherwise, since no library scan has run in
 * this environment and there is nothing to favorite yet. Run with
 * `cargo install tauri-driver` + `npm test` in desktop/tunnelwand-desktop/e2e.
 */

async function gotoFavorites() {
  await browser.execute(() => {
    history.pushState({}, '', '/favorites');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(150);
}

function noGlobalErrorOverlay() {
  return $('[data-testid="error-overlay"]');
}

async function assertNoErrorOverlay() {
  const errorOverlay = await noGlobalErrorOverlay();
  if (await errorOverlay.isExisting()) {
    expect(await errorOverlay.isDisplayed()).toBe(false);
  }
}

describe('Favorites — page render', () => {
  it('renders the favorites grid or the empty-state', async () => {
    await gotoFavorites();

    const list = await $('[data-testid="favorites-list"]');
    const empty = await $('[data-testid="favorites-empty"]');

    const listShown = await list.isExisting();
    const emptyShown = await empty.isExisting();
    expect(listShown || emptyShown).toBe(true);

    await assertNoErrorOverlay();
  });
});

describe('Favorites — remove flow', () => {
  it('removes a favorite from the grid if one exists', async () => {
    await gotoFavorites();

    const list = await $('[data-testid="favorites-list"]');
    if (!(await list.isExisting())) return; // empty-state, nothing to remove

    const items = await $$('[data-testid^="favorite-item-"]');
    if (items.length === 0) return; // no favorites in this environment (no library scan)

    const firstItem = items[0];
    const testId = await firstItem.getAttribute('data-testid');
    const favId = testId.replace('favorite-item-', '');

    const removeBtn = await $(`[data-testid="favorite-remove-${favId}"]`);
    if (!(await removeBtn.isExisting())) return;

    await removeBtn.click();
    await $(`[data-testid="confirm-remove-favorite-${favId}"]`).click();
    await browser.pause(150);

    const removedItem = await $(`[data-testid="favorite-item-${favId}"]`);
    expect(await removedItem.isExisting()).toBe(false);

    await assertNoErrorOverlay();
  });
});
