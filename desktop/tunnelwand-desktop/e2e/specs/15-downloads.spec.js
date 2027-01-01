/**
 * Downloads page interaction coverage.
 *
 * `/downloads` lists in-progress, completed, and failed downloads sourced
 * via `$lib/api/tauri` (`listDownloads` / `deleteDownload`), which is backed
 * by `GET /api/v1/downloads` and `DELETE /api/v1/downloads/:id` on the
 * desktop HTTP server. The page has no filter chips — only status-grouped
 * sections (Active / Completed / Failed) that render conditionally based on
 * which downloads exist. Deletion is only exercised if a download already
 * exists in one of the lists (skipped gracefully otherwise, since no
 * downloads are seeded in this environment). Run with
 * `cargo install tauri-driver` + `npm test` in desktop/tunnelwand-desktop/e2e.
 */

async function gotoDownloads() {
  await browser.execute(() => {
    history.pushState({}, '', '/downloads');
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

describe('Downloads — page render', () => {
  it('renders a downloads list or the empty-state', async () => {
    await gotoDownloads();

    const emptyState = await $('[data-testid="downloads-empty"]');
    const activeList = await $('[data-testid="downloads-active-list"]');
    const completedList = await $('[data-testid="downloads-completed-list"]');
    const failedList = await $('[data-testid="downloads-failed-list"]');

    const anyShown =
      (await emptyState.isExisting()) ||
      (await activeList.isExisting()) ||
      (await completedList.isExisting()) ||
      (await failedList.isExisting());
    expect(anyShown).toBe(true);

    await assertNoErrorOverlay();
  });
});

describe('Downloads — delete flow', () => {
  it('deletes a download from whichever list contains one', async () => {
    await gotoDownloads();

    const candidates = await $$(
      '[data-testid^="download-active-"], [data-testid^="download-completed-"], [data-testid^="download-failed-"]'
    );
    if (candidates.length === 0) return; // no downloads present in this environment

    const firstItem = candidates[0];
    const testId = await firstItem.getAttribute('data-testid');
    let removeTestId;
    if (testId.startsWith('download-active-')) {
      removeTestId = `download-remove-active-${testId.replace('download-active-', '')}`;
    } else if (testId.startsWith('download-completed-')) {
      removeTestId = `download-remove-completed-${testId.replace('download-completed-', '')}`;
    } else {
      removeTestId = `download-remove-failed-${testId.replace('download-failed-', '')}`;
    }

    const removeBtn = await $(`[data-testid="${removeTestId}"]`);
    if (!(await removeBtn.isExisting())) return;

    await removeBtn.click();
    // Removing asks first.
    const id = testId.split('-').pop();
    await $(`[data-testid="confirm-delete-download-${id}"]`).click();
    await browser.pause(150);

    const removedItem = await $(`[data-testid="${testId}"]`);
    expect(await removedItem.isExisting()).toBe(false);

    await assertNoErrorOverlay();
  });
});

describe('Downloads — status sections', () => {
  it('does not error when the page is reloaded / re-rendered', async () => {
    // The downloads page has no filter chips; this instead verifies the
    // page (and its status-grouped sections) survives a refetch without
    // throwing, exercising the same "no-op interaction" surface a filter
    // chip smoke test would cover.
    await gotoDownloads();
    await browser.pause(100);
    await gotoDownloads();

    await assertNoErrorOverlay();
  });
});
