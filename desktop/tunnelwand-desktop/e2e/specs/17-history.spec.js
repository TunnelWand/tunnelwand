/**
 * History page interaction E2E coverage.
 *
 * Covers `/history`: page renders (list or empty-state), removing a single
 * entry (skipped gracefully if there's nothing to remove), and the
 * clear-all flow asking in a dialog first (cancelled so
 * we never actually destroy local data). No-backend friendly: history data
 * comes from the local SQLite-backed Tauri commands, so a fresh profile may
 * have an empty history — every interaction test skips gracefully in that
 * case, mirroring `06-recovery-reset.spec.js`.
 */

async function gotoHistory() {
  await browser.execute(() => {
    history.pushState({}, '', '/history');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(300);
}

describe('History — page renders', () => {
  it('renders either the history list or the empty-state', async () => {
    await gotoHistory();

    const empty = await $('[data-testid="history-empty"]');
    const list = await $('[data-testid="history-list"]');
    const continueSection = await $('[data-testid="continue-watching-section"]');

    const isEmptyShown = await empty.isExisting();
    const isListShown = await list.isExisting();
    const isContinueShown = await continueSection.isExisting();

    expect(isEmptyShown || isListShown || isContinueShown).toBe(true);

    // No global error overlay should be visible.
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('History — remove a single entry', () => {
  it('removing an entry updates the list (or is skipped if history is empty)', async () => {
    await gotoHistory();

    const list = await $('[data-testid="history-list"]');
    if (!(await list.isExisting())) return; // no history entries → skip

    const rows = await $$('[data-testid^="history-entry-"]');
    if (rows.length === 0) return;

    const firstRow = rows[0];
    const testid = await firstRow.getAttribute('data-testid');
    const entryId = testid.replace('history-entry-', '');

    const deleteBtn = await $(`[data-testid="history-delete-${entryId}"]`);
    if (!(await deleteBtn.isExisting())) return;

    await deleteBtn.click();
    await $(`[data-testid="confirm-delete-history-${entryId}"]`).click();
    await browser.pause(300);

    const stillThere = await $(`[data-testid="history-entry-${entryId}"]`);
    expect(await stillThere.isExisting()).toBe(false);
  });
});

describe('History — clear-all is gated behind a confirm step', () => {
  it('asks first, and keeping it changes nothing', async () => {
    await gotoHistory();

    const clearBtn = await $('[data-testid="clear-history-btn"]');
    if (!(await clearBtn.isExisting()) || !(await clearBtn.isEnabled())) return;
    await clearBtn.click();

    const keep = await $('[data-testid="cancel-clear-history-btn"]');
    await expect(keep).toBeDisplayed();
    await keep.click();
    await expect($('[data-testid="history-list"]')).toBeDisplayed();
  });
});
