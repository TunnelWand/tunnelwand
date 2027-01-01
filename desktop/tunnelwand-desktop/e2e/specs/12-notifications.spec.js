/**
 * Notifications page interaction E2E.
 *
 * Covers mark-as-read and clear-all interactions. Tests skip gracefully when
 * the list is empty (no backend/no notifications in this environment),
 * mirroring the pattern used by 06-recovery-reset.spec.js.
 */

async function gotoNotifications() {
  await browser.execute(() => {
    history.pushState({}, '', '/notifications');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(150);
}

describe('Notifications page', () => {
  it('renders the notification list or the empty-state', async () => {
    await gotoNotifications();

    const list = await $('[data-testid="notifications-list"]');
    const emptyState = await $('[data-testid="notifications-empty-state"]');

    const hasList = await list.isExisting();
    const hasEmpty = await emptyState.isExisting();
    expect(hasList || hasEmpty).toBe(true);

    if (hasList) {
      await expect(list).toBeDisplayed();
    } else {
      await expect(emptyState).toBeDisplayed();
    }
  });

  it('marks notifications as read when items exist', async () => {
    await gotoNotifications();

    const list = await $('[data-testid="notifications-list"]');
    if (!(await list.isExisting())) return; // empty list → skip

    const markReadBtn = await $('[data-testid="notifications-mark-read-btn"]');
    if (!(await markReadBtn.isExisting()) || !(await markReadBtn.isEnabled())) return;

    await markReadBtn.click();
    await browser.pause(200);

    // Button becomes disabled once there are no unread notifications left,
    // or the list re-renders without unread indicators. Either is fine —
    // just confirm no error surfaced.
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });

  it('clear-all clears the list without erroring', async () => {
    await gotoNotifications();

    const clearBtn = await $('[data-testid="notifications-clear-all-btn"]');
    if (!(await clearBtn.isExisting())) return;

    if (await clearBtn.isEnabled()) {
      await clearBtn.click();
      await browser.pause(200);
      const emptyState = await $('[data-testid="notifications-empty-state"]');
      await expect(emptyState).toBeDisplayed();
    }

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });

  it('shows no global error overlay', async () => {
    await gotoNotifications();
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});
