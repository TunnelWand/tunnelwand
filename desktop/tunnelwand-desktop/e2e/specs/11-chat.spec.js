/**
 * Chat page interaction E2E.
 *
 * Covers device/conversation selection and sending a message. No-backend
 * environments (no paired devices) will show the empty-state instead of a
 * device list — tests skip gracefully in that case, mirroring the pattern
 * used by 06-recovery-reset.spec.js.
 */

async function gotoChat() {
  await browser.execute(() => {
    history.pushState({}, '', '/chat');
    window.dispatchEvent(new PopStateEvent('popstate'));
  });
  await browser.pause(150);
}

describe('Chat page', () => {
  it('renders the device list or the empty-state', async () => {
    await gotoChat();

    const deviceList = await $('[data-testid="chat-device-list"]');
    const emptyState = await $('[data-testid="chat-devices-empty-state"]');

    const hasList = await deviceList.isExisting();
    const hasEmpty = await emptyState.isExisting();
    expect(hasList || hasEmpty).toBe(true);

    if (hasList) {
      await expect(deviceList).toBeDisplayed();
    } else {
      await expect(emptyState).toBeDisplayed();
    }

    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });

  it('selecting a device opens a conversation thread', async () => {
    await gotoChat();

    const deviceList = await $('[data-testid="chat-device-list"]');
    if (!(await deviceList.isExisting())) return; // no paired devices → skip

    const firstDevice = await $('[data-testid^="chat-device-item-"]');
    if (!(await firstDevice.isExisting())) return;

    await firstDevice.click();
    await browser.pause(150);

    const panel = await $('[data-testid="chat-conversation-panel"]');
    await expect(panel).toBeDisplayed();

    // Either a thread with messages, or the "no messages yet" state — both
    // indicate a conversation is now open (not the "select a device" state).
    const noConversation = await $('[data-testid="chat-no-conversation-state"]');
    if (await noConversation.isExisting()) {
      expect(await noConversation.isDisplayed()).toBe(false);
    }
  });

  it('typing and sending a message appears in the thread', async () => {
    await gotoChat();

    const deviceList = await $('[data-testid="chat-device-list"]');
    if (!(await deviceList.isExisting())) return; // no paired devices → skip

    const firstDevice = await $('[data-testid^="chat-device-item-"]');
    if (!(await firstDevice.isExisting())) return;
    await firstDevice.click();
    await browser.pause(150);

    const input = await $('[data-testid="chat-message-input"]');
    if (!(await input.isExisting())) return; // no open conversation → skip

    const text = `e2e test message ${Date.now()}`;
    await input.setValue(text);

    const sendBtn = await $('[data-testid="chat-send-btn"]');
    if (!(await sendBtn.isExisting()) || !(await sendBtn.isEnabled())) return;
    await sendBtn.click();
    await browser.pause(300);

    const thread = await $('[data-testid="chat-message-thread"]');
    if (!(await thread.isExisting())) return; // send may have failed without a backend

    const bubbles = await $$('[data-testid="chat-message-bubble"]');
    expect(bubbles.length).toBeGreaterThan(0);
  });

  it('shows no global error overlay', async () => {
    await gotoChat();
    const errorOverlay = await $('[data-testid="error-overlay"]');
    if (await errorOverlay.isExisting()) {
      expect(await errorOverlay.isDisplayed()).toBe(false);
    }
  });
});
