import fs from 'node:fs';
import path from 'node:path';
import {
  createFinding,
  getLineText,
  indexToLineCol,
  stripCodeCommentsPreserveLines,
  stripXmlCommentsPreserveLines,
} from '../utils.mjs';
import { analyzeCss } from './css.mjs';

const INLINE_OPAQUE_BG_RE =
  /background(?:Color)?\s*:\s*['"`]\s*(?:#fff(?:fff)?|#000(?:000)?|white|black)\s*['"`]/gi;

const HTML_STYLE_OPAQUE_BG_RE =
  /style\s*=\s*["'][^"']*background(?:-color)?\s*:\s*(?:#fff(?:fff)?|#000(?:000)?|white|black)\b[^"']*["']/gi;

const TW_OPAQUE_SLAB_RE =
  /<(?:main|section|aside|header|dialog|div)\b[^>]*class(?:Name)?\s*=\s*["'{][^"'}>]*\b(bg-white|bg-black|bg-\[#(?:fff|ffffff|000|000000)\])\b(?![/])/gi;

const TW_SUB60_DIM_RE =
  /\b(?:h|w|min-h|min-w|size)-(?:([1-9]|1[0-4])\b|\[(\d+)px\])/g;

const TW_TIGHT_GAP_RE = /\b(?:gap|gap-x|gap-y|space-x|space-y)-(?:([0-3])\b|\[(\d+)px\])/g;

/**
 * Split TSX/JSX source into per-return JSX view slices so mutually exclusive early returns
 * or separate React components in one file do not falsely collide on CE-004 / CE-012.
 * Each slice retains its absolute starting character offset in `cleaned`.
 * @param {string} cleaned
 * @param {boolean} isHtml
 * @returns {Array<{ text: string, offset: number }>}
 */
function extractViewScopes(cleaned, isHtml) {
  if (isHtml) {
    return [{ text: cleaned, offset: 0 }];
  }
  const scopes = [];
  const returnRe = /\breturn\s*\(/g;
  let rm;
  while ((rm = returnRe.exec(cleaned)) !== null) {
    const openIdx = cleaned.indexOf('(', rm.index);
    let depth = 0;
    let endIdx = cleaned.length;
    for (let i = openIdx; i < cleaned.length; i++) {
      if (cleaned[i] === '(') depth++;
      else if (cleaned[i] === ')') {
        depth--;
        if (depth === 0) {
          endIdx = i;
          break;
        }
      }
    }
    scopes.push({ text: cleaned.slice(openIdx, endIdx + 1), offset: openIdx });
  }
  if (scopes.length === 0) {
    return [{ text: cleaned, offset: 0 }];
  }
  return scopes;
}

/**
 * Analyze WebSpatial React (`.tsx`, `.jsx`, `.ts`, `.js`) and HTML (`.html`, `.htm`) files.
 *
 * @param {string} filePath
 * @param {string} source
 * @param {{ checkAssetFiles?: boolean }} [options]
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeWebFile(filePath, source, options = {}) {
  const checkAssetFiles = options.checkAssetFiles !== false;
  const ext = path.extname(filePath).toLowerCase();
  const isHtml = ext === '.html' || ext === '.htm';
  const cleaned = isHtml
    ? stripXmlCommentsPreserveLines(source)
    : stripCodeCommentsPreserveLines(source);
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  // 0. Embedded <style> blocks inside HTML files
  if (isHtml) {
    const styleRegex = /<style\b[^>]*>([\s\S]*?)<\/style>/gi;
    let sm;
    while ((sm = styleRegex.exec(cleaned)) !== null) {
      const cssStartIdx = sm.index + sm[0].indexOf('>') + 1;
      const lineOffset = indexToLineCol(cleaned, cssStartIdx).line - 1;
      findings.push(
        ...analyzeCss(filePath, sm[1], {
          lineOffset,
          fullFileSource: source,
        }),
      );
    }
  }

  // 1. SP-A11Y-001: autoFocus / autofocus / mount-time .focus() virtual keyboard trap
  const autoFocusRegex = /\bautoFocus\b(?!\s*=\s*\{\s*false\s*\})|\bautofocus\b(?!\s*=\s*["']false["'])/g;
  let afm;
  while ((afm = autoFocusRegex.exec(cleaned)) !== null) {
    // Only flag inside an HTML/JSX tag context (preceded by `<` before `>`)
    const before = cleaned.slice(Math.max(0, afm.index - 240), afm.index);
    const lastOpen = before.lastIndexOf('<');
    const lastClose = before.lastIndexOf('>');
    if (lastOpen !== -1 && lastOpen > lastClose) {
      const loc = indexToLineCol(cleaned, afm.index);
      findings.push(
        createFinding({
          ruleId: 'SP-A11Y-001',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Unsolicited autoFocus / autofocus triggers a virtual keyboard ambush on PICO OS 6 panel open; let users deliberately pinch/tap to focus.',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  if (!isHtml) {
    const useEffectFocusRegex = /useEffect\s*\(\s*\(\s*\)\s*=>\s*\{[\s\S]{0,240}?\.focus\s*\(\s*\)/g;
    let efm;
    while ((efm = useEffectFocusRegex.exec(cleaned)) !== null) {
      const loc = indexToLineCol(cleaned, efm.index);
      findings.push(
        createFinding({
          ruleId: 'SP-A11Y-001',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Calling .focus() inside useEffect ambushes headset users with an unsolicited virtual keyboard; trigger focus only on explicit user interaction.',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 2. CE-001: Inline opaque #fff/#ffffff/#000 solid window slabs in JSX/HTML/Tailwind
  for (const regex of [INLINE_OPAQUE_BG_RE, HTML_STYLE_OPAQUE_BG_RE]) {
    regex.lastIndex = 0;
    let m;
    while ((m = regex.exec(cleaned)) !== null) {
      const loc = indexToLineCol(cleaned, m.index);
      findings.push(
        createFinding({
          ruleId: 'CE-001',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Inline opaque #fff/#ffffff/#000 background creates a solid slab instead of Cloud Crystal translucent glass (CE-001).',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  TW_OPAQUE_SLAB_RE.lastIndex = 0;
  let twBg;
  while ((twBg = TW_OPAQUE_SLAB_RE.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, twBg.index);
    findings.push(
      createFinding({
        ruleId: 'CE-001',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Opaque Tailwind slab class "${twBg[1]}" on spatial container breaks Cloud Crystal translucency (CE-001); use translucent glass tokens (e.g. bg-slate-900/60 + backdrop-blur).`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 3. CE-004: Dual stacked headers / competing chrome / duplicate H1 (scoped per rendered JSX return tree)
  const withoutDialogs = cleaned
    .replace(/<dialog\b[\s\S]*?<\/dialog>/gi, m => m.replace(/[^\n]/g, ' '))
    .replace(/<[a-zA-Z0-9]+\b[^>]*role\s*=\s*["']dialog["'][\s\S]*?<\/[a-zA-Z0-9]+>/gi, m =>
      m.replace(/[^\n]/g, ' '),
    );
  const viewScopes = extractViewScopes(withoutDialogs, isHtml);

  for (const scope of viewScopes) {
    const headerMatches = [...scope.text.matchAll(/<header\b/gi)];
    if (headerMatches.length >= 2) {
      const second = headerMatches[1];
      const loc = indexToLineCol(cleaned, scope.offset + second.index);
      findings.push(
        createFinding({
          ruleId: 'CE-004',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Found ${headerMatches.length} competing <header> regions in the same view (CE-004); give the active page one single header and evacuate navigation to a collapsed leading rail.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }

    const h1Matches = [...scope.text.matchAll(/<h1\b/gi)];
    if (h1Matches.length >= 2) {
      const second = h1Matches[1];
      const loc = indexToLineCol(cleaned, scope.offset + second.index);
      findings.push(
        createFinding({
          ruleId: 'CE-004',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Found ${h1Matches.length} competing <h1> titles in the same view (CE-004); keep a single primary view title.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // Also detect header immediately stacked with a second sub-header / top-bar chrome strip
  const stackedChromeRegex =
    /<\/header>\s*<(?:div|section|nav)\b[^>]*class(?:Name)?\s*=\s*["'][^"']*(?:sub-?header|secondary-?header|top-?bar|header-?bar|chrome-?bar)[^"']*["']/gi;
  let scm;
  while ((scm = stackedChromeRegex.exec(withoutDialogs)) !== null) {
    const loc = indexToLineCol(cleaned, scm.index);
    findings.push(
      createFinding({
        ruleId: 'CE-004',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Dual stacked header + secondary top-bar chrome detected (CE-004); collapse into one unified view header or compact bottom pill ornament.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 4. CE-006: Unresolved preview icon tokens or missing local delivered icons
  const previewIconRegex = /\b(?:ic_preview_[a-zA-Z0-9_]+|preview-catalog:[a-zA-Z0-9_-]+)\b/g;
  let pim;
  while ((pim = previewIconRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, pim.index);
    findings.push(
      createFinding({
        ruleId: 'CE-006',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Unresolved preview icon reference "${pim[0]}" (CE-006); ship a delivered icon asset in public/ or assets/.`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  if (checkAssetFiles && fs.existsSync(filePath)) {
    const iconHrefRegex = /<link\b[^>]*rel\s*=\s*["'][^"']*icon[^"']*["'][^>]*href\s*=\s*["']([^"']+)["']/gi;
    let ihm;
    while ((ihm = iconHrefRegex.exec(cleaned)) !== null) {
      const href = ihm[1].trim();
      if (!href || /^(https?:|data:|blob:)/i.test(href)) continue;
      const rel = href.startsWith('/') ? href.slice(1) : href;
      const baseDir = path.dirname(filePath);
      const exists = [
        path.resolve(baseDir, rel),
        path.resolve(baseDir, 'public', rel),
        path.resolve(baseDir, '..', 'public', rel),
      ].some(p => fs.existsSync(p));
      if (!exists) {
        const loc = indexToLineCol(cleaned, ihm.index);
        findings.push(
          createFinding({
            ruleId: 'CE-006',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Referenced icon "${href}" does not resolve to a delivered file (CE-006).`,
            snippet: getLineText(source, loc.line),
          }),
        );
      }
    }
  }

  // 5. CE-009: <sui-title-bar alignment="center"> instead of "center-in-bar"
  const titleBarCenterRegex = /<sui-title-bar\b[^>]*\balignment\s*=\s*["']center["']/gi;
  let tbcm;
  while ((tbcm = titleBarCenterRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, tbcm.index);
    findings.push(
      createFinding({
        ruleId: 'CE-009',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Use alignment="center-in-bar" instead of alignment="center" on <sui-title-bar> for true whole-bar centering (CE-009).',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 6. CE-010: Clickable raw <div>/<span> used as redrawn button without semantic <button>
  const divClickRegex = /<(div|span)\b([^>]*\bonClick\s*=[^>]*)>/gi;
  let dcm;
  while ((dcm = divClickRegex.exec(cleaned)) !== null) {
    const tag = dcm[1];
    const attrs = dcm[2];
    const isBackdrop =
      /class(?:Name)?\s*=\s*["'][^"']*(?:backdrop|overlay|scrim|modal-bg|dimmer)[^"']*["']/i.test(
        attrs,
      );
    const hasButtonRole = /\brole\s*=\s*["'](?:button|option|listitem|menuitem|tab|presentation)["']/i.test(
      attrs,
    );
    const looksLikeRedrawnButton =
      /class(?:Name)?\s*=\s*["'][^"']*(?:btn|button|cta|toggle|switch|tab|pill-action)[^"']*["']/i.test(
        attrs,
      );
    if (!isBackdrop && (!hasButtonRole || looksLikeRedrawnButton)) {
      const loc = indexToLineCol(cleaned, dcm.index);
      findings.push(
        createFinding({
          ruleId: 'CE-010',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Clickable <${tag}> redraws an interactive control (CE-010); use a semantic <button type="button"> or Spatial UI control so gaze-focus, keyboard, and pinch affordances work cleanly.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 7. CE-011: Dialog / modal / panel missing close/dismiss lifecycle
  const dialogMatch = /<(?:dialog|AlertDialog|AttachmentPanel|Subwindow)\b|role\s*=\s*["']dialog["']/i.exec(
    cleaned,
  );
  if (dialogMatch) {
    const hasDismissLifecycle =
      /\b(?:onClose|onDismiss|onCancel|handleClose|closeModal|closeDialog|closePanel|setOpen\(\s*false|setIsOpen\(\s*false|setShow\w*\(\s*false|Escape|dismiss)\b/i.test(
        cleaned,
      ) || />\s*(?:Close|Cancel|Done|Dismiss|关闭|取消|完成)\s*</i.test(cleaned);
    if (!hasDismissLifecycle) {
      const loc = indexToLineCol(cleaned, dialogMatch.index);
      findings.push(
        createFinding({
          ruleId: 'CE-011',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Modal / dialog / spatial panel lacks a visible close/dismiss/cancel lifecycle handler (CE-011).',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 8. CE-012: Duplicate workspace navigation or overcrowded spatial nav (>5 primary destinations)
  for (const scope of viewScopes) {
    const navBlocks = [...scope.text.matchAll(/<nav\b([^>]*)>([\s\S]*?)<\/nav>/gi)];
    const primaryNavs = navBlocks.filter(m => !/breadcrumb|pagination/i.test(m[1]));
    if (primaryNavs.length >= 2) {
      const second = primaryNavs[1];
      const loc = indexToLineCol(cleaned, scope.offset + second.index);
      findings.push(
        createFinding({
          ruleId: 'CE-012',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Found ${primaryNavs.length} competing <nav> landmarks in the same view (CE-012); consolidate into one collapsed leading vertical rail plus an optional compact bottom pill ornament.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
    for (const nav of primaryNavs) {
      const itemCount = (nav[2].match(/<(?:button|a)\b/gi) ?? []).length;
      if (itemCount > 5) {
        const loc = indexToLineCol(cleaned, scope.offset + nav.index);
        findings.push(
          createFinding({
            ruleId: 'CE-012',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Spatial navigation rail contains ${itemCount} primary items (>5 ergonomic cap, CE-012); keep <=5 top-level destinations and move secondary tools to on-demand drawers.`,
            snippet: getLineText(source, loc.line),
          }),
        );
      }
    }

    const tablistMatches = [...scope.text.matchAll(/role\s*=\s*["']tablist["']/gi)];
    if (tablistMatches.length >= 2) {
      const loc = indexToLineCol(cleaned, scope.offset + tablistMatches[1].index);
      findings.push(
        createFinding({
          ruleId: 'CE-012',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Found ${tablistMatches.length} competing role="tablist" switchers in the same view (CE-012); keep a single workspace switcher.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 9. CE-013: Repeated empty-state boilerplate or duplicate button labels in same action container
  if (/\bEmpty\b/.test(cleaned) && /\bNo (?:events|items|data|records)\b/i.test(cleaned)) {
    const m = /\bNo (?:events|items|data|records)\b/i.exec(cleaned);
    const loc = indexToLineCol(cleaned, m.index);
    findings.push(
      createFinding({
        ruleId: 'CE-013',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Repeated empty-state boilerplate ("Empty" paired with "No events/items") detected (CE-013); show contextual empty feedback once in the detail pane.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  const actionGroupRegex =
    /<(?:div|footer|nav)\b[^>]*class(?:Name)?\s*=\s*["'][^"']*(?:actions|toolbar|controls|buttons)[^"']*["'][^>]*>([\s\S]*?)<\/(?:div|footer|nav)>/gi;
  let agm;
  while ((agm = actionGroupRegex.exec(cleaned)) !== null) {
    const labels = [...agm[1].matchAll(/<button\b[^>]*>\s*([^<{][^<]{0,40}?)\s*<\/button>/gi)].map(
      x => x[1].trim().toLowerCase(),
    );
    const seen = new Set();
    for (const lbl of labels) {
      if (!lbl) continue;
      if (seen.has(lbl)) {
        const loc = indexToLineCol(cleaned, agm.index);
        findings.push(
          createFinding({
            ruleId: 'CE-013',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Duplicate action button label "${lbl}" within the same action container (CE-013).`,
            snippet: getLineText(source, loc.line),
          }),
        );
        break;
      }
      seen.add(lbl);
    }
  }

  // 10. CE-015: <sui-button text="..."> shorthand hides SDK child slot
  const suiBtnShorthandRegex = /<sui-button\b[^>]*\btext\s*=\s*["'][^"']+["']/gi;
  let sbm;
  while ((sbm = suiBtnShorthandRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, sbm.index);
    findings.push(
      createFinding({
        ruleId: 'CE-015',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          '<sui-button text="..."> hides the button label inside a shorthand attribute (CE-015); render an explicit <sui-text> child element inside <sui-button>.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 11. CE-016: Slot wrapper layout hidden inside CSS class without inline flex/gap style
  const slotClassRegex =
    /<([a-zA-Z0-9-]+)\b([^>]*\bslot\s*=\s*["'][^"']+["'][^>]*)>/gi;
  let slm;
  while ((slm = slotClassRegex.exec(cleaned)) !== null) {
    const tag = slm[1].toLowerCase();
    const attrs = slm[2];
    if (tag.startsWith('sui-')) continue;
    const hasClass = /\bclass(?:Name)?\s*=\s*["'][^"']+["']/i.test(attrs);
    const hasInlineLayout =
      /\bstyle\s*=\s*(?:["'][^"']*(?:display\s*:\s*flex|gap\s*:)[^"']*["']|\{\{[^}]*(?:display|gap)[^}]*\}\})/i.test(
        attrs,
      );
    if (hasClass && !hasInlineLayout) {
      const loc = indexToLineCol(cleaned, slm.index);
      findings.push(
        createFinding({
          ruleId: 'CE-016',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Slot wrapper <${tag} slot="..."> hides its child layout in a CSS class without inline flex/gap style (CE-016).`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 12. SP-ERG-001: Interactive elements with inline style or Tailwind dims < 60px
  const interactiveTagRegex = /<(button|a)\b([^>]*)>/gi;
  let itm;
  while ((itm = interactiveTagRegex.exec(cleaned)) !== null) {
    const attrs = itm[2];
    // Inline JSX style={{ width: 40, height: 36 }} or HTML style="height: 40px"
    const inlineDimRegex =
      /\b(?:width|height|minWidth|minHeight|min-width|min-height)\s*:\s*['"]?(\d+(?:\.\d+)?)(?:px)?['"]?/gi;
    let idm;
    while ((idm = inlineDimRegex.exec(attrs)) !== null) {
      const val = Number.parseFloat(idm[1]);
      if (val > 0 && val < 60) {
        const loc = indexToLineCol(cleaned, itm.index);
        findings.push(
          createFinding({
            ruleId: 'SP-ERG-001',
            severity: 'error',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Interactive <${itm[1]}> declares explicit sub-60px size (${val}px < 60px ergonomic minimum); use >= 60px (var(--sp-hit-min)).`,
            snippet: getLineText(source, loc.line),
          }),
        );
        break;
      }
    }

    // Tailwind classes on interactive elements (h-8..h-14 = 32px..56px < 60px)
    const classMatch = /\bclass(?:Name)?\s*=\s*["'`]([^"'`]+)["'`]/i.exec(attrs);
    if (classMatch) {
      const cls = classMatch[1];
      TW_SUB60_DIM_RE.lastIndex = 0;
      let td;
      while ((td = TW_SUB60_DIM_RE.exec(cls)) !== null) {
        const px = td[1] ? Number.parseInt(td[1], 10) * 4 : Number.parseInt(td[2], 10);
        if (px > 0 && px < 60) {
          const loc = indexToLineCol(cleaned, itm.index);
          findings.push(
            createFinding({
              ruleId: 'SP-ERG-001',
              severity: 'error',
              file: filePath,
              line: loc.line,
              column: loc.column,
              message: `Interactive <${itm[1]}> uses Tailwind size "${td[0]}" (${px}px < 60px); use min-h-[60px] min-w-[60px] or var(--sp-hit-min).`,
              snippet: getLineText(source, loc.line),
            }),
          );
          break;
        }
      }
    }
  }

  // 13. SP-ERG-002: Tight inline gap or Tailwind gap < 16px on containers holding multiple buttons
  const buttonContainerRegex = /<(div|nav|footer|section)\b([^>]*)>([\s\S]{0,1200}?)<\/\1>/gi;
  let bcm;
  while ((bcm = buttonContainerRegex.exec(cleaned)) !== null) {
    const attrs = bcm[2];
    const inner = bcm[3];
    const btnCount = (inner.match(/<(?:button|a)\b/gi) ?? []).length;
    if (btnCount < 2) continue;

    const inlineGapMatch = /\bgap\s*:\s*['"]?(\d+(?:\.\d+)?)(?:px)?['"]?/i.exec(attrs);
    if (inlineGapMatch) {
      const px = Number.parseFloat(inlineGapMatch[1]);
      if (px < 16) {
        const loc = indexToLineCol(cleaned, bcm.index);
        findings.push(
          createFinding({
            ruleId: 'SP-ERG-002',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Button group container uses inline gap ${px}px (< 16px spatial minimum); use var(--sp-gap-min, 16px).`,
            snippet: getLineText(source, loc.line),
          }),
        );
      }
    }

    // Inline flex without any gap declaration at all
    if (
      /\bdisplay\s*:\s*['"]flex['"]/i.test(attrs) &&
      !/\bgap\s*:|\bcolumnGap\s*:|\browGap\s*:|\bclass(?:Name)?\s*=/i.test(attrs)
    ) {
      const loc = indexToLineCol(cleaned, bcm.index);
      findings.push(
        createFinding({
          ruleId: 'SP-ERG-002',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Inline flex container packing multiple buttons omits a spatial gap helper (SP-ERG-002); add gap: var(--sp-gap-min, 16px).',
          snippet: getLineText(source, loc.line),
        }),
      );
    }

    const classMatch = /\bclass(?:Name)?\s*=\s*["'`]([^"'`]+)["'`]/i.exec(attrs);
    if (classMatch) {
      TW_TIGHT_GAP_RE.lastIndex = 0;
      const tg = TW_TIGHT_GAP_RE.exec(classMatch[1]);
      if (tg) {
        const px = tg[1] ? Number.parseInt(tg[1], 10) * 4 : Number.parseInt(tg[2], 10);
        if (px < 16) {
          const loc = indexToLineCol(cleaned, bcm.index);
          findings.push(
            createFinding({
              ruleId: 'SP-ERG-002',
              file: filePath,
              line: loc.line,
              column: loc.column,
              message: `Button container uses tight Tailwind spacing "${tg[0]}" (${px}px < 16px); use gap-4 (16px) or gap-6 (24px) for destructive actions.`,
              snippet: getLineText(source, loc.line),
            }),
          );
        }
      }
    }
  }

  // 14. SP-ERG-003: Hover-spam audio or navigation side effects in JSX
  const hoverAudioRegex =
    /\b(?:onMouseEnter|onMouseOver|onPointerEnter)\s*=\s*\{[^}]*(?:play\w*\(|Audio|sfx|beep|navigate\(|setActiveTab|setSelected)/gi;
  let ham;
  while ((ham = hoverAudioRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, ham.index);
    findings.push(
      createFinding({
        ruleId: 'SP-ERG-003',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Hover event triggers audio or navigation side effects (SP-ERG-003); keep gaze/hover silent and commit actions only on pinch/click.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 15. SP-WEBSPATIAL-001: WebSpatial <Ornament> / <sui-ornament> disallowed top / topFront / topBack anchors
  const ornamentTagRegex = /<(?:Ornament|sui-ornament)\b([^>]*)>/gi;
  let om;
  while ((om = ornamentTagRegex.exec(cleaned)) !== null) {
    const attrs = om[1];
    const disallowedAnchorRe =
      /\b(?:anchor|position|contentAlignment|attachmentAnchor|placement|edge)\s*=\s*(?:\{\s*)?(?:["'`](top|topFront|topBack|top-front|top-back|top_front|top_back)["'`]|[A-Za-z0-9_.]+\.(top|topFront|topBack)\b)/i;
    const am = disallowedAnchorRe.exec(attrs);
    if (am) {
      const badAnchor = am[1] || am[2];
      const loc = indexToLineCol(cleaned, om.index);
      findings.push(
        createFinding({
          ruleId: 'SP-WEBSPATIAL-001',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `WebSpatial <Ornament> anchor "${badAnchor}" is disallowed on PICO OS 6 (top/topFront/topBack collide with system chrome); use bottom, bottomLeading, bottomTrailing, leading, or trailing.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  return findings;
}
