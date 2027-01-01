// A failed action has to say so on screen.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const read = (path) => readFileSync(new URL(`../src/${path}`, import.meta.url), 'utf8');

test('a party that cannot be started is reported, not silently dropped', () => {
  for (const file of ['routes/library/+page.svelte', 'lib/components/VideoMenu.svelte']) {
    assert.match(read(file), /toast\.show\(friendlyError\(watchSession\.error,/, file);
  }
});

test('unreadable settings lock the app and say how to get back in', () => {
  const login = read('routes/login/+page.svelte');
  assert.match(login, /view = 'unreadable'/);
  // Neither creating a PIN nor skipping one is offered there.
  const screen = login.slice(login.indexOf("{:else if view === 'unreadable'}"), login.indexOf("{:else if view === 'reset-profile'}"));
  assert.doesNotMatch(screen, /handleCreate|handleGuest/);
  assert.match(login, /hasDesktopPassword\(\)\.catch\(\(\) => true\)/);
});

test('a database that cannot be opened is shown on screen', () => {
  assert.match(read('routes/+layout.svelte'), /startupError = friendlyError\(e\)/);
});

test('a slow chat thread cannot replace the one now open', () => {
  assert.match(read('routes/chat/+page.svelte'), /if \(!isLatest\(\)\) return;\s*messages = loaded;/);
});

test('settings errors are worded for people', () => {
  assert.doesNotMatch(read('routes/settings/+page.svelte'), /\w+Error = String\(e\)/);
});
