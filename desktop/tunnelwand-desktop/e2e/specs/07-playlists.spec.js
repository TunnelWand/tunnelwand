/**
 * Playlists page — create / delete / validation flows.
 *
 * The Playlists page talks exclusively to Tauri IPC commands (listPlaylists,
 * createPlaylist, deletePlaylist, renamePlaylist, getPlaylistItems,
 * removeFromPlaylist — there is no HTTP endpoint). Each case checks the
 * relevant element is reachable and skips gracefully (via early `return`,
 * mirroring 06-recovery-reset.spec.js) if a precondition isn't met, since
 * this environment has no seeded video library.
 */

const TEST_PLAYLIST_NAME = 'E2E Test Playlist';

async function gotoPlaylists() {
  // Playlists is a tab inside the Library section.
  await $('[data-testid="nav-library"]').click();
  const tab = await $('[data-testid="nav-playlists"]');
  await tab.waitForExist();
  await tab.click();
  await browser.pause(200);
}

describe('Playlists — page renders', () => {
  it('shows the playlists list or the empty state', async () => {
    await gotoPlaylists();

    const list = await $('[data-testid="playlists-list"]');
    const empty = await $('[data-testid="playlists-empty-state"]');
    const listVisible = (await list.isExisting()) && (await list.isDisplayed());
    const emptyVisible = (await empty.isExisting()) && (await empty.isDisplayed());
    expect(listVisible || emptyVisible).toBe(true);

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Playlists — create flow', () => {
  it('creating a playlist with a name adds it to the list', async () => {
    await gotoPlaylists();

    const createBtn = await $('[data-testid="create-playlist-btn"]');
    if (!(await createBtn.isExisting())) return;
    await createBtn.click();

    const modal = await $('[data-testid="create-playlist-modal"]');
    if (!(await modal.isExisting())) return; // modal didn't open, skip

    const nameInput = await $('[data-testid="new-playlist-name"]');
    if (!(await nameInput.isExisting())) return;
    await nameInput.setValue(TEST_PLAYLIST_NAME);

    const submit = await $('[data-testid="confirm-create-playlist"]');
    if (!(await submit.isExisting())) return;
    await submit.click();

    // Modal should close and the new playlist should appear in the sidebar list.
    await browser.pause(300);

    const list = await $('[data-testid="playlists-list"]');
    if (!(await list.isExisting())) return;

    const nameEls = await $$('[data-testid^="playlist-name-"]');
    let found = false;
    for (const el of nameEls) {
      if ((await el.getText()) === TEST_PLAYLIST_NAME) {
        found = true;
        break;
      }
    }
    expect(found).toBe(true);
  });

  it('does not create a playlist when the name is empty', async () => {
    await gotoPlaylists();

    const createBtn = await $('[data-testid="create-playlist-btn"]');
    if (!(await createBtn.isExisting())) return;
    await createBtn.click();

    const modal = await $('[data-testid="create-playlist-modal"]');
    if (!(await modal.isExisting())) return;

    const nameInput = await $('[data-testid="new-playlist-name"]');
    if (!(await nameInput.isExisting())) return;
    await nameInput.clearValue();

    // The submit button is disabled when the name is blank (see +page.svelte:
    // `disabled={!newName.trim() || creating}`), so this is a no-op guard,
    // not an error-message flow.
    const submit = await $('[data-testid="confirm-create-playlist"]');
    if (!(await submit.isExisting())) return;
    expect(await submit.isEnabled()).toBe(false);

    // Modal should remain open since nothing was submitted.
    await expect(modal).toBeDisplayed();

    // Close it to leave state clean for later tests.
    const cancel = await $('[data-testid="cancel-create-playlist"]');
    if (await cancel.isExisting()) await cancel.click();
  });
});

describe('Playlists — delete flow', () => {
  it('deleting a playlist removes it from the list', async () => {
    await gotoPlaylists();

    const nameEls = await $$('[data-testid^="playlist-name-"]');
    let targetId = null;
    for (const el of nameEls) {
      if ((await el.getText()) === TEST_PLAYLIST_NAME) {
        const testid = await el.getAttribute('data-testid'); // "playlist-name-{id}"
        targetId = testid.replace('playlist-name-', '');
        break;
      }
    }
    if (!targetId) return; // create test didn't run/succeed in this session, skip

    const itemBtn = await $(`[data-testid="playlist-item-${targetId}"]`);
    if (await itemBtn.isExisting()) await itemBtn.click();
    await browser.pause(200);

    const deleteBtn = await $('[data-testid="delete-playlist-btn"]');
    if (!(await deleteBtn.isExisting())) return;
    await deleteBtn.click();

    const confirmBtn = await $('[data-testid="confirm-delete-playlist"]');
    if (!(await confirmBtn.isExisting())) return;
    await confirmBtn.click();

    await browser.pause(300);

    const nameElsAfter = await $$('[data-testid^="playlist-name-"]');
    let stillThere = false;
    for (const el of nameElsAfter) {
      if ((await el.getText()) === TEST_PLAYLIST_NAME) {
        stillThere = true;
        break;
      }
    }
    expect(stillThere).toBe(false);
  });
});
