// UI halves of security fixes: a regression here reopens the finding.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';

const read = (path) => readFileSync(new URL(`../src/${path}`, import.meta.url), 'utf8');

// F40, F57, F58
test('no setting claims a second factor that does not exist', () => {
  assert.doesNotMatch(read('routes/settings/+page.svelte'), /totp-toggle|two-factor/i);
});

// F61
test('changing or removing the PIN sends the current one', () => {
  const api = read('lib/api/settings.ts');
  assert.match(api, /'set_desktop_password', \{[^}]*currentPassword/);
  assert.match(api, /'remove_desktop_password', \{ currentPassword \}/);
});

test('the audit log tells same-named devices apart', () => {
  assert.match(read('routes/auditlog/+page.svelte'), /entry\.device_id/);
});

// F76
test('signing in to an account does not unlock the desktop', () => {
  assert.doesNotMatch(read('lib/api/account.ts'), /setItem\('tw_authed'/);
  assert.match(read('routes/+layout.svelte'), /locked && sessionAuthed !== 'local'/);
});

// F95
test('locking or resetting leaves the previous screen behind', () => {
  for (const page of ['routes/login/+page.svelte', 'routes/settings/+page.svelte', 'routes/profile/+page.svelte']) {
    assert.match(read(page), /window\.location\.replace\('\/'\)/);
  }
});

// F34, F107
test('no secret is committed to the repository', () => {
  const root = new URL('../../../', import.meta.url);
  const tracked = execFileSync('git', ['ls-files'], { cwd: root, encoding: 'utf8' }).split('\n');
  assert.ok(!tracked.includes('.webui_secret_key'));
  for (const path of tracked.filter((p) => p.endsWith('.sh'))) {
    const text = readFileSync(new URL(path, root), 'utf8');
    // A token, key or secret variable must be filled from somewhere else.
    assert.doesNotMatch(text, /^\s*export \w*(TOKEN|API_KEY|SECRET)\w*=["']?[A-Za-z0-9_\-]{16,}/m, path);
  }
});

// F96: the setting must not promise to sign phones out.
test('the access key setting says what it does', () => {
  assert.doesNotMatch(read('routes/settings/+page.svelte'), /Stay signed in for/);
});

// F62
test('leaving the pairing screen withdraws its code', () => {
  assert.match(read('routes/pair/+page.svelte'), /onDestroy\([\s\S]*cancelPairingCodes\(\)/);
});
