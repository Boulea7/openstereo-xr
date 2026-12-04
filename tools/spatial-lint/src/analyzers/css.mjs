import {
  createFinding,
  getLineText,
  parseCssBlocks,
  parseCssPx,
} from '../utils.mjs';

const OPAQUE_PURE_SLAB_RE =
  /^(?:#fff(?:fff)?|#000(?:000)?|white|black|rgb\(\s*255\s*[,\s]\s*255\s*[,\s]\s*255\s*\)|rgb\(\s*0\s*[,\s]\s*0\s*[,\s]\s*0\s*\)|rgba\(\s*255\s*,\s*255\s*,\s*255\s*,\s*1(?:\.0+)?\s*\)|rgba\(\s*0\s*,\s*0\s*,\s*0\s*,\s*1(?:\.0+)?\s*\))$/i;

const OPAQUE_HEX_RE = /^#(?:[0-9a-f]{3}|[0-9a-f]{6})$/i;

const DARK_BLENDING_FILL_RE =
  /^(?:#0{3}(?:0{3})?|#1[0-9a-f]{5}|#0[0-9a-f]{5}|#111|#121212|#181818|#1a1a1a|black|rgb\(\s*[0-2]?\d\s*,\s*[0-2]?\d\s*,\s*[0-3]?\d\s*\))$/i;

const ROOT_WINDOW_SELECTOR_RE =
  /(?:^|[\s,>+~])(?:html|body|main|dialog|\.shell|\.window|\.app-shell|\.workspace|\.stage|\.panel|\.card|\.modal|\.dialog|\.drawer|\.sheet|\.surface|\.popover|\.rail|\.pill|\.sidebar)(?:$|[.:#\s,>+~\[])/i;

const WINDOW_SLAB_ROOT_RE =
  /(?:^|[\s,>+~])(?:html|body|\.window|\.shell|\.app-shell|\.workspace|\.stage)(?:$|[.#\s,>+~\[])/i;

const FALLBACK_2D_SELECTOR_RE =
  /\[data-spatial=["']?false["']?\]|:not\(\.is-spatial\)|\.fallback-2d/i;

const INTERACTIVE_SUBJECT_RE =
  /(?:^|[\s>+~])(?:button|a|summary|\[role=["'](?:button|tab|menuitem)["']\]|input\[type=["'](?:button|submit|reset|checkbox|radio)["']\]|\.(?:btn|button|action|action-btn|nav-item|nav-btn|rail-item|rail-btn|pill-btn|icon-btn|chip|tab|tab-btn|control-btn|cta|trigger|close-btn|ornament-btn))(?:$|[.#:\[\s])/i;

const NON_INTERACTIVE_SUBJECT_RE =
  /(?:::(?:before|after|placeholder|selection)|(?:^|[\s>+~])(?:svg|path|circle|rect|img|picture|span|small|i|em|strong|code|\.(?:icon|glyph|dot|badge|indicator|divider|separator|ring|spinner|progress|bar|track|thumb|label|caption|meta|swatch|cursor|k|v)))(?:$|[.#:\[\s])/i;

const ACTION_CONTAINER_RE =
  /(?:^|[\s,>+~])(?:nav|\[role=["'](?:toolbar|tablist|menubar)["']\]|\.(?:actions|action-row|action-bar|toolbar|controls|buttons|button-group|btn-group|nav|nav-list|rail|rail-nav|pill|pill-actions|tabs|tab-bar|ornament|ornament-actions|destructive|danger-actions|confirm-actions)|\[data-destructive\])(?:$|[.#:\[\s,>+~])/i;

const DESTRUCTIVE_CONTAINER_RE =
  /(?:\.(?:destructive|danger-actions|confirm-actions)|\[data-destructive\])/i;

const BODY_TEXT_SELECTOR_RE =
  /(?:^|[\s,>+~])(?:body|p|\.(?:body|body-text|reading|prose|copy|lead))(?:$|[.#:\[\s,>+~])/i;

const DECORATIVE_TEXT_EXEMPT_RE =
  /(?:^|[\s,>+~])(?:\.(?:sr-only|visually-hidden|visuallyhidden|kbd-hint|micro-tick))(?:$|[.#:\[\s,>+~])/i;

const LAYOUT_SHIFT_HOVER_PROPS = new Set([
  'width',
  'height',
  'min-width',
  'min-height',
  'max-width',
  'max-height',
  'padding',
  'padding-top',
  'padding-bottom',
  'padding-left',
  'padding-right',
  'margin',
  'margin-top',
  'margin-bottom',
  'margin-left',
  'margin-right',
  'font-size',
  'display',
]);

/**
 * Extract the trailing compound selector for each comma-separated selector branch.
 * @param {string} selector
 * @returns {string[]}
 */
function selectorSubjects(selector) {
  return selector
    .split(',')
    .map(part => {
      const trimmed = part.trim();
      const tokens = trimmed.split(/[\s>+~]+/).filter(Boolean);
      return tokens[tokens.length - 1] ?? '';
    })
    .filter(Boolean);
}

/**
 * Analyze a CSS stylesheet (or embedded HTML `<style>` block).
 *
 * @param {string} filePath
 * @param {string} source
 * @param {{ lineOffset?: number, fullFileSource?: string }} [options]
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeCss(filePath, source, options = {}) {
  const lineOffset = options.lineOffset ?? 0;
  const snippetSource = options.fullFileSource ?? source;
  const blocks = parseCssBlocks(source);
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  /** @type {Array<{ selector: string, gridCols: string, gap: string, align: string, line: number }>} */
  const headerGrids = [];
  /** @type {Array<{ selector: string, gridCols: string, gap: string, align: string, line: number }>} */
  const bodyGrids = [];
  let hasMultiColumnGrid = false;

  for (const block of blocks) {
    const sel = block.selector;
    const subjects = selectorSubjects(sel);
    const declMap = new Map();
    for (const d of block.declarations) {
      declMap.set(d.prop, d);
    }

    const absLine = line => line + lineOffset;
    const isHighContrastMedia = /prefers-contrast\s*:\s*more|forced-colors/i.test(block.mediaContext);
    const is2DFallbackMedia =
      /@supports\s+not\b/i.test(block.mediaContext) || FALLBACK_2D_SELECTOR_RE.test(sel);

    const gridColsDecl = declMap.get('grid-template-columns');
    if (gridColsDecl) {
      const val = gridColsDecl.value;
      const isMulti =
        /repeat\(\s*(?:[2-9]|\d{2,})\s*,/i.test(val) ||
        val.trim().split(/\s+/).length >= 2;
      if (isMulti) {
        hasMultiColumnGrid = true;
      }
      const gapVal = (declMap.get('gap') ?? declMap.get('column-gap'))?.value ?? '';
      const alignVal = (declMap.get('text-align') ?? declMap.get('justify-items'))?.value ?? '';
      if (/(?:header|thead|weekday|col-head|columns-head)/i.test(sel)) {
        headerGrids.push({
          selector: sel,
          gridCols: val,
          gap: gapVal,
          align: alignVal,
          line: absLine(gridColsDecl.line),
        });
      } else if (/(?:body|tbody|days|rows|cells|grid-items)/i.test(sel)) {
        bodyGrids.push({
          selector: sel,
          gridCols: val,
          gap: gapVal,
          align: alignVal,
          line: absLine(gridColsDecl.line),
        });
      }
    }

    // CE-001: Opaque solid window slabs (#fff/#ffffff/#000/white/black) & stacked backgrounds
    const bgDecl = declMap.get('background-color') ?? declMap.get('background');
    const xrMatDecl = declMap.get('--xr-background-material');
    const isButtonLike = subjects.some(s => INTERACTIVE_SUBJECT_RE.test(s));
    const isExemptUtility = subjects.every(s => NON_INTERACTIVE_SUBJECT_RE.test(s));

    if (bgDecl && !isHighContrastMedia && !isExemptUtility) {
      const val = bgDecl.value.trim();
      const firstToken = val.split(/\s+/)[0];
      const isPureOpaque = OPAQUE_PURE_SLAB_RE.test(val) || OPAQUE_PURE_SLAB_RE.test(firstToken);
      const isSurfaceSel = ROOT_WINDOW_SELECTOR_RE.test(sel);
      const isWindowRootSel = WINDOW_SLAB_ROOT_RE.test(sel);

      if (isPureOpaque && !isButtonLike) {
        findings.push(
          createFinding({
            ruleId: 'CE-001',
            severity: isSurfaceSel ? 'error' : 'warning',
            file: filePath,
            line: absLine(bgDecl.line),
            column: bgDecl.column,
            message: `Opaque solid slab "${bgDecl.prop}: ${val}" on "${sel}" breaks Cloud Crystal translucency; use calibrated frosted glass (--xr-background-material: translucent/transparent + rgba/color-mix).`,
            snippet: getLineText(snippetSource, absLine(bgDecl.line)),
          }),
        );
      } else if (
        isWindowRootSel &&
        !is2DFallbackMedia &&
        OPAQUE_HEX_RE.test(firstToken) &&
        (!xrMatDecl || /^(none|opaque)$/i.test(xrMatDecl.value.trim()))
      ) {
        findings.push(
          createFinding({
            ruleId: 'CE-001',
            severity: 'error',
            file: filePath,
            line: absLine(bgDecl.line),
            column: bgDecl.column,
            message: `Opaque solid hex background "${val}" on window container "${sel}" creates a heavy 2D slab in PICO OS 6 Shared Space; use transparent root + Cloud Crystal glass tokens.`,
            snippet: getLineText(snippetSource, absLine(bgDecl.line)),
          }),
        );
      }

      // Nested filled container anti-pattern (e.g., .section .list .item or .card .card with opaque fill)
      if (
        /(?:\.(?:card|panel|surface|window)\s+\.(?:card|panel|surface)|\.section\s+\.list\s+\.item)/i.test(sel) &&
        !/^(?:transparent|none|inherit)$/i.test(val)
      ) {
        findings.push(
          createFinding({
            ruleId: 'CE-001',
            severity: 'warning',
            file: filePath,
            line: absLine(bgDecl.line),
            column: bgDecl.column,
            message: `Nested filled background on "${sel}" risks redundant stacked slabs (CE-001); group outer layers through spacing and keep a single calibrated surface.`,
            snippet: getLineText(snippetSource, absLine(bgDecl.line)),
          }),
        );
      }
    }

    // CE-002: Typography — thin weights (100-300), editorial weight 450, tiny sizes
    const fwDecl = declMap.get('font-weight');
    if (fwDecl) {
      const fwVal = fwDecl.value.trim().toLowerCase();
      if (/^(?:100|200|300|450|lighter)$/.test(fwVal)) {
        findings.push(
          createFinding({
            ruleId: 'CE-002',
            file: filePath,
            line: absLine(fwDecl.line),
            column: fwDecl.column,
            message: `Font weight "${fwVal}" on "${sel}" shimmers or bypasses PICO Spatial typography roles; use Medium (500) or Semibold (600) for calm headset legibility.`,
            snippet: getLineText(snippetSource, absLine(fwDecl.line)),
          }),
        );
      }
    }

    const fsDecl = declMap.get('font-size');
    if (fsDecl && !DECORATIVE_TEXT_EXEMPT_RE.test(sel)) {
      const px = parseCssPx(fsDecl.value);
      if (px !== null && px > 0) {
        if (px < 14) {
          findings.push(
            createFinding({
              ruleId: 'CE-002',
              file: filePath,
              line: absLine(fsDecl.line),
              column: fsDecl.column,
              message: `Font size "${fsDecl.value}" (${px}px) on "${sel}" is below the 14px spatial metadata floor; use >=17px for body copy and >=14px for metadata.`,
              snippet: getLineText(snippetSource, absLine(fsDecl.line)),
            }),
          );
        } else if (px < 17 && BODY_TEXT_SELECTOR_RE.test(sel)) {
          findings.push(
            createFinding({
              ruleId: 'CE-002',
              file: filePath,
              line: absLine(fsDecl.line),
              column: fsDecl.column,
              message: `Body typography "${fsDecl.value}" (${px}px) on "${sel}" is below the 17px visionOS/PICO OS 6 arm's-length reading threshold.`,
              snippet: getLineText(snippetSource, absLine(fsDecl.line)),
            }),
          );
        }
      }
    }

    // CE-005: Unrequested global category color theme replacement
    if (
      /^(?:\*|button,\s*h1|h1,\s*button)$/i.test(sel.trim()) &&
      bgDecl &&
      /^(?:orange|red|yellow|magenta|lime|cyan|#ff|#f0)/i.test(bgDecl.value.trim())
    ) {
      findings.push(
        createFinding({
          ruleId: 'CE-005',
          file: filePath,
          line: absLine(bgDecl.line),
          column: bgDecl.column,
          message: `Global category color "${bgDecl.value}" on "${sel}" replaces system theme chrome (CE-005); scope category hues to semantic badges/events.`,
          snippet: getLineText(snippetSource, absLine(bgDecl.line)),
        }),
      );
    }

    // CE-007: Full-width banner confined to one grid column
    if (
      /(?:^|[\s,>+~])\.(?:banner|hero-banner|full-banner)(?:$|[.#:\[\s,>+~])/i.test(sel) &&
      declMap.has('width') &&
      declMap.get('width').value.trim() === '100%' &&
      !declMap.has('grid-column')
    ) {
      const wDecl = declMap.get('width');
      if (hasMultiColumnGrid) {
        findings.push(
          createFinding({
            ruleId: 'CE-007',
            file: filePath,
            line: absLine(wDecl.line),
            column: wDecl.column,
            message: `Full-width banner "${sel}" inside a stylesheet with multi-column grids is missing "grid-column: 1 / -1" (CE-007).`,
            snippet: getLineText(snippetSource, absLine(wDecl.line)),
          }),
        );
      }
    }

    // CE-008: Overflow declared without bounded flex min-height: 0, or forced overflow: scroll
    const ovDecl = declMap.get('overflow-y') ?? declMap.get('overflow');
    if (ovDecl) {
      const ovVal = ovDecl.value.trim().toLowerCase();
      const flexDecl = declMap.get('flex') ?? declMap.get('flex-grow');
      const hasFlexGrow =
        flexDecl && (/^1\b/.test(flexDecl.value.trim()) || /^\d+\s+1\b/.test(flexDecl.value.trim()));
      const minH = declMap.get('min-height');
      const hasBoundedMinH = minH && parseCssPx(minH.value) === 0;
      const hasMaxH = declMap.has('max-height') || declMap.has('height');

      if ((ovVal === 'auto' || ovVal === 'scroll') && hasFlexGrow && !hasBoundedMinH && !hasMaxH) {
        findings.push(
          createFinding({
            ruleId: 'CE-008',
            severity: 'error',
            file: filePath,
            line: absLine(ovDecl.line),
            column: ovDecl.column,
            message: `Flex scroll container "${sel}" declares "${ovDecl.prop}: ${ovVal}" with "${flexDecl.prop}: ${flexDecl.value}" but omits "min-height: 0" (CE-008: content clips instead of scrolling).`,
            snippet: getLineText(snippetSource, absLine(ovDecl.line)),
          }),
        );
      } else if (ovVal === 'scroll') {
        findings.push(
          createFinding({
            ruleId: 'CE-008',
            severity: 'warning',
            file: filePath,
            line: absLine(ovDecl.line),
            column: ovDecl.column,
            message: `"${ovDecl.prop}: scroll" on "${sel}" forces scroll bars even on non-scrollable regions (CE-008); use "overflow-y: auto" with bounded "min-height: 0".`,
            snippet: getLineText(snippetSource, absLine(ovDecl.line)),
          }),
        );
      }
    }

    // CE-009: Centered title container with start-aligned flex content
    if (/(?:title-?bar|header-?title|bar-?title)/i.test(sel)) {
      const isFlex = declMap.get('display')?.value.trim() === 'flex';
      const isFullWidth = declMap.get('width')?.value.trim() === '100%';
      const hasTextCenter = declMap.get('text-align')?.value.trim() === 'center';
      const hasJustifyCenter = /center/.test(declMap.get('justify-content')?.value ?? '');
      if (isFlex && isFullWidth && hasTextCenter && !hasJustifyCenter) {
        const ref = declMap.get('text-align');
        findings.push(
          createFinding({
            ruleId: 'CE-009',
            file: filePath,
            line: absLine(ref.line),
            column: ref.column,
            message: `Full-width flex title container "${sel}" sets "text-align: center" without "justify-content: center" (CE-009: title renders start-aligned).`,
            snippet: getLineText(snippetSource, absLine(ref.line)),
          }),
        );
      }
    }

    // CE-014: Primary / action button blends into dark parent surface
    if (isButtonLike && !isExemptUtility) {
      const borderDecl = declMap.get('border') ?? declMap.get('border-color');
      const hasVisibleBorder =
        borderDecl && !/^(?:none|0|transparent)$/i.test(borderDecl.value.trim());
      if (bgDecl) {
        const bgVal = bgDecl.value.trim();
        const isPrimary = /(?:\.primary|\.cta|\[data-primary\])/i.test(sel);
        if (DARK_BLENDING_FILL_RE.test(bgVal) && !hasVisibleBorder) {
          findings.push(
            createFinding({
              ruleId: 'CE-014',
              file: filePath,
              line: absLine(bgDecl.line),
              column: bgDecl.column,
              message: `Dark action fill "${bgVal}" on "${sel}" without a contrasting border or surface token blends into dark spatial panels (CE-014).`,
              snippet: getLineText(snippetSource, absLine(bgDecl.line)),
            }),
          );
        } else if (isPrimary && /^transparent$/i.test(bgVal) && !hasVisibleBorder) {
          findings.push(
            createFinding({
              ruleId: 'CE-014',
              file: filePath,
              line: absLine(bgDecl.line),
              column: bgDecl.column,
              message: `Primary action "${sel}" is transparent with no border (CE-014); give primary CTAs a distinct high-contrast fill or calibrated glass boundary.`,
              snippet: getLineText(snippetSource, absLine(bgDecl.line)),
            }),
          );
        }
      }
    }

    // SP-ERG-001: Interactive hit target < 60px
    if (isButtonLike && !isExemptUtility && !sel.includes(':hover')) {
      const minH = declMap.get('min-height');
      const minW = declMap.get('min-width');
      const hasTokenMinH = minH && /var\(--sp-hit-min/i.test(minH.value);
      const hasTokenMinW = minW && /var\(--sp-hit-min/i.test(minW.value);

      for (const prop of ['height', 'min-height', 'width', 'min-width']) {
        const d = declMap.get(prop);
        if (!d) continue;
        if ((prop === 'height' || prop === 'min-height') && hasTokenMinH) continue;
        if ((prop === 'width' || prop === 'min-width') && hasTokenMinW) continue;
        const px = parseCssPx(d.value);
        if (px !== null && px > 0 && px < 60) {
          findings.push(
            createFinding({
              ruleId: 'SP-ERG-001',
              severity: 'error',
              file: filePath,
              line: absLine(d.line),
              column: d.column,
              message: `Interactive target "${sel}" declares "${prop}: ${d.value}" (${px}px < 60px ergonomic minimum); use min-width/min-height >= var(--sp-hit-min, 60px).`,
              snippet: getLineText(snippetSource, absLine(d.line)),
            }),
          );
        }
      }
    }

    // SP-ERG-002: Tight button/nav packing (< 16px, or < 24px for destructive groups)
    if (ACTION_CONTAINER_RE.test(sel) && !isExemptUtility) {
      const isDestructive = DESTRUCTIVE_CONTAINER_RE.test(sel);
      const minGap = isDestructive ? 24 : 16;
      const gapDecl = declMap.get('gap') ?? declMap.get('column-gap') ?? declMap.get('row-gap');
      if (gapDecl) {
        const parts = gapDecl.value.trim().split(/\s+/);
        for (const token of parts) {
          const px = parseCssPx(token);
          if (px !== null && px < minGap) {
            findings.push(
              createFinding({
                ruleId: 'SP-ERG-002',
                file: filePath,
                line: absLine(gapDecl.line),
                column: gapDecl.column,
                message: isDestructive
                  ? `Destructive action container "${sel}" declares "${gapDecl.prop}: ${gapDecl.value}" (< 24px); use var(--sp-destructive-gap, 24px) to prevent accidental pinches.`
                  : `Interactive container "${sel}" declares "${gapDecl.prop}: ${gapDecl.value}" (${px}px < 16px); use var(--sp-gap-min, 16px) to avoid gaze-pinch mis-taps.`,
                snippet: getLineText(snippetSource, absLine(gapDecl.line)),
              }),
            );
            break;
          }
        }
      }
    }

    // SP-ERG-003: Hover-spam layout shift / excessive scale jump
    if (/:hover\b/i.test(sel)) {
      let flaggedLayout = false;
      for (const d of block.declarations) {
        if (!flaggedLayout && LAYOUT_SHIFT_HOVER_PROPS.has(d.prop)) {
          flaggedLayout = true;
          findings.push(
            createFinding({
              ruleId: 'SP-ERG-003',
              file: filePath,
              line: absLine(d.line),
              column: d.column,
              message: `Layout-shifting property "${d.prop}: ${d.value}" inside "${sel}" causes gaze/pointer jitter (SP-ERG-003); limit hover feedback to non-layout specular/tint highlights.`,
              snippet: getLineText(snippetSource, absLine(d.line)),
            }),
          );
          continue;
        }
        if (d.prop === 'transform') {
          const scaleMatch = d.value.match(/scale(?:3d|X|Y)?\(\s*([\d.]+)/i);
          if (scaleMatch && Number.parseFloat(scaleMatch[1]) > 1.06) {
            findings.push(
              createFinding({
                ruleId: 'SP-ERG-003',
                file: filePath,
                line: absLine(d.line),
                column: d.column,
                message: `Aggressive hover scale "${d.value}" inside "${sel}" causes spatial saccade jump (SP-ERG-003); keep subtle highlights <= 1.04 or specular-only.`,
                snippet: getLineText(snippetSource, absLine(d.line)),
              }),
            );
          }
        }
      }
    }
  }

  // CE-003: Cross-check header grid vs body grid anchors
  if (headerGrids.length > 0 && bodyGrids.length > 0) {
    const h = headerGrids[0];
    const b = bodyGrids[0];
    if (
      h.gridCols !== b.gridCols ||
      (h.gap && b.gap && h.gap !== b.gap) ||
      (h.align && b.align && h.align !== b.align)
    ) {
      findings.push(
        createFinding({
          ruleId: 'CE-003',
          file: filePath,
          line: h.line,
          message: `Column anchor mismatch between "${h.selector}" (${h.gridCols}${h.align ? `, ${h.align}` : ''}) and "${b.selector}" (${b.gridCols}${b.align ? `, ${b.align}` : ''}) (CE-003).`,
          snippet: getLineText(snippetSource, h.line),
        }),
      );
    }
  }

  return findings;
}
