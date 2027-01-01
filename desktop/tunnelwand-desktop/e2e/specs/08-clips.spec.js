/**
 * Clips page — rendering and delete flow.
 *
 * The Clips page reads via the Tauri `listClips` command and deletes via
 * `deleteClip` (both from $lib/api/tauri) — this page does not call the
 * clips HTTP endpoints directly. Clip creation happens from the video
 * player, not from this page, so there is nothing here to test for create.
 * As with the other no-fixture specs, cases skip gracefully (early
 * `return`) when there's no seeded clip library in this environment.
 */

// Clips is a tab under Activity.
async function gotoClips() {
  const activity = await $('[data-testid="nav-activity"]');
  if (await activity.isExisting()) {
    await activity.click();
    await $('[data-testid="nav-clips"]').click();
  } else {
    await browser.execute(() => {
      history.pushState({}, '', '/clips');
      window.dispatchEvent(new PopStateEvent('popstate'));
    });
  }
  await browser.pause(200);
}

describe('Clips — page renders', () => {
  it('shows the clips list or the empty state', async () => {
    await gotoClips();

    const list = await $('[data-testid="clips-list"]');
    const empty = await $('[data-testid="clips-empty-state"]');
    const listVisible = (await list.isExisting()) && (await list.isDisplayed());
    const emptyVisible = (await empty.isExisting()) && (await empty.isDisplayed());
    expect(listVisible || emptyVisible).toBe(true);
  });

  it('shows no global error overlay after navigating', async () => {
    await gotoClips();

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Clips — delete flow', () => {
  it('deleting a clip removes it from the list', async () => {
    await gotoClips();

    const items = await $$('[data-testid^="clip-item-"]');
    if (items.length === 0) return; // no seeded clips in this environment, skip

    const firstItem = items[0];
    const testid = await firstItem.getAttribute('data-testid'); // "clip-item-{id}"
    const clipId = testid.replace('clip-item-', '');

    await firstItem.moveTo();
    const deleteBtn = await $(`[data-testid="delete-clip-${clipId}"]`);
    if (!(await deleteBtn.isExisting())) return;
    await deleteBtn.click();
    await $(`[data-testid="confirm-delete-clip-${clipId}"]`).click();

    await browser.pause(300);

    const stillThere = await $(`[data-testid="clip-item-${clipId}"]`);
    expect(await stillThere.isExisting()).toBe(false);
  });
});
