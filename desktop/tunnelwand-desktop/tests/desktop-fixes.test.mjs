// Small pure helpers behind the Library search, the Folders dates and the
// playlist "Add videos" search. `npm test`.
import assert from 'node:assert/strict';
import { test } from 'node:test';

process.env.TZ = 'Asia/Kolkata';
const { formatChanged, parseUtc } = await import('../src/lib/utils/format.ts');
const { playerMediaType } = await import('../src/lib/utils/mediaType.ts');
const { driveForPath } = await import('../src/lib/utils/drives.ts');
const { latestOnly } = await import('../src/lib/utils/latest.ts');
const { searchSubmitPath } = await import('../src/lib/utils/search.ts');

test('Enter stays on a page that shows results as you type', () => {
  assert.equal(searchSubmitPath('goa', true), null);
  assert.equal(searchSubmitPath('', true), null);
});

test('Enter elsewhere opens the search page with the words encoded', () => {
  assert.equal(searchSubmitPath('  goa & back ', false), '/search?q=goa%20%26%20back');
  assert.equal(searchSubmitPath('   ', false), '/search');
});

test('backend times without a zone are read as UTC', () => {
  assert.equal(parseUtc('2026-12-31 20:00').toISOString(), '2026-12-31T20:00:00.000Z');
  assert.equal(parseUtc('2026-12-31 20:00:05').toISOString(), '2026-12-31T20:00:05.000Z');
  assert.equal(parseUtc('2026-12-31T20:00:00+05:30').toISOString(), '2026-12-31T14:30:00.000Z');
});

test('a file changed near midnight shows the local day', () => {
  // 20:00 UTC on 31 December is 01:30 on 1 January in India.
  assert.equal(formatChanged('2026-12-31 20:00', new Date('2027-01-05T00:00:00Z')), '1 Jan');
  assert.equal(formatChanged('2025-03-02 10:00', new Date('2027-01-05T00:00:00Z')), '2 Mar 2025');
  assert.equal(formatChanged(null), '');
  assert.equal(formatChanged('unknown'), 'unknown');
});

test('only the newest search may show its results', async () => {
  const start = latestOnly();
  const shown = [];
  let releaseOld;
  const run = async (result, wait) => {
    const isLatest = start();
    await wait;
    if (isLatest()) shown.push(result);
  };
  const old = run('old', new Promise((resolve) => (releaseOld = resolve)));
  const newer = run('new', Promise.resolve());
  await newer;
  releaseOld();
  await old;
  assert.deepEqual(shown, ['new']);
});

test('music is told apart from video by its name', () => {
  assert.equal(playerMediaType('song.MP3'), 'audio');
  assert.equal(playerMediaType('take.flac'), 'audio');
  assert.equal(playerMediaType('trip.mkv'), 'video');
  assert.equal(playerMediaType('mp3'), 'video');
});

test('a missing path only offers the drive it can be on', () => {
  const drive = (name, is_mounted = false) => ({ name, is_mounted });
  const drives = [drive('System', true), drive('Photos'), drive('USB')];
  assert.equal(driveForPath(drives, '/run/media/me/USB/a.mp4'), drives[2]);
  assert.equal(driveForPath(drives, '/media/me/Other/a.mp4'), undefined);
  const only = drive('Backup');
  assert.equal(driveForPath([drive('System', true), only], '/mnt/data'), only);
  assert.equal(driveForPath([drive('System', true)], '/media/me/USB'), undefined);
  assert.equal(driveForPath(drives, '/home/me/USB'), undefined);
});
