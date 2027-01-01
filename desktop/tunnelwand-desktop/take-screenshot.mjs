#!/usr/bin/env node

/**
 * Screenshot tool for TunnelWand UI verification.
 *
 * Usage:
 *   node take-screenshot.mjs <path> [name]
 *
 * Examples:
 *   node take-screenshot.mjs /                    # → /tmp/tw-ss-home-{size}.png
 *   node take-screenshot.mjs /library             # → /tmp/tw-ss-library-{size}.png
 *   node take-screenshot.mjs /chat my-chat        # → /tmp/tw-ss-my-chat-{size}.png
 *   node take-screenshot.mjs /settings settings   # → /tmp/tw-ss-settings-{size}.png
 *
 * Outputs 3 screenshots at:
 *   /tmp/tw-ss-{name}-desktop.png   (1440x900)
 *   /tmp/tw-ss-{name}-tablet.png    (800x600)
 *   /tmp/tw-ss-{name}-mobile.png    (480x800)
 *
 * Requires: npm install -D playwright
 * Dev server must be running on http://localhost:1420
 */

import { chromium } from 'playwright';

const BASE_URL = 'http://localhost:1420';

const SIZES = [
  { name: 'desktop', width: 1440, height: 900 },
  { name: 'tablet',  width: 800,  height: 600 },
  { name: 'mobile',  width: 480,  height: 800 },
];

const routePath = process.argv[2] || '/';
const screenName = process.argv[3] || routePath.replace(/\//g, '') || 'home';

async function run() {
  // Check if dev server is running
  try {
    const res = await fetch(`${BASE_URL}/`);
    if (!res.ok) throw new Error();
  } catch {
    console.error('ERROR: Dev server not running on http://localhost:1420');
    console.error('Start it with: npx vite dev --port 1420');
    process.exit(1);
  }

  const browser = await chromium.launch({ headless: true });
  const outputs = [];

  for (const size of SIZES) {
    const context = await browser.newContext({
      viewport: { width: size.width, height: size.height },
    });
    const page = await context.newPage();

    const url = `${BASE_URL}${routePath}`;
    await page.goto(url, { waitUntil: 'networkidle' });
    await page.waitForTimeout(600);

    const filePath = `/tmp/tw-ss-${screenName}-${size.name}.png`;
    await page.screenshot({ path: filePath, fullPage: false });

    outputs.push({ size: size.name, width: size.width, height: size.height, path: filePath });
    console.log(`✓ ${size.name} (${size.width}x${size.height}) → ${filePath}`);

    await context.close();
  }

  await browser.close();

  // Print summary for easy copy-paste
  console.log('\nScreenshots saved:');
  for (const o of outputs) {
    console.log(`  ${o.path}`);
  }
}

run().catch((err) => {
  console.error('Error:', err.message);
  process.exit(1);
});
