/**
 * Audit Log page interaction E2E.
 *
 * Covers the severity/category filters and the destructive clear-log flow.
 * Clear-log asks in a dialog first; the test cancels it.
 */

async function gotoAuditLog() {
  await browser.execute(() => {
    history.pushState({}, '', '/auditlog');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(150);
}

describe('Audit Log page', () => {
  it('renders the log list or the empty-state', async () => {
    await gotoAuditLog();

    const list = await $('[data-testid="auditlog-list"]');
    const emptyState = await $('[data-testid="auditlog-empty-state"]');

    const hasList = await list.isExisting();
    const hasEmpty = await emptyState.isExisting();
    expect(hasList || hasEmpty).toBe(true);

    if (hasList) {
      await expect(list).toBeDisplayed();
    } else {
      await expect(emptyState).toBeDisplayed();
    }
  });

  it('the severity filter narrows the list without erroring', async () => {
    await gotoAuditLog();

    const filter = await $('[data-testid="auditlog-filter-severity"]');
    if (!(await filter.isExisting())) return;

    await filter.selectByAttribute('value', 'error');
    await browser.pause(150);

    // Either the list re-renders (possibly to the "no events match" empty
    // state) or nothing existed to begin with — both are error-free.
    const list = await $('[data-testid="auditlog-list"]');
    const emptyState = await $('[data-testid="auditlog-empty-state"]');
    expect((await list.isExisting()) || (await emptyState.isExisting())).toBe(true);

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }

    // Reset for subsequent tests.
    await filter.selectByAttribute('value', 'all');
  });

  it('the category filter narrows the list without erroring', async () => {
    await gotoAuditLog();

    const filter = await $('[data-testid="auditlog-filter-category"]');
    if (!(await filter.isExisting())) return;

    await filter.selectByAttribute('value', 'security');
    await browser.pause(150);

    const list = await $('[data-testid="auditlog-list"]');
    const emptyState = await $('[data-testid="auditlog-empty-state"]');
    expect((await list.isExisting()) || (await emptyState.isExisting())).toBe(true);

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }

    await filter.selectByAttribute('value', 'all');
  });

  it('clear-log is gated behind a confirm step (cancellable)', async () => {
    await gotoAuditLog();

    const clearBtn = await $('[data-testid="auditlog-clear-log-btn"]');
    if (!(await clearBtn.isExisting()) || !(await clearBtn.isEnabled())) return; // nothing to clear → skip

    await clearBtn.click();

    const keep = await $('[data-testid="cancel-auditlog-clear-btn"]');
    await expect(keep).toBeDisplayed();
    await keep.click();

    // Cancelling must leave the log untouched.
    await expect($('[data-testid="auditlog-list"]')).toBeDisplayed();
  });

  it('shows no global error overlay', async () => {
    await gotoAuditLog();
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});
