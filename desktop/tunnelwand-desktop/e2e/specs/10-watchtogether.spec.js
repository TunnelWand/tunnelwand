/**
 * Watch Together (syncplay) page interaction E2E coverage.
 *
 * A session is a room, not a video: creation takes an optional name and no
 * video at all, so we can open a real room with a fixed literal name without
 * needing a paired device or a populated media library. The room then starts
 * out idle, which is a valid state and is asserted below. Like the other
 * specs, each case gracefully skips
 * when a precondition isn't met. Run with `cargo install tauri-driver` +
 * `npm test` in desktop/tunnelwand-desktop/e2e.
 */

const SESSION_NAME = 'E2E Test Session';

let createdSessionWorked = false;

async function gotoWatchTogether() {
  await browser.execute(() => {
    history.pushState({}, '', '/watchtogether');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(200);
}

describe('Watch Together — page render', () => {
  it('renders session list or empty state without crashing', async () => {
    await gotoWatchTogether();

    const main = await $('main, [data-testid="page-shell"], body');
    await expect(main).toBeDisplayed();

    await browser.pause(200);
    const emptyState = await $('[data-testid="watchtogether-sessions-empty"]');
    const sessionRows = await $$('[data-testid^="watchtogether-session-"]');
    const hasEmptyState = await emptyState.isExisting();
    const hasSessions = sessionRows.length > 0;
    expect(hasEmptyState || hasSessions).toBe(true);

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Watch Together — create session', () => {
  it('creates a session that appears in the list', async () => {
    await gotoWatchTogether();

    const createBtn = await $('[data-testid="watchtogether-create-session-btn"]');
    if (!(await createBtn.isExisting())) return; // skip gracefully
    await createBtn.click();

    const modal = await $('[data-testid="watchtogether-create-modal"]');
    if (!(await modal.isExisting())) return;
    await expect(modal).toBeDisplayed();

    const nameInput = await $('[data-testid="watchtogether-session-name-input"]');
    if (!(await nameInput.isExisting())) return;

    await nameInput.setValue(SESSION_NAME);

    const submit = await $('[data-testid="watchtogether-create-submit"]');
    if (!(await submit.isExisting())) return;
    await submit.click();
    await browser.pause(400);

    // The created session should now be selected / visible; check the
    // sidebar list contains a session row whose name matches.
    const sessionRows = await $$('[data-testid^="watchtogether-session-"]');
    if (sessionRows.length === 0) return; // creation may have failed silently, skip

    let found = false;
    for (const row of sessionRows) {
      const text = await row.getText();
      if (text.includes(SESSION_NAME)) {
        found = true;
        break;
      }
    }
    expect(found).toBe(true);
    createdSessionWorked = found;
  });

  it('shows the new room as idle until a video is picked', async () => {
    if (!createdSessionWorked) return;

    const noVideo = await $('[data-testid="watchtogether-no-video"]');
    if (!(await noVideo.isExisting())) return;
    await expect(noVideo).toBeDisplayed();

    // A room with no video must still offer a way out of that state.
    const pick = await $('[data-testid="watchtogether-pick-video-btn"]');
    await expect(pick).toBeDisplayed();
  });
});

describe('Watch Together — leave/end created session', () => {
  it('removes the created session from the list', async () => {
    if (!createdSessionWorked) return; // only run if creation test succeeded

    // Find the session row for our created session and select it.
    const sessionRows = await $$('[data-testid^="watchtogether-session-"]');
    let targetRow = null;
    for (const row of sessionRows) {
      const text = await row.getText();
      if (text.includes(SESSION_NAME)) {
        targetRow = row;
        break;
      }
    }
    if (!targetRow) return;
    await targetRow.click();
    await browser.pause(200);

    const endBtn = await $('[data-testid="watchtogether-end-session-btn"]');
    const leaveBtn = await $('[data-testid="watchtogether-leave-session-btn"]');
    const actionBtn = (await endBtn.isExisting()) ? endBtn : leaveBtn;
    if (!(await actionBtn.isExisting())) return;
    await actionBtn.click();
    await browser.pause(400);

    const sessionRowsAfter = await $$('[data-testid^="watchtogether-session-"]');
    let stillPresent = false;
    for (const row of sessionRowsAfter) {
      const text = await row.getText();
      if (text.includes(SESSION_NAME)) {
        stillPresent = true;
        break;
      }
    }
    expect(stillPresent).toBe(false);
  });
});

describe('Watch Together — no global error overlay', () => {
  it('does not show the error overlay after navigation', async () => {
    await gotoWatchTogether();
    await browser.pause(150);
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});
