// The Pair page's code refresh logic (src/routes/pair/pairing.ts), run by Node
// with a fake clock and a fake generate_pairing_qr. `npm test`.
import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

const {
  PairingCodeController,
  PAIRING_CODE_TTL_MS,
  classifyDevicesChange,
  fingerprintGroups,
  formatCountdown,
  formatFingerprint,
  pairingErrorText,
  retryDelayMs
} = await import('../src/routes/pair/pairing.ts');

const FP = '734b7d1d9fa09e7c9e0b6aedc7e029f78eac0220d302a0daf3ac02541fa7ba48';
const settle = () => new Promise((resolve) => setImmediate(resolve));

let clock, calls, replies, controller;

const info = (code) => ({
  qr_base64: 'data:image/png;base64,' + code,
  pairing_code: code,
  server_url: '192.168.0.192:38444',
  scheme: 'https',
  cert_sha256: FP
});

/** Each call takes the next queued reply: a code string, an Error, or a pending promise. */
function nextReply() {
  calls++;
  const r = replies.shift();
  if (r instanceof Error) return Promise.reject(r);
  if (r instanceof Promise) return r;
  return Promise.resolve(info(r ?? 'CODE-' + calls));
}

beforeEach(() => {
  clock = 1_000_000;
  calls = 0;
  replies = [];
  controller = new PairingCodeController({
    fetch: nextReply,
    describeError: (e) => String(e instanceof Error ? e.message : e),
    onChange: () => {},
    now: () => clock,
    timeoutMs: 50
  });
});

test('fingerprint is shown as 16 uppercase groups of 4', () => {
  const groups = fingerprintGroups(FP);
  assert.equal(groups.length, 16);
  assert.ok(groups.every((g) => /^[0-9A-F]{4}$/.test(g)));
  assert.equal(formatFingerprint(FP), '734B 7D1D 9FA0 9E7C 9E0B 6AED C7E0 29F7 8EAC 0220 D302 A0DA F3AC 0254 1FA7 BA48');
  // The grouped form still holds exactly the same hex, so the phone's pin is unchanged.
  assert.equal(formatFingerprint(FP).replace(/ /g, '').toLowerCase(), FP);
});

test('countdown rounds up and never goes negative', () => {
  assert.equal(formatCountdown(PAIRING_CODE_TTL_MS), '5:00');
  assert.equal(formatCountdown(61_000), '1:01');
  assert.equal(formatCountdown(59_001), '1:00');
  assert.equal(formatCountdown(1), '0:01');
  assert.equal(formatCountdown(0), '0:00');
  assert.equal(formatCountdown(-5_000), '0:00');
});

test('retry delay backs off and is capped', () => {
  assert.deepEqual([1, 2, 3, 4, 5, 6, 50].map(retryDelayMs), [5_000, 10_000, 20_000, 30_000, 60_000, 60_000, 60_000]);
});

test('the error line does not repeat itself when no reason is known', () => {
  assert.equal(pairingErrorText(''), "Couldn't create a pairing code.");
  assert.equal(pairingErrorText('TLS identity unavailable'), "Couldn't create a pairing code: TLS identity unavailable.");
  assert.equal(pairingErrorText('The request timed out. Please try again.'), "Couldn't create a pairing code: The request timed out. Please try again.");
});

test('devices-changed: new or re-activated id is a pairing; revoke and rename are not', () => {
  const dev = (id, name = 'Phone ' + id, is_revoked = false) => ({ device_id: id, device_name: name, is_revoked });
  const before = [dev('a'), dev('b', 'Phone b', true)];
  assert.equal(classifyDevicesChange(before, [dev('a'), dev('c')]), 'paired');
  assert.equal(classifyDevicesChange(before, [dev('a'), dev('b')]), 'paired', 'revoked phone paired again');
  assert.equal(classifyDevicesChange([], [dev('a')]), 'paired', 'first phone');
  assert.equal(classifyDevicesChange(before, [dev('a', 'Phone a', true), dev('b', 'Phone b', true)]), 'other', 'revoke');
  assert.equal(classifyDevicesChange([dev('a'), dev('c')], [dev('a')]), 'other', 'revoke, row gone');
  assert.equal(classifyDevicesChange(before, [dev('a', 'Kitchen'), dev('b', 'Phone b', true)]), 'other', 'rename');
  assert.equal(classifyDevicesChange([dev('a', 'x', true)], [dev('a', 'x', true)]), 'other', 'revoke all with nothing active');
  // Android keeps its device id across reinstalls, so pairing again leaves ids and names as they were.
  assert.equal(classifyDevicesChange(before, [dev('a'), dev('b', 'Phone b', true)]), 'paired-again');
});

test('first load shows a code that expires five minutes after the request', async () => {
  controller.start();
  assert.equal(controller.state.loading, 'start');
  await settle();
  assert.equal(controller.state.info.pairing_code, 'CODE-1');
  assert.equal(controller.state.expiresAt, clock + PAIRING_CODE_TTL_MS);
  assert.equal(controller.state.loading, null);
  assert.equal(controller.state.error, '');
});

test('a failure stops loading, shows the error and retries with back-off, not in a loop', async () => {
  replies = [new Error('TLS identity unavailable'), new Error('TLS identity unavailable')];
  controller.start();
  await settle();
  assert.equal(calls, 1);
  assert.equal(controller.state.loading, null, 'no endless spinner; Regenerate is enabled');
  assert.equal(controller.state.error, 'TLS identity unavailable');
  assert.equal(controller.state.retryAt, clock + 5_000);

  for (let i = 0; i < 20; i++) controller.tick();
  await settle();
  assert.equal(calls, 1, 'nothing retries before the planned time');

  clock += 5_000;
  controller.tick();
  await settle();
  assert.equal(calls, 2);
  assert.equal(controller.state.retryAt, clock + 10_000);

  clock += 10_000;
  controller.tick();
  await settle();
  assert.equal(calls, 3);
  assert.equal(controller.state.info.pairing_code, 'CODE-3');
  assert.equal(controller.state.error, '');
  assert.equal(controller.state.retryAt, 0);
});

test('Regenerate after a failure tries at once and only one request runs at a time', async () => {
  replies = [new Error('down')];
  controller.start();
  await settle();
  const a = controller.refresh('manual');
  const b = controller.refresh('manual');
  assert.equal(a, b);
  assert.equal(controller.state.loading, 'manual');
  assert.equal(controller.state.retryAt, 0, 'the planned retry is replaced by this request');
  assert.equal(await a, true);
  assert.equal(calls, 2);
});

test('an expired code is replaced automatically', async () => {
  controller.start();
  await settle();
  clock += PAIRING_CODE_TTL_MS - 1;
  controller.tick();
  await settle();
  assert.equal(calls, 1);

  clock += 1;
  controller.tick();
  assert.equal(controller.state.spent, 'expired');
  assert.equal(controller.state.loading, 'expired');
  await settle();
  assert.equal(calls, 2);
  assert.equal(controller.state.info.pairing_code, 'CODE-2');
  assert.equal(controller.state.spent, null);
  assert.equal(controller.state.expiresAt, clock + PAIRING_CODE_TTL_MS);
});

test('when replacing an expired code fails, the old code stays marked expired', async () => {
  controller.start();
  await settle();
  replies = [new Error('down')];
  clock += PAIRING_CODE_TTL_MS;
  controller.tick();
  await settle();
  assert.equal(controller.state.spent, 'expired');
  assert.equal(controller.state.error, 'down');
  assert.equal(controller.state.loading, null);
  assert.ok(controller.state.retryAt > clock);
});

test('a code that expires while a planned retry runs is marked expired at once', async () => {
  controller.start();
  await settle();
  clock += PAIRING_CODE_TTL_MS - 10_000;
  replies = [new Error('down')];
  await controller.refresh('manual');
  assert.equal(controller.state.spent, null, 'a failed Regenerate leaves the valid code usable');

  // The retry starts 5 s later and is still running when the code expires.
  let answer;
  replies = [new Promise((resolve, reject) => (answer = { resolve, reject }))];
  clock += 5_000;
  controller.tick();
  assert.equal(controller.state.loading, 'retry');
  assert.equal(controller.state.spent, null);
  clock += 5_000;
  controller.tick();
  assert.equal(controller.state.spent, 'expired', 'not left on screen as if it still worked');
  assert.equal(calls, 3, 'no second request while one runs');

  // The retry fails: the next one keeps its back-off instead of an extra "expired" request.
  answer.reject(new Error('down'));
  await settle();
  assert.equal(controller.state.retryAt, clock + 10_000);
  for (let i = 0; i < 9; i++) {
    clock += 1_000;
    controller.tick();
  }
  await settle();
  assert.equal(calls, 3);
  clock += 1_000;
  controller.tick();
  await settle();
  assert.equal(calls, 4);
  assert.equal(controller.state.spent, null);
  assert.equal(controller.state.info.pairing_code, 'CODE-4');
});

test('after sleep, a code past both its retry and expiry is covered while the retry runs', async () => {
  controller.start();
  await settle();
  replies = [new Error('down')];
  await controller.refresh('manual');
  replies = [new Promise(() => {})];
  clock += PAIRING_CODE_TTL_MS + 60_000;
  controller.tick();
  assert.equal(controller.state.spent, 'expired');
  assert.equal(controller.state.loading, 'retry');
  assert.equal(calls, 3);
});

test('setServer fetches once per running address and drops the code when it stops', async () => {
  controller.setServer('192.168.0.192:38444');
  controller.setServer('192.168.0.192:38444');
  await settle();
  assert.equal(calls, 1, 'the same address again is not a new server');
  assert.equal(controller.state.info.pairing_code, 'CODE-1');

  controller.setServer('192.168.0.200:38444');
  assert.equal(controller.state.info, null, 'the old code and certificate are gone at once');
  await settle();
  assert.equal(controller.state.info.pairing_code, 'CODE-2');

  controller.setServer(null);
  assert.equal(controller.state.info, null);
  controller.tick();
  await settle();
  assert.equal(calls, 2);

  replies = [new Error('down')];
  controller.setServer('192.168.0.200:38444');
  await settle();
  for (let i = 0; i < 50; i++) controller.setServer('192.168.0.200:38444');
  controller.tick();
  await settle();
  assert.equal(calls, 3, 'a failure is not retried by the server status repeating');
});

test('after a phone pairs, refresh reports success only when a new code arrived', async () => {
  controller.start();
  await settle();

  const replacing = controller.replaceUsedCode();
  assert.equal(controller.state.spent, 'used');
  assert.equal(controller.state.loading, 'paired');
  assert.equal(await replacing, true);
  assert.equal(controller.state.spent, null);

  replies = [new Error('down')];
  assert.equal(await controller.replaceUsedCode(), false);
  assert.equal(controller.state.spent, 'used', 'the used code is not offered again');
  assert.equal(controller.state.info.pairing_code, 'CODE-2');
});

test('a request that never answers times out instead of spinning forever', async () => {
  replies = [new Promise(() => {})];
  controller.start();
  await new Promise((resolve) => setTimeout(resolve, 80));
  assert.equal(controller.state.loading, null);
  assert.equal(controller.state.error, 'Timed out');
});

test('stopping the server clears the code and drops a late answer', async () => {
  let answer;
  replies = [new Promise((resolve) => (answer = resolve))];
  controller = new PairingCodeController({
    fetch: nextReply,
    describeError: String,
    onChange: () => {},
    now: () => clock,
    timeoutMs: 10_000
  });
  controller.start();
  controller.stop();
  answer(info('LATE'));
  await settle();
  assert.equal(controller.state.info, null);
  assert.equal(controller.state.loading, null);

  controller.start();
  await settle();
  assert.equal(controller.state.info.pairing_code, 'CODE-2', 'a restarted server gets a fresh code');
  controller.stop();
  controller.tick();
  assert.equal(await controller.refresh('manual'), false);
  assert.equal(calls, 2);
});
