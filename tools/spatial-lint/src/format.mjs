const ANSI = {
  reset: '\x1b[0m',
  bold: '\x1b[1m',
  dim: '\x1b[2m',
  red: '\x1b[31m',
  yellow: '\x1b[33m',
  cyan: '\x1b[36m',
  green: '\x1b[32m',
};

/**
 * @param {string} text
 * @param {string} code
 * @param {boolean} useColor
 */
function paint(text, code, useColor) {
  return useColor ? `${code}${text}${ANSI.reset}` : text;
}

/**
 * Format a LintReport as machine-readable JSON.
 * @param {import('./engine.mjs').LintReport} report
 * @returns {string}
 */
export function formatJson(report) {
  return JSON.stringify(report, null, 2);
}

/**
 * Format a LintReport as a human-readable summary.
 * @param {import('./engine.mjs').LintReport} report
 * @param {{ color?: boolean }} [options]
 * @returns {string}
 */
export function formatHuman(report, options = {}) {
  const useColor = Boolean(options.color);
  /** @type {string[]} */
  const lines = [];

  lines.push(
    paint(`spatial-lint v${report.version}`, ANSI.bold, useColor) +
      paint(` — scanned ${report.scannedFiles} file(s)`, ANSI.dim, useColor),
  );

  if (report.findings.length === 0) {
    lines.push(
      paint('PASS', ANSI.green + ANSI.bold, useColor) +
        ' 0 errors, 0 warnings — PICO OS 6 Cloud Crystal & Spatial Ergonomics checks clean.',
    );
    return lines.join('\n');
  }

  /** @type {Map<string, import('./utils.mjs').Finding[]>} */
  const byFile = new Map();
  for (const f of report.findings) {
    if (!byFile.has(f.file)) byFile.set(f.file, []);
    byFile.get(f.file).push(f);
  }

  for (const [file, items] of byFile.entries()) {
    lines.push('');
    lines.push(paint(file, ANSI.bold, useColor));
    for (const f of items) {
      const sevLabel =
        f.severity === 'error'
          ? paint('error  ', ANSI.red + ANSI.bold, useColor)
          : f.severity === 'warning'
            ? paint('warning', ANSI.yellow + ANSI.bold, useColor)
            : paint('info   ', ANSI.cyan, useColor);
      const loc = paint(`${f.line}:${f.column}`, ANSI.dim, useColor);
      const rule = paint(f.ruleId, ANSI.cyan + ANSI.bold, useColor);
      lines.push(`  ${loc.padEnd(useColor ? 18 : 8)} ${sevLabel}  ${rule}  ${f.message}`);
      if (f.snippet) {
        lines.push(`    ${paint('>', ANSI.dim, useColor)} ${paint(f.snippet, ANSI.dim, useColor)}`);
      }
      if (f.remediation) {
        lines.push(`    ${paint('fix:', ANSI.green, useColor)} ${f.remediation}`);
      }
    }
  }

  lines.push('');
  const statusTag = report.ok
    ? paint('PASS', ANSI.green + ANSI.bold, useColor)
    : paint('FAIL', ANSI.red + ANSI.bold, useColor);
  lines.push(
    `${statusTag} ${report.summary.errors} error(s), ${report.summary.warnings} warning(s), ${report.summary.info} info across ${report.scannedFiles} file(s).`,
  );
  if (report.summary.rulesTriggered.length > 0) {
    lines.push(`Rules triggered: ${report.summary.rulesTriggered.join(', ')}`);
  }

  return lines.join('\n');
}

/**
 * Format the rule catalog for `--rules`.
 * @param {import('./rules.mjs').RuleDefinition[]} rules
 * @param {{ json?: boolean, color?: boolean }} [options]
 * @returns {string}
 */
export function formatRuleCatalog(rules, options = {}) {
  if (options.json) {
    return JSON.stringify({ count: rules.length, rules }, null, 2);
  }
  const useColor = Boolean(options.color);
  const lines = [
    paint(`PICO OS 6 Spatial UI Lint Rule Catalog (${rules.length} rules)`, ANSI.bold, useColor),
    '',
  ];
  for (const r of rules) {
    const id = paint(r.id.padEnd(16), ANSI.cyan + ANSI.bold, useColor);
    const sev =
      r.defaultSeverity === 'error'
        ? paint('error  ', ANSI.red, useColor)
        : paint('warning', ANSI.yellow, useColor);
    lines.push(`  ${id} ${sev}  [${r.platforms.join(',')}]  ${r.title}`);
  }
  return lines.join('\n');
}
