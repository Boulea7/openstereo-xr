import fs from 'node:fs';
import path from 'node:path';
import { getRule } from './rules.mjs';

export const DEFAULT_IGNORE_DIRS = new Set([
  'node_modules',
  '.git',
  'dist',
  'build',
  '.gradle',
  '__pycache__',
  'target',
  'coverage',
  '.next',
  '.nuxt',
  'vendor',
  '.idea',
  '.vscode',
]);

/**
 * @typedef {Object} Finding
 * @property {string} ruleId
 * @property {'error' | 'warning' | 'info'} severity
 * @property {string} category
 * @property {string} file
 * @property {number} line
 * @property {number} column
 * @property {string} message
 * @property {string} [snippet]
 * @property {string} [remediation]
 */

/**
 * Create a normalized Finding object.
 * @param {{
 *   ruleId: string,
 *   file: string,
 *   line?: number,
 *   column?: number,
 *   message: string,
 *   severity?: 'error' | 'warning' | 'info',
 *   snippet?: string,
 *   remediation?: string,
 * }} params
 * @returns {Finding}
 */
export function createFinding({
  ruleId,
  file,
  line = 1,
  column = 1,
  message,
  severity,
  snippet,
  remediation,
}) {
  const def = getRule(ruleId);
  return {
    ruleId,
    severity: severity ?? def?.defaultSeverity ?? 'warning',
    category: def?.category ?? 'ergonomics',
    file,
    line: Math.max(1, line),
    column: Math.max(1, column),
    message,
    ...(snippet ? { snippet: snippet.trim().slice(0, 140) } : {}),
    remediation: remediation ?? def?.remediation ?? '',
  };
}

/**
 * Convert a 0-based string index into 1-based { line, column }.
 * @param {string} source
 * @param {number} index
 * @returns {{ line: number, column: number }}
 */
export function indexToLineCol(source, index) {
  const clamped = Math.max(0, Math.min(index, source.length));
  let line = 1;
  let lastNewline = -1;
  for (let i = 0; i < clamped; i++) {
    if (source.charCodeAt(i) === 10) {
      line++;
      lastNewline = i;
    }
  }
  return { line, column: clamped - lastNewline };
}

/**
 * Extract a trimmed source line (1-based) for diagnostic snippet display.
 * @param {string} source
 * @param {number} lineNumber
 * @returns {string}
 */
export function getLineText(source, lineNumber) {
  const lines = source.split(/\r?\n/);
  return (lines[lineNumber - 1] ?? '').trim();
}

/**
 * Parse inline suppression directives:
 * - `spatial-lint-disable-next-line RULE1, RULE2` (or bare to disable all on next line)
 * - `spatial-lint-disable-line RULE1`
 * - `spatial-lint-disable RULE1` (file-wide)
 * @param {string} source
 * @returns {{ fileDisabled: Set<string>, lineDisabled: Map<number, Set<string>> }}
 */
export function parseSuppressions(source) {
  const fileDisabled = new Set();
  /** @type {Map<number, Set<string>>} */
  const lineDisabled = new Map();
  const lines = source.split(/\r?\n/);

  const addLineRule = (lineNum, rules) => {
    if (!lineDisabled.has(lineNum)) {
      lineDisabled.set(lineNum, new Set());
    }
    const target = lineDisabled.get(lineNum);
    for (const r of rules) {
      target.add(r);
    }
  };

  const parseRuleList = raw => {
    const cleaned = raw
      .replace(/\*\/|-->$/g, '')
      .trim()
      .split(/[\s,]+/)
      .filter(tok => /^(CE-\d{3}|SP-[A-Z0-9-]+)$/.test(tok));
    return cleaned.length > 0 ? cleaned : ['*'];
  };

  for (let i = 0; i < lines.length; i++) {
    const lineNum = i + 1;
    const text = lines[i];

    const nextMatch = text.match(/spatial-lint-disable-next-line(?:\s+([^\r\n*]+))?/);
    if (nextMatch) {
      addLineRule(lineNum + 1, parseRuleList(nextMatch[1] ?? ''));
      continue;
    }

    const sameMatch = text.match(/spatial-lint-disable-line(?:\s+([^\r\n*]+))?/);
    if (sameMatch) {
      addLineRule(lineNum, parseRuleList(sameMatch[1] ?? ''));
      continue;
    }

    const fileMatch = text.match(/spatial-lint-disable(?:\s+([^\r\n*]+))?/);
    if (fileMatch) {
      for (const r of parseRuleList(fileMatch[1] ?? '')) {
        fileDisabled.add(r);
      }
    }
  }

  return { fileDisabled, lineDisabled };
}

/**
 * Filter findings against inline suppression directives.
 * @param {string} source
 * @param {Finding[]} findings
 * @returns {Finding[]}
 */
export function applySuppressions(source, findings) {
  if (findings.length === 0 || !source.includes('spatial-lint-disable')) {
    return findings;
  }
  const { fileDisabled, lineDisabled } = parseSuppressions(source);
  return findings.filter(f => {
    if (fileDisabled.has('*') || fileDisabled.has(f.ruleId)) return false;
    const onLine = lineDisabled.get(f.line);
    if (onLine && (onLine.has('*') || onLine.has(f.ruleId))) return false;
    return true;
  });
}

/**
 * Strip block comments (`/* ... *\/`) while preserving exact newline structure.
 * @param {string} source
 * @returns {string}
 */
export function stripBlockCommentsPreserveLines(source) {
  return source.replace(/\/\*[\s\S]*?\*\//g, match => match.replace(/[^\n]/g, ' '));
}

/**
 * Strip C-style line and block comments while preserving quotes and line numbers.
 * @param {string} source
 * @returns {string}
 */
export function stripCodeCommentsPreserveLines(source) {
  let out = '';
  let i = 0;
  const len = source.length;
  let inSingle = false;
  let inDouble = false;
  let inTemplate = false;

  while (i < len) {
    const ch = source[i];
    const next = source[i + 1];

    if (inSingle) {
      out += ch;
      if (ch === '\\' && i + 1 < len) {
        out += next;
        i += 2;
        continue;
      }
      if (ch === "'") inSingle = false;
      i++;
      continue;
    }

    if (inDouble) {
      out += ch;
      if (ch === '\\' && i + 1 < len) {
        out += next;
        i += 2;
        continue;
      }
      if (ch === '"') inDouble = false;
      i++;
      continue;
    }

    if (inTemplate) {
      out += ch;
      if (ch === '\\' && i + 1 < len) {
        out += next;
        i += 2;
        continue;
      }
      if (ch === '`') inTemplate = false;
      i++;
      continue;
    }

    if (ch === '/' && next === '/') {
      while (i < len && source[i] !== '\n') {
        out += ' ';
        i++;
      }
      continue;
    }

    if (ch === '/' && next === '*') {
      out += '  ';
      i += 2;
      while (i < len && !(source[i] === '*' && source[i + 1] === '/')) {
        out += source[i] === '\n' ? '\n' : ' ';
        i++;
      }
      if (i < len) {
        out += '  ';
        i += 2;
      }
      continue;
    }

    if (ch === "'") inSingle = true;
    else if (ch === '"') inDouble = true;
    else if (ch === '`') inTemplate = true;

    out += ch;
    i++;
  }

  return out;
}

/**
 * Strip XML/HTML comments while preserving newlines.
 * @param {string} source
 * @returns {string}
 */
export function stripXmlCommentsPreserveLines(source) {
  return source.replace(/<!--[\s\S]*?-->/g, match => match.replace(/[^\n]/g, ' '));
}

/**
 * Parse a CSS length value into pixels (assuming 1rem = 16px). Returns null if non-numeric or token-based.
 * @param {string} rawValue
 * @returns {number | null}
 */
export function parseCssPx(rawValue) {
  const val = rawValue.trim().toLowerCase();
  if (!val || val.includes('var(') || val.includes('calc(') || val.includes('clamp(') || val.includes('min(') || val.includes('max(')) {
    return null;
  }
  const pxMatch = val.match(/^(-?\d+(?:\.\d+)?)px$/);
  if (pxMatch) return Number.parseFloat(pxMatch[1]);
  const remMatch = val.match(/^(-?\d+(?:\.\d+)?)rem$/);
  if (remMatch) return Number.parseFloat(remMatch[1]) * 16;
  const zeroMatch = val.match(/^0$/);
  if (zeroMatch) return 0;
  return null;
}

/**
 * Parse all CSS rule blocks from a stylesheet while keeping accurate line numbers.
 * Handles nested @media / @supports wrappers without collapsing outer rules.
 * @param {string} rawCss
 * @returns {Array<{ selector: string, selectorLine: number, mediaContext: string, declarations: Array<{ prop: string, value: string, line: number, column: number }> }>}
 */
export function parseCssBlocks(rawCss) {
  const css = stripBlockCommentsPreserveLines(rawCss);
  /** @type {Array<{ selector: string, selectorLine: number, mediaContext: string, declarations: Array<{ prop: string, value: string, line: number, column: number }> }>} */
  const blocks = [];

  /**
   * @param {string} text
   * @param {number} baseOffset
   * @param {string} mediaContext
   */
  const walk = (text, baseOffset, mediaContext) => {
    let i = 0;
    const len = text.length;
    while (i < len) {
      // Skip whitespace
      while (i < len && /\s/.test(text[i])) i++;
      if (i >= len) break;

      const headerStart = i;
      let depth = 0;
      let openBrace = -1;
      let semicolon = -1;

      while (i < len) {
        const ch = text[i];
        if (ch === '{') {
          openBrace = i;
          depth = 1;
          i++;
          break;
        }
        if (ch === ';' && depth === 0) {
          semicolon = i;
          i++;
          break;
        }
        i++;
      }

      if (semicolon !== -1) {
        // Standalone at-rule like @import ...;
        continue;
      }
      if (openBrace === -1) break;

      const bodyStart = i;
      while (i < len && depth > 0) {
        if (text[i] === '{') depth++;
        else if (text[i] === '}') depth--;
        i++;
      }
      const bodyEnd = depth === 0 ? i - 1 : i;
      const header = text.slice(headerStart, openBrace).trim();
      const body = text.slice(bodyStart, bodyEnd);

      if (/^@(media|supports|layer|container|document)\b/i.test(header)) {
        const nextMedia = mediaContext ? `${mediaContext} && ${header}` : header;
        walk(body, baseOffset + bodyStart, nextMedia);
      } else if (/^@keyframes\b/i.test(header)) {
        // Ignore keyframe stops
        continue;
      } else if (header.startsWith('@')) {
        // Other at-rules like @font-face
        const { line: selectorLine } = indexToLineCol(css, baseOffset + headerStart);
        blocks.push({
          selector: header,
          selectorLine,
          mediaContext,
          declarations: parseCssDeclarations(body, css, baseOffset + bodyStart),
        });
      } else if (header) {
        const { line: selectorLine } = indexToLineCol(css, baseOffset + headerStart);
        blocks.push({
          selector: header.replace(/\s+/g, ' '),
          selectorLine,
          mediaContext,
          declarations: parseCssDeclarations(body, css, baseOffset + bodyStart),
        });
      }
    }
  };

  walk(css, 0, '');
  return blocks;
}

/**
 * Parse declarations inside a CSS rule body.
 * @param {string} body
 * @param {string} fullSource
 * @param {number} baseOffset
 * @returns {Array<{ prop: string, value: string, line: number, column: number }>}
 */
function parseCssDeclarations(body, fullSource, baseOffset) {
  /** @type {Array<{ prop: string, value: string, line: number, column: number }>} */
  const decls = [];
  let i = 0;
  const len = body.length;
  let parenDepth = 0;
  let start = 0;

  const flush = endIdx => {
    const raw = body.slice(start, endIdx);
    const colonIdx = raw.indexOf(':');
    if (colonIdx === -1) return;
    const propRaw = raw.slice(0, colonIdx);
    const prop = propRaw.trim().toLowerCase();
    const value = raw.slice(colonIdx + 1).replace(/!important\s*$/i, '').trim();
    if (!prop || !value) return;
    const leadingSpaces = raw.length - raw.trimStart().length;
    const loc = indexToLineCol(fullSource, baseOffset + start + leadingSpaces);
    decls.push({ prop, value, line: loc.line, column: loc.column });
  };

  while (i < len) {
    const ch = body[i];
    if (ch === '(') parenDepth++;
    else if (ch === ')' && parenDepth > 0) parenDepth--;
    else if (ch === ';' && parenDepth === 0) {
      flush(i);
      start = i + 1;
    }
    i++;
  }
  if (start < len) {
    flush(len);
  }

  return decls;
}

/**
 * Discover lintable files recursively under target paths.
 * @param {string[]} targetPaths
 * @param {{ ignore?: string[] }} [options]
 * @returns {string[]}
 */
export function discoverFiles(targetPaths, options = {}) {
  const extraIgnores = new Set(options.ignore ?? []);
  /** @type {string[]} */
  const results = [];
  const seen = new Set();

  const shouldIgnore = (entryName, fullPath) => {
    if (DEFAULT_IGNORE_DIRS.has(entryName)) return true;
    for (const pat of extraIgnores) {
      if (entryName === pat || fullPath.includes(`/${pat}/`) || fullPath.endsWith(`/${pat}`)) {
        return true;
      }
    }
    return false;
  };

  const isSupportedFile = (filePath, explicitFile = false) => {
    const base = path.basename(filePath);
    const ext = path.extname(filePath).toLowerCase();
    const norm = filePath.replace(/\\/g, '/');
    if (base === 'AndroidManifest.xml') return true;
    if (ext === '.xml' && (base.includes('network_security') || /\/res\/xml\/[^/]+\.xml$/i.test(norm))) return true;
    if (base === 'build.gradle.kts' || base === 'build.gradle') return true;
    if (base === 'manifest.json' || ext === '.webmanifest') return true;
    if (base === 'vibelab.yaml' || base === 'vibelab.yml') return true;
    if (ext === '.so') {
      return explicitFile || /(?:jniLibs|arm64-v8a|armeabi|libs)\//.test(norm);
    }
    if (ext === '.png') {
      return (
        explicitFile ||
        /(?:icon.*(?:bg|background)|(?:bg|background).*icon|ic_launcher_background|layer_0|layer_bg|r1001.*bg)\.png$/i.test(
          base,
        )
      );
    }
    return ['.css', '.scss', '.tsx', '.jsx', '.ts', '.js', '.html', '.htm', '.kt'].includes(ext);
  };

  const walk = (target, isRootTarget = false) => {
    const abs = path.resolve(target);
    if (!fs.existsSync(abs)) {
      throw new Error(`Target path does not exist: ${target}`);
    }
    const stat = fs.statSync(abs);
    if (stat.isFile()) {
      if (!seen.has(abs) && isSupportedFile(abs, isRootTarget)) {
        seen.add(abs);
        results.push(abs);
      }
      return;
    }
    if (!stat.isDirectory()) return;

    const entries = fs.readdirSync(abs, { withFileTypes: true }).sort((a, b) =>
      a.name.localeCompare(b.name),
    );
    for (const entry of entries) {
      const child = path.join(abs, entry.name);
      if (shouldIgnore(entry.name, child)) continue;
      if (entry.isDirectory()) {
        walk(child, false);
      } else if (entry.isFile() && isSupportedFile(child, false) && !seen.has(child)) {
        seen.add(child);
        results.push(child);
      }
    }
  };

  for (const t of targetPaths) {
    walk(t, true);
  }

  return results;
}
