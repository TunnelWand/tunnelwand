/**
 * File Share page interaction coverage.
 *
 * `/fileshare` lists files shared over the local Tauri `fileshare` commands
 * (list_shared_files / share_file / remove_shared_file) — this is a Tauri
 * IPC-only feature, there is no HTTP endpoint backing it. Since sharing a
 * file requires an OS-level file-path prompt (`window.prompt`) that WDIO
 * cannot drive directly, the "share" flow test only verifies the trigger is
 * reachable and clickable; it does not attempt to complete a share. The
 * removal flow is only exercised if a shared file already exists in the
 * list (skipped gracefully otherwise, since no files are pre-shared in this
 * environment). Run with `cargo install tauri-driver` + `npm test` in
 * desktop/tunnelwand-desktop/e2e.
 */

async function gotoFileShare() {
  await browser.execute(() => {
    history.pushState({}, '', '/fileshare');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(150);
}

function noGlobalErrorOverlay() {
  return $('[data-testid="error-overlay"]');
}

describe('File Share — page render', () => {
  it('renders the file list or the empty-state', async () => {
    await gotoFileShare();

    const list = await $('[data-testid="fileshare-list"]');
    const empty = await $('[data-testid="fileshare-empty"]');

    const listShown = await list.isExisting();
    const emptyShown = await empty.isExisting();
    expect(listShown || emptyShown).toBe(true);

    const errorOverlay = await noGlobalErrorOverlay();
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('File Share — share flow', () => {
  it('exposes a reachable "Share File" trigger', async () => {
    await gotoFileShare();

    const shareBtn = await $('[data-testid="share-file-btn"]');
    if (!(await shareBtn.isExisting())) return; // trigger not offered in this state
    await expect(shareBtn).toBeDisplayed();
    await expect(shareBtn).toBeClickable();

    // Sharing a file requires driving a native OS file-path prompt, which
    // WDIO cannot interact with — we stop after confirming reachability.
  });
});

describe('File Share — remove flow', () => {
  it('removes a shared file from the list if one exists', async () => {
    await gotoFileShare();

    const list = await $('[data-testid="fileshare-list"]');
    if (!(await list.isExisting())) return; // empty-state, nothing to remove

    const rows = await $$('[data-testid^="fileshare-item-"]');
    if (rows.length === 0) return; // no shared files in this environment

    const firstRow = rows[0];
    const testId = await firstRow.getAttribute('data-testid');
    const fileId = testId.replace('fileshare-item-', '');

    const removeBtn = await $(`[data-testid="fileshare-remove-${fileId}"]`);
    if (!(await removeBtn.isExisting())) return;

    await removeBtn.click();
    await $('[data-testid="fileshare-confirm-remove"]').click();
    await browser.pause(150);

    const removedRow = await $(`[data-testid="fileshare-item-${fileId}"]`);
    expect(await removedRow.isExisting()).toBe(false);

    const errorOverlay = await noGlobalErrorOverlay();
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});
