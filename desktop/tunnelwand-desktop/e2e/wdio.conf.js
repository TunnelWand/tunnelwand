import os from 'os';
import path from 'path';
import { spawn, spawnSync } from 'child_process';
import { fileURLToPath } from 'url';

const __dirname = fileURLToPath(new URL('.', import.meta.url));

// Path to the compiled debug binary (relative to this config file)
const application = path.resolve(__dirname, '..', 'src-tauri', 'target', 'debug', 'tunnelwand-desktop');

// tauri-driver binary installed via `cargo install tauri-driver`
const tauriDriverBin = path.resolve(os.homedir(), '.cargo', 'bin', 'tauri-driver');

let tauriDriver;
let shuttingDown = false;

function killDriver() {
  shuttingDown = true;
  tauriDriver?.kill();
}

// Ensure driver is killed even on unexpected exits
['exit', 'SIGINT', 'SIGTERM', 'SIGHUP'].forEach(sig =>
  process.on(sig, () => { try { killDriver(); } finally { process.exit(0); } })
);

export const config = {
  hostname: '127.0.0.1',
  port: 4444,

  specs: ['./specs/**/*.spec.js'],
  exclude: [],
  maxInstances: 1,

  capabilities: [
    {
      maxInstances: 1,
      browserName: 'wry',
      'tauri:options': {
        application,
        webviewOptions: {},
      },
    },
  ],

  logLevel: 'warn',
  bail: 0,
  waitforTimeout: 10000,
  connectionRetryTimeout: 120000,
  connectionRetryCount: 3,

  framework: 'mocha',
  reporters: ['spec'],
  mochaOpts: {
    ui: 'bdd',
    timeout: 30000,
  },

  // Build the debug binary before running tests
  onPrepare: () => {
    console.log('Building TunnelWand debug binary...');
    const result = spawnSync(
      'cargo',
      ['build'],
      {
        cwd: path.resolve(__dirname, '..', 'src-tauri'),
        stdio: 'inherit',
        shell: false,
      }
    );
    if (result.status !== 0) {
      throw new Error(`cargo build failed with exit code ${result.status}`);
    }
    console.log('Build complete.');
  },

  // Start tauri-driver before each WebDriver session
  beforeSession: () => {
    tauriDriver = spawn(tauriDriverBin, [], {
      stdio: [null, process.stdout, process.stderr],
    });
    tauriDriver.on('error', err => {
      console.error('tauri-driver error:', err.message);
      console.error('Make sure tauri-driver is installed: cargo install tauri-driver');
    });
    tauriDriver.on('exit', code => {
      if (!shuttingDown) {
        console.error(`tauri-driver exited unexpectedly with code ${code}`);
      }
    });
  },

  // Kill tauri-driver after each session
  afterSession: () => killDriver(),
};
