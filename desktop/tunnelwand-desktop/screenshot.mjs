import { chromium } from 'playwright';

const pages = [
  { name: 'dashboard', path: '/' },
  { name: 'library', path: '/library' },
  { name: 'browser', path: '/browser' },
  { name: 'screencast', path: '/screencast' },
  { name: 'chat', path: '/chat' },
  { name: 'fileshare', path: '/fileshare' },
  { name: 'settings', path: '/settings' },
  { name: 'pair', path: '/pair' },
];

const sizes = [
  { name: 'full', width: 1440, height: 900 },
  { name: 'small', width: 800, height: 600 },
];

async function run() {
  const browser = await chromium.launch({ headless: true });

  for (const size of sizes) {
    const context = await browser.newContext({
      viewport: { width: size.width, height: size.height },
    });
    const page = await context.newPage();

    for (const p of pages) {
      await page.goto(`http://localhost:1420${p.path}`, { waitUntil: 'networkidle' });
      await page.waitForTimeout(500);
      const path = `/tmp/tw-${p.name}-${size.name}.png`;
      await page.screenshot({ path, fullPage: false });
      console.log(`Saved: ${path}`);
    }

    await context.close();
  }

  await browser.close();
}

run().catch(console.error);
