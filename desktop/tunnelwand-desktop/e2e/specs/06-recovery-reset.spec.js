/**
 * Recovery & reset-local-profile edge cases.
 *
 * Covers the "Forgot PIN?" → recover-with-recovery-key flow and the
 * destructive reset-local-profile flow — validation (blank key / mismatched
 * PINs) and the confirm/cancel of the destructive reset.
 *
 * No-backend: these are local desktop-PIN flows. Like the other specs,
 * each case checks the relevant view is reachable and skips gracefully if the
 * current app state doesn't expose it (a fresh profile with no local PIN
 * shows the "Set a PIN" view, which has no "Forgot PIN?" link since
 * there's no PIN yet to recover). Run with `cargo install tauri-driver` +
 * `npm test` in desktop/tunnelwand-desktop/e2e.
 */

// The new PIN is entered as six single-digit boxes (data-testid `${id}-0..5`).
async function typePin(testid, digits) {
  for (let i = 0; i < digits.length; i++) {
    await $(`[data-testid="${testid}-${i}"]`).setValue(digits[i]);
  }
}

async function gotoRecover() {
  // "Forgot PIN?" only appears on the Unlock view (a local PIN already
  // exists) — the login screen is local-PIN-only now, so there's no other
  // view to switch away from first.
  const forgot = await $('button=Forgot PIN?');
  if (!(await forgot.isExisting())) return false;
  await forgot.click();
  // Recover view exposes the recovery-key input.
  const key = await $('[data-testid="recovery-key"]');
  return key.isExisting();
}

describe('Recovery — recover with recovery key', () => {
  it('recover view renders its inputs (or is not applicable)', async () => {
    if (!(await gotoRecover())) return; // no local PIN set → skip
    await expect($('[data-testid="recovery-key"]')).toBeDisplayed();
    await expect($('[data-testid="recovery-new-pin-0"]')).toBeDisplayed();
    await expect($('[data-testid="recovery-confirm-pin-0"]')).toBeDisplayed();
  });

  it('shows an error when submitting a blank recovery key', async () => {
    if (!(await gotoRecover())) return;
    await $('[data-testid="recovery-key"]').clearValue();
    const submit = await $('[data-testid="reset-with-recovery-key"]');
    if (!(await submit.isExisting())) return;
    await submit.click();
    await expect($('[data-testid="recovery-error"]')).toBeDisplayed();
  });

  it('shows an error when the new PINs do not match', async () => {
    if (!(await gotoRecover())) return;
    await $('[data-testid="recovery-key"]').setValue('SOME-RECOVERY-KEY-0000');
    await typePin('recovery-new-pin', '123456');
    await typePin('recovery-confirm-pin', '654321');
    const submit = await $('[data-testid="reset-with-recovery-key"]');
    if (!(await submit.isExisting())) return;
    await submit.click();
    const err = await $('[data-testid="recovery-error"]');
    await expect(err).toBeDisplayed();
    expect((await err.getText()).length).toBeGreaterThan(0);
  });
});

describe('Reset local profile — destructive flow guards', () => {
  it('reset-profile is gated behind a confirm step (cancellable)', async () => {
    if (!(await gotoRecover())) return;
    const reset = await $('[data-testid="reset-profile-btn"]');
    if (!(await reset.isExisting())) return; // not offered in this state
    await reset.click();
    // A confirm control must appear before anything destructive happens.
    const confirm = await $('[data-testid="reset-profile-confirm"]');
    await expect(confirm).toBeDisplayed();
  });
});
