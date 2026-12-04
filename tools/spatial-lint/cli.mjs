#!/usr/bin/env node
import process from 'node:process';
import {
  LINTER_VERSION,
  formatHuman,
  formatJson,
  formatRuleCatalog,
  lintPaths,
  listRuleCatalog,
} from './src/index.mjs';

const HELP_TEXT = `spatial-lint v${LINTER_VERSION} — PICO OS 6 Spatial UI & Ergonomics Linter

Encodes PICO Spatial UI counterexamples (CE-001..CE-016) and visionOS->PICO OS 6
ergonomics checks for WebSpatial React (src/, *.webmanifest, CSS/HTML) and
Kotlin Spatial Compose (*.kt, AndroidManifest.xml, build.gradle.kts).

Usage:
  spatial-lint [options] [paths...]

Options:
  --json                   Output structured JSON report to stdout
  --format <human|json>    Select output format (default: human)
  --strict                 Exit with code 1 if any warning or error is found
  --severity <level>       Minimum severity to report: error | warning | info (default: info)
  --ignore <name>          Additional directory or path segment to ignore (repeatable)
  --rules, --list-rules    List all encoded CE-001..CE-016 and SP-* rules
  --no-color               Disable ANSI colors (also honors NO_COLOR)
  -v, --version            Show version
  -h, --help               Show this help

Exit codes:
  0  Clean (no errors, and no warnings when --strict is set)
  1  Lint findings violate the active threshold
  2  CLI argument or target path error
`;

/**
 * Parse CLI arguments cleanly without external dependencies.
 * @param {string[]} argv
 */
function parseArgs(argv) {
  const opts = {
    json: false,
    strict: false,
    rules: false,
    help: false,
    version: false,
    noColor: Boolean(process.env.NO_COLOR),
    /** @type {'error' | 'warning' | 'info'} */
    severity: 'info',
    /** @type {string[]} */
    ignore: [],
    /** @type {string[]} */
    targets: [],
  };

  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--json') {
      opts.json = true;
    } else if (arg === '--format') {
      const val = argv[++i];
      if (val === 'json') opts.json = true;
      else if (val === 'human') opts.json = false;
      else throw new Error(`Invalid --format value "${val ?? ''}". Expected "human" or "json".`);
    } else if (arg.startsWith('--format=')) {
      const val = arg.slice('--format='.length);
      if (val === 'json') opts.json = true;
      else if (val === 'human') opts.json = false;
      else throw new Error(`Invalid --format value "${val}". Expected "human" or "json".`);
    } else if (arg === '--strict') {
      opts.strict = true;
    } else if (arg === '--rules' || arg === '--list-rules') {
      opts.rules = true;
    } else if (arg === '--no-color') {
      opts.noColor = true;
    } else if (arg === '-h' || arg === '--help') {
      opts.help = true;
    } else if (arg === '-v' || arg === '--version') {
      opts.version = true;
    } else if (arg === '--severity') {
      const val = argv[++i];
      if (val !== 'error' && val !== 'warning' && val !== 'info') {
        throw new Error(`Invalid --severity "${val ?? ''}". Expected error, warning, or info.`);
      }
      opts.severity = val;
    } else if (arg.startsWith('--severity=')) {
      const val = arg.slice('--severity='.length);
      if (val !== 'error' && val !== 'warning' && val !== 'info') {
        throw new Error(`Invalid --severity "${val}". Expected error, warning, or info.`);
      }
      opts.severity = val;
    } else if (arg === '--ignore') {
      const val = argv[++i];
      if (!val) throw new Error('Missing value for --ignore.');
      opts.ignore.push(val);
    } else if (arg.startsWith('--ignore=')) {
      opts.ignore.push(arg.slice('--ignore='.length));
    } else if (arg === '--') {
      opts.targets.push(...argv.slice(i + 1));
      break;
    } else if (arg.startsWith('-')) {
      throw new Error(`Unknown option: ${arg}`);
    } else {
      opts.targets.push(arg);
    }
  }

  return opts;
}

/**
 * Main CLI entry point.
 * @param {string[]} argv
 * @returns {number}
 */
export function runCli(argv = process.argv.slice(2)) {
  let opts;
  try {
    opts = parseArgs(argv);
  } catch (err) {
    process.stderr.write(`spatial-lint: ${err instanceof Error ? err.message : String(err)}\n`);
    return 2;
  }

  if (opts.help) {
    process.stdout.write(HELP_TEXT);
    return 0;
  }

  if (opts.version) {
    process.stdout.write(`spatial-lint ${LINTER_VERSION}\n`);
    return 0;
  }

  const useColor = !opts.noColor && !opts.json && Boolean(process.stdout.isTTY);

  if (opts.rules) {
    process.stdout.write(`${formatRuleCatalog(listRuleCatalog(), { json: opts.json, color: useColor })}\n`);
    return 0;
  }

  const targets = opts.targets.length > 0 ? opts.targets : ['.'];

  try {
    const report = lintPaths(targets, {
      ignore: opts.ignore,
      strict: opts.strict,
      minSeverity: opts.severity,
      cwd: process.cwd(),
    });
    const output = opts.json ? formatJson(report) : formatHuman(report, { color: useColor });
    process.stdout.write(`${output}\n`);
    return report.ok ? 0 : 1;
  } catch (err) {
    if (opts.json) {
      process.stdout.write(
        `${JSON.stringify(
          {
            ok: false,
            version: LINTER_VERSION,
            error: err instanceof Error ? err.message : String(err),
          },
          null,
          2,
        )}\n`,
      );
    } else {
      process.stderr.write(`spatial-lint: ${err instanceof Error ? err.message : String(err)}\n`);
    }
    return 2;
  }
}

const isDirectExecution =
  process.argv[1] && new URL(`file://${process.argv[1]}`).href === import.meta.url;

if (isDirectExecution) {
  process.exitCode = runCli();
}
