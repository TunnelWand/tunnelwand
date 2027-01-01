/**
 * Search page interaction E2E coverage.
 *
 * Covers `/search`: page renders with the search input visible, typing a
 * query that can't possibly match any indexed media shows the no-results
 * state without throwing, the input can be cleared via the clear button,
 * the "Most Viewed" empty-state shortcut list (ranked from `watch_history`
 * via the `get_most_viewed_videos` Tauri command) renders when watch
 * history exists, and the "Most Viewed" sort toggle re-queries
 * `queryIndexedLibrary` with `sort_by: 'Most Viewed'` without erroring.
 * Search results come from the local `queryIndexedLibrary` Tauri command
 * (backed by whatever the user has indexed), so an unmatchable query
 * string is used to keep this deterministic without depending on fixture
 * data. No-backend friendly, following the pattern used in
 * `06-recovery-reset.spec.js`.
 */

async function gotoSearch() {
  await browser.execute(() => {
    history.pushState({}, '', '/search');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(300);
}

describe('Search — page renders', () => {
  it('renders the search input', async () => {
    await gotoSearch();

    const input = await $('[data-testid="search-input"]');
    await expect(input).toBeDisplayed();

    // No global error overlay should be visible.
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Search — no-results state', () => {
  it('typing an unmatchable query shows the no-results state without erroring', async () => {
    await gotoSearch();

    const input = await $('[data-testid="search-input"]');
    if (!(await input.isExisting())) return;

    await input.setValue('zzz_no_such_video_zzz');

    // The page debounces the search by 300ms before firing the query.
    await browser.waitUntil(
      async () => {
        const noResults = await $('[data-testid="search-no-results"]');
        return noResults.isExisting();
      },
      { timeout: 5000, timeoutMsg: 'expected the no-results state to appear' }
    );

    const noResults = await $('[data-testid="search-no-results"]');
    await expect(noResults).toBeDisplayed();

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Search — most viewed', () => {
  it('shows a most-viewed shortcut list when watch history exists (or skips cleanly)', async () => {
    await gotoSearch();

    // Most Viewed is ranked from watch_history — empty in a fresh/no-history
    // environment, so this gracefully skips rather than requiring fixtures.
    const section = await $('[data-testid="most-viewed-section"]');
    if (!(await section.isExisting())) return;

    await expect(section).toBeDisplayed();

    const items = await $$('[data-testid="most-viewed-item"]');
    expect(items.length).toBeGreaterThan(0);

    const firstCount = await $('[data-testid="most-viewed-count"]');
    await expect(firstCount).toBeDisplayed();

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});

describe('Search — sort by most viewed', () => {
  it('toggling the Most Viewed sort re-runs the query without erroring', async () => {
    await gotoSearch();

    const input = await $('[data-testid="search-input"]');
    const sortBtn = await $('[data-testid="search-sort-most-viewed"]');
    if (!(await input.isExisting()) || !(await sortBtn.isExisting())) return;

    await input.setValue('zzz_no_such_video_zzz');
    await browser.pause(400); // let the debounced initial search settle

    await sortBtn.click();
    expect(await sortBtn.getAttribute('aria-pressed')).toBe('true');

    await browser.pause(400); // toggling re-fires doSearch()

    // Still no-results for an unmatchable term, sorted or not — the point
    // is the sort_by='Most Viewed' query path doesn't throw.
    const noResults = await $('[data-testid="search-no-results"]');
    await expect(noResults).toBeDisplayed();

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }

    // Toggle back off so state doesn't leak into later specs.
    await sortBtn.click();
  });
});

describe('Search — clearing the input', () => {
  it('the clear button empties the input and hides results', async () => {
    await gotoSearch();

    const input = await $('[data-testid="search-input"]');
    if (!(await input.isExisting())) return;

    await input.setValue('zzz_no_such_video_zzz');

    const clearBtn = await $('[data-testid="search-clear-btn"]');
    await expect(clearBtn).toBeDisplayed();
    await clearBtn.click();

    await browser.pause(150);

    const value = await input.getValue();
    expect(value).toBe('');

    const clearBtnAfter = await $('[data-testid="search-clear-btn"]');
    expect(await clearBtnAfter.isExisting()).toBe(false);
  });
});
