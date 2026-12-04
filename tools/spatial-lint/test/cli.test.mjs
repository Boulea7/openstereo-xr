import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const CLI_PATH = path.resolve(__dirname, '..', 'cli.mjs');

/**
 * Run spatial-lint CLI as a subprocess and return { status, stdout, stderr }.
 * @param {string[]} args
 */
function execCli(args) {
  try {
    const stdout = execFileSync(process.execPath, [CLI_PATH, ...args], {
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    return { status: 0, stdout, stderr: '' };
  } catch (err) {
    return {
      status: err.status ?? 1,
      stdout: err.stdout?.toString?.() ?? '',
      stderr: err.stderr?.toString?.() ?? '',
    };
  }
}

describe('spatial-lint CLI integration', () => {
  it('supports --help, --version, and --rules (--json and human)', () => {
    const help = execCli(['--help']);
    assert.equal(help.status, 0);
    assert.match(help.stdout, /PICO OS 6 Spatial UI & Ergonomics Linter/);

    const ver = execCli(['--version']);
    assert.equal(ver.status, 0);
    assert.match(ver.stdout, /spatial-lint 1\.0\.0/);

    const rulesHuman = execCli(['--rules', '--no-color']);
    assert.equal(rulesHuman.status, 0);
    assert.match(rulesHuman.stdout, /CE-001/);
    assert.match(rulesHuman.stdout, /CE-016/);
    assert.match(rulesHuman.stdout, /SP-PXRC-R1001/);
    assert.match(rulesHuman.stdout, /SP-ANDROID-003/);
    assert.match(rulesHuman.stdout, /SP-WEBSPATIAL-001/);
    assert.match(rulesHuman.stdout, /SP-ANDROID-004/);

    const rulesJson = execCli(['--rules', '--json']);
    assert.equal(rulesJson.status, 0);
    const parsed = JSON.parse(rulesJson.stdout);
    assert.equal(parsed.count, 30);
  });

  it('outputs structured JSON and exit code 1 for violating fixtures, and exit code 0 for clean fixtures', () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'spatial-lint-cli-'));
    try {
      const badDir = path.join(tmpDir, 'bad');
      const goodDir = path.join(tmpDir, 'good');
      fs.mkdirSync(badDir);
      fs.mkdirSync(goodDir);

      fs.writeFileSync(
        path.join(badDir, 'app.webmanifest'),
        JSON.stringify({ name: 'Bad', start_url: '/', display: 'standalone' }),
      );
      fs.writeFileSync(path.join(badDir, 'styles.css'), '.window { background: #fff; }\n.btn { height: 36px; }\n');
      fs.writeFileSync(path.join(badDir, 'App.tsx'), 'export const App = () => <input autoFocus />;\n');

      const badRes = execCli(['--json', badDir]);
      assert.equal(badRes.status, 1);
      const report = JSON.parse(badRes.stdout);
      assert.equal(report.ok, false);
      assert.equal(report.scannedFiles, 3);
      assert.ok(report.summary.errors >= 4);
      assert.ok(report.summary.rulesTriggered.includes('CE-001'));
      assert.ok(report.summary.rulesTriggered.includes('SP-MANIFEST-001'));
      assert.ok(report.summary.rulesTriggered.includes('SP-A11Y-001'));
      assert.ok(report.summary.rulesTriggered.includes('SP-ERG-001'));

      const humanRes = execCli(['--no-color', badDir]);
      assert.equal(humanRes.status, 1);
      assert.match(humanRes.stdout, /FAIL/);
      assert.match(humanRes.stdout, /CE-001/);

      // Clean project fixture
      fs.writeFileSync(
        path.join(goodDir, 'app.webmanifest'),
        JSON.stringify({
          name: 'Good Spatial App',
          start_url: '/',
          display: 'standalone',
          xr_main_scene: {
            type: 'window',
            default_size: { width: 1080, height: 700 },
            world_scaling: 'dynamic',
            world_alignment: 'gravityAligned',
            baseplate_visibility: 'hidden',
          },
        }),
      );
      fs.writeFileSync(
        path.join(goodDir, 'styles.css'),
        `
          :root { --sp-hit-min: 60px; --sp-gap-min: 16px; }
          body { background: transparent; font-size: 17px; font-weight: 500; }
          .panel { background: rgba(16, 22, 36, 0.62); --xr-background-material: translucent; }
          .actions { display: flex; gap: var(--sp-gap-min); }
          .btn { min-height: var(--sp-hit-min); min-width: var(--sp-hit-min); }
        `,
      );
      fs.writeFileSync(
        path.join(goodDir, 'App.tsx'),
        `
          export function App() {
            return (
              <main className="panel">
                <header><h1>Spatial Studio</h1></header>
                <div className="actions"><button type="button" className="btn">Open</button></div>
              </main>
            );
          }
        `,
      );

      const goodRes = execCli(['--strict', '--json', goodDir]);
      assert.equal(goodRes.status, 0);
      const goodReport = JSON.parse(goodRes.stdout);
      assert.equal(goodReport.ok, true);
      assert.equal(goodReport.summary.total, 0);
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  });

  it('enforces --strict on warnings and exits with code 2 on missing paths or bad flags', () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'spatial-lint-strict-'));
    try {
      const warnFile = path.join(tmpDir, 'warn.css');
      fs.writeFileSync(warnFile, '.actions { display: flex; gap: 8px; }\n');

      // Without --strict, warnings exit 0
      const normalRes = execCli(['--json', warnFile]);
      assert.equal(normalRes.status, 0);
      assert.equal(JSON.parse(normalRes.stdout).summary.warnings, 1);

      // With --strict, warnings exit 1
      const strictRes = execCli(['--strict', '--json', warnFile]);
      assert.equal(strictRes.status, 1);
      assert.equal(JSON.parse(strictRes.stdout).ok, false);

      // --severity error hides warnings
      const errOnlyRes = execCli(['--severity', 'error', '--json', warnFile]);
      assert.equal(errOnlyRes.status, 0);
      assert.equal(JSON.parse(errOnlyRes.stdout).summary.total, 0);
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }

    const missingRes = execCli(['/nonexistent-spatial-lint-target-12345']);
    assert.equal(missingRes.status, 2);

    const unknownFlag = execCli(['--not-a-real-flag']);
    assert.equal(unknownFlag.status, 2);
  });
});
