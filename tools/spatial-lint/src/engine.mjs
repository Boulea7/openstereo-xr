import fs from 'node:fs';
import path from 'node:path';
import { RULES } from './rules.mjs';
import { applySuppressions, discoverFiles } from './utils.mjs';
import { analyzeManifest } from './analyzers/manifest.mjs';
import { analyzeCss } from './analyzers/css.mjs';
import { analyzeWebFile } from './analyzers/web.mjs';
import { analyzeAndroidManifest, analyzeGradle, analyzeNetworkSecurityConfig } from './analyzers/android.mjs';
import { analyzeKotlin } from './analyzers/kotlin.mjs';
import {
  analyzeElf16kAlignment,
  analyzePxrcIconBackground,
  analyzeVibeLabYaml,
} from './analyzers/pxrc.mjs';

export const LINTER_VERSION = '1.0.0';

const SEVERITY_RANK = {
  error: 3,
  warning: 2,
  info: 1,
};

/**
 * Lint a single in-memory source string as if it lived at `filePath`.
 * Useful both for filesystem scanning and direct unit testing.
 *
 * @param {string} filePath
 * @param {string} source
 * @param {{ checkAssetFiles?: boolean }} [options]
 * @returns {import('./utils.mjs').Finding[]}
 */
export function lintSource(filePath, source, options = {}) {
  const base = path.basename(filePath);
  const ext = path.extname(filePath).toLowerCase();
  /** @type {import('./utils.mjs').Finding[]} */
  let findings = [];

  if (base === 'AndroidManifest.xml') {
    findings = analyzeAndroidManifest(filePath, source, options);
  } else if (ext === '.xml' && (base.includes('network_security') || source.includes('<network-security-config'))) {
    findings = analyzeNetworkSecurityConfig(filePath, source);
  } else if (base === 'build.gradle.kts' || base === 'build.gradle') {
    findings = analyzeGradle(filePath, source);
  } else if (base === 'manifest.json' || ext === '.webmanifest') {
    findings = analyzeManifest(filePath, source, options);
  } else if (ext === '.css' || ext === '.scss') {
    findings = analyzeCss(filePath, source);
  } else if (['.tsx', '.jsx', '.ts', '.js', '.html', '.htm'].includes(ext)) {
    findings = analyzeWebFile(filePath, source, options);
  } else if (base === 'vibelab.yaml' || base === 'vibelab.yml') {
    findings = analyzeVibeLabYaml(filePath, source, options);
  } else if (ext === '.kt') {
    findings = analyzeKotlin(filePath, source);
  }

  return applySuppressions(source, findings);
}

/**
 * Lint a binary file buffer (`.png` PXRC-R1001 icon background or `.so` 16 KB ELF).
 *
 * @param {string} filePath
 * @param {Buffer} buffer
 * @param {{ require1024?: boolean }} [options]
 * @returns {import('./utils.mjs').Finding[]}
 */
export function lintBinaryBuffer(filePath, buffer, options = {}) {
  const ext = path.extname(filePath).toLowerCase();
  if (ext === '.png') {
    return analyzePxrcIconBackground(filePath, buffer, options);
  }
  if (ext === '.so') {
    return analyzeElf16kAlignment(filePath, buffer);
  }
  return [];
}

/**
 * @typedef {Object} LintOptions
 * @property {string[]} [ignore]
 * @property {boolean} [strict]
 * @property {'error' | 'warning' | 'info'} [minSeverity]
 * @property {string} [cwd]
 */

/**
 * @typedef {Object} LintReport
 * @property {boolean} ok
 * @property {string} version
 * @property {string[]} targets
 * @property {number} scannedFiles
 * @property {{ errors: number, warnings: number, info: number, total: number, rulesTriggered: string[] }} summary
 * @property {import('./utils.mjs').Finding[]} findings
 */

/**
 * Lint one or more file or directory paths on disk.
 *
 * @param {string[]} targetPaths
 * @param {LintOptions} [options]
 * @returns {LintReport}
 */
export function lintPaths(targetPaths, options = {}) {
  const cwd = options.cwd ?? process.cwd();
  const minSeverity = options.minSeverity ?? 'info';
  const minRank = SEVERITY_RANK[minSeverity] ?? 1;
  const strict = Boolean(options.strict);

  const files = discoverFiles(targetPaths, { ignore: options.ignore });
  /** @type {import('./utils.mjs').Finding[]} */
  const allFindings = [];

  for (const absFile of files) {
    const ext = path.extname(absFile).toLowerCase();
    const relPath = path.relative(cwd, absFile) || absFile;
    const rawFindings =
      ext === '.png' || ext === '.so'
        ? lintBinaryBuffer(absFile, fs.readFileSync(absFile))
        : lintSource(absFile, fs.readFileSync(absFile, 'utf8'), { checkAssetFiles: true });
    for (const f of rawFindings) {
      if ((SEVERITY_RANK[f.severity] ?? 1) >= minRank) {
        allFindings.push({ ...f, file: path.relative(cwd, f.file) || relPath });
      }
    }
  }

  allFindings.sort((a, b) => {
    const fileCmp = a.file.localeCompare(b.file);
    if (fileCmp !== 0) return fileCmp;
    if (a.line !== b.line) return a.line - b.line;
    if (a.column !== b.column) return a.column - b.column;
    return a.ruleId.localeCompare(b.ruleId);
  });

  let errors = 0;
  let warnings = 0;
  let info = 0;
  const rulesTriggered = new Set();

  for (const f of allFindings) {
    rulesTriggered.add(f.ruleId);
    if (f.severity === 'error') errors++;
    else if (f.severity === 'warning') warnings++;
    else info++;
  }

  const ok = strict ? errors === 0 && warnings === 0 : errors === 0;

  return {
    ok,
    version: LINTER_VERSION,
    targets: targetPaths,
    scannedFiles: files.length,
    summary: {
      errors,
      warnings,
      info,
      total: allFindings.length,
      rulesTriggered: [...rulesTriggered].sort(),
    },
    findings: allFindings,
  };
}

/**
 * Return the full sorted rule catalog for CLI `--rules` inspection.
 */
export function listRuleCatalog() {
  return Object.values(RULES);
}
