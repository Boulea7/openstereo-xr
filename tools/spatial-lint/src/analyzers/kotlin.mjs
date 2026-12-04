import {
  createFinding,
  getLineText,
  indexToLineCol,
  stripCodeCommentsPreserveLines,
} from '../utils.mjs';

/**
 * Extract balanced call arguments `(...)` starting at the opening `(` index.
 * @param {string} src
 * @param {number} openIdx
 * @returns {{ content: string, endIdx: number } | null}
 */
function extractBalancedParens(src, openIdx) {
  if (src[openIdx] !== '(') return null;
  let depth = 0;
  for (let i = openIdx; i < src.length; i++) {
    const ch = src[i];
    if (ch === '(') depth++;
    else if (ch === ')') {
      depth--;
      if (depth === 0) {
        return { content: src.slice(openIdx + 1, i), endIdx: i };
      }
    }
  }
  return null;
}

/**
 * Extract balanced braces `{...}` starting at the opening `{` index.
 * @param {string} src
 * @param {number} openIdx
 * @returns {{ content: string, endIdx: number } | null}
 */
function extractBalancedBraces(src, openIdx) {
  if (src[openIdx] !== '{') return null;
  let depth = 0;
  for (let i = openIdx; i < src.length; i++) {
    const ch = src[i];
    if (ch === '{') depth++;
    else if (ch === '}') {
      depth--;
      if (depth === 0) {
        return { content: src.slice(openIdx + 1, i), endIdx: i };
      }
    }
  }
  return null;
}

/**
 * Analyze Kotlin Spatial Compose (`*.kt`) files.
 * Skips pure non-UI utility files (no Compose / Spatial UI references).
 *
 * @param {string} filePath
 * @param {string} source
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeKotlin(filePath, source) {
  const cleaned = stripCodeCommentsPreserveLines(source);
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  const isComposeUi =
    /@Composable\b|com\.pico\.spatial\.ui\.|androidx\.compose\.|WindowContainer\s*\(|DefaultWindowContainer\s*\{|PicoTheme\s*\{/.test(
      cleaned,
    );
  if (!isComposeUi) {
    return findings;
  }

  const isPicoSpatialFile = /com\.pico\.spatial/.test(cleaned);

  // 1. CE-001: Opaque solid Color.White / Color.Black / 0xFFFFFFFF / 0xFF000000 slabs
  const opaqueBgRegex =
    /(?:\.background\s*\(\s*(?:color\s*=\s*)?|\bSurface\s*\([^)]*\bcolor\s*=\s*)(Color\.White|Color\.Black|Color\(\s*0xFF(?:FFFFFF|000000)\s*\))/gi;
  let obm;
  while ((obm = opaqueBgRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, obm.index);
    findings.push(
      createFinding({
        ruleId: 'CE-001',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Opaque solid slab "${obm[1]}" breaks Cloud Crystal translucency (CE-001); use Modifier.backgroundMaterial(...) or calibrated translucent glass surface tokens.`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // CE-001 (Volumetric unbacked 2D UI): Form.Volumetric + enableMaterialBackground = false with bare Text/Button and no local surface
  const volRegex = /\bWindowContainer\s*\(/g;
  let vm;
  while ((vm = volRegex.exec(cleaned)) !== null) {
    const openParen = cleaned.indexOf('(', vm.index);
    const args = extractBalancedParens(cleaned, openParen);
    if (!args) continue;
    const isTransparentVol =
      /Form\.Volumetric/.test(args.content) &&
      /enableMaterialBackground\s*=\s*false/.test(args.content);
    if (!isTransparentVol) continue;

    // Look for trailing lambda `{ ... }`
    let idx = args.endIdx + 1;
    while (idx < cleaned.length && /\s/.test(cleaned[idx])) idx++;
    const body = extractBalancedBraces(cleaned, idx);
    if (!body) continue;

    const has2dContent = /\b(?:Text|Button|IconButton|TextField)\s*\(/.test(body.content);
    const hasLocalBackdrop =
      /\b(?:backgroundMaterial|spatialGlassSurface|glassPanel|Surface|AttachmentPanel|\.background\s*\()/i.test(
        body.content,
      );
    if (has2dContent && !hasLocalBackdrop) {
      const loc = indexToLineCol(cleaned, vm.index);
      findings.push(
        createFinding({
          ruleId: 'CE-001',
          severity: 'warning',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Transparent Form.Volumetric container (enableMaterialBackground = false) renders 2D Text/Button without a local translucent backdrop surface (CE-001).',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 2. CE-002: Typography — thin weights & sub-14.sp sizes
  const thinWeightRegex = /\bFontWeight\.(?:Thin|ExtraLight|Light)\b|\bFontWeight\s*\(\s*(?:100|200|300|450)\s*\)/g;
  let twm;
  while ((twm = thinWeightRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, twm.index);
    findings.push(
      createFinding({
        ruleId: 'CE-002',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Unsupported thin/editorial font weight "${twm[0]}" shimmers on spatial displays (CE-002); use FontWeight.Medium or FontWeight.SemiBold.`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  const tinySpRegex = /\bfontSize\s*=\s*(\d+(?:\.\d+)?)\.sp\b/g;
  let tsm;
  while ((tsm = tinySpRegex.exec(cleaned)) !== null) {
    const sp = Number.parseFloat(tsm[1]);
    if (sp < 14) {
      const loc = indexToLineCol(cleaned, tsm.index);
      findings.push(
        createFinding({
          ruleId: 'CE-002',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `fontSize = ${sp}.sp is below the 14.sp spatial metadata floor (CE-002); use >= 17.sp for body copy and >= 14.sp for metadata.`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 3. CE-003: Mismatched column anchor alignment between header Row and body Row
  const headerRowAlign = /HeaderRow[\s\S]{0,200}?Arrangement\.spacedBy\(\s*(\d+)\.dp\s*\)/i.exec(cleaned);
  const bodyRowAlign = /(?:DayRow|DataRow|CellRow)[\s\S]{0,200}?Arrangement\.spacedBy\(\s*(\d+)\.dp\s*\)/i.exec(cleaned);
  if (headerRowAlign && bodyRowAlign && headerRowAlign[1] !== bodyRowAlign[1]) {
    const loc = indexToLineCol(cleaned, headerRowAlign.index);
    findings.push(
      createFinding({
        ruleId: 'CE-003',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Column spacing mismatch (${headerRowAlign[1]}.dp vs ${bodyRowAlign[1]}.dp) between header and data rows shifts column anchors (CE-003).`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 4. CE-004: Dual stacked TitleBars or TitleBar + TopAppBar
  const titleBars = [...cleaned.matchAll(/\bTitleBar\s*\(/g)];
  const topAppBars = [...cleaned.matchAll(/\b(?:TopAppBar|CenterAlignedTopAppBar|LargeTopAppBar|SmallTopAppBar)\s*\(/g)];
  if (titleBars.length >= 2) {
    const loc = indexToLineCol(cleaned, titleBars[1].index);
    findings.push(
      createFinding({
        ruleId: 'CE-004',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Found ${titleBars.length} competing TitleBar composables in the same file (CE-004); keep a single active view header.`,
        snippet: getLineText(source, loc.line),
      }),
    );
  } else if (titleBars.length >= 1 && topAppBars.length >= 1) {
    const loc = indexToLineCol(cleaned, topAppBars[0].index);
    findings.push(
      createFinding({
        ruleId: 'CE-004',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Stacked TitleBar + TopAppBar detected in the same screen (CE-004); use one single Spatial UI TitleBar.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 5. CE-005: Unrequested MaterialTheme replacement inside a PICO Spatial Compose file
  if (isPicoSpatialFile) {
    const matTheme = /\bMaterialTheme\s*[({]/.exec(cleaned);
    if (matTheme) {
      const loc = indexToLineCol(cleaned, matTheme.index);
      findings.push(
        createFinding({
          ruleId: 'CE-005',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'MaterialTheme(...) replaces PicoTheme Cloud Crystal defaults (CE-005); wrap spatial views in PicoTheme { ... }.',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 6. CE-008: verticalScroll inside LazyColumn or paired with wrapContentHeight
  const badScrollRegex =
    /\.verticalScroll\s*\((?:[^()]|\([^()]*\))*\)\s*(?:\.\w+\((?:[^()]|\([^()]*\))*\)\s*)*\.wrapContentHeight\b|\.wrapContentHeight\s*\((?:[^()]|\([^()]*\))*\)\s*(?:\.\w+\((?:[^()]|\([^()]*\))*\)\s*)*\.verticalScroll\b/g;
  let bsm;
  while ((bsm = badScrollRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, bsm.index);
    findings.push(
      createFinding({
        ruleId: 'CE-008',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'verticalScroll paired with unbounded wrapContentHeight prevents bounded scrolling (CE-008); bound with weight(1f) or fillMaxHeight().',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  const lazyColRegex = /\bLazyColumn\s*\(/g;
  let lcm;
  while ((lcm = lazyColRegex.exec(cleaned)) !== null) {
    const openParen = cleaned.indexOf('(', lcm.index);
    const args = extractBalancedParens(cleaned, openParen);
    if (!args) continue;
    if (/\.verticalScroll\s*\(/.test(args.content)) {
      const loc = indexToLineCol(cleaned, lcm.index);
      findings.push(
        createFinding({
          ruleId: 'CE-008',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Combining LazyColumn with Modifier.verticalScroll causes nested scroll crash / invalid scroll declaration (CE-008).',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 7. CE-010: Raw clickable Box/Row redrawing a Spatial UI button without Role.Button
  if (isPicoSpatialFile) {
    const rawClickableRegex = /\b(Box|Row)\s*\(/g;
    let rcm;
    while ((rcm = rawClickableRegex.exec(cleaned)) !== null) {
      const openParen = cleaned.indexOf('(', rcm.index);
      const args = extractBalancedParens(cleaned, openParen);
      if (!args) continue;
      if (
        /\.clickable\s*(?:\(|\{)/.test(args.content) &&
        !/Role\.Button|Role\.Tab|Role\.Switch|Role\.Checkbox|semantics/.test(args.content)
      ) {
        const loc = indexToLineCol(cleaned, rcm.index);
        findings.push(
          createFinding({
            ruleId: 'CE-010',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Raw clickable ${rcm[1]} without Role.Button/Spatial UI Button bypasses standard Spatial UI interaction states (CE-010).`,
            snippet: getLineText(source, loc.line),
          }),
        );
      }
    }
  }

  // 8. CE-011: AlertDialog / Subwindow / AttachmentPanel / ModalBottomSheet without dismiss/close path
  const modalRegex = /\b(AlertDialog|Subwindow|AttachmentPanel|ModalBottomSheet)\s*\(/g;
  let mm;
  while ((mm = modalRegex.exec(cleaned)) !== null) {
    const openParen = cleaned.indexOf('(', mm.index);
    const args = extractBalancedParens(cleaned, openParen);
    const argText = args?.content ?? '';
    let bodyText = '';
    if (args) {
      let idx = args.endIdx + 1;
      while (idx < cleaned.length && /\s/.test(cleaned[idx])) idx++;
      bodyText = extractBalancedBraces(cleaned, idx)?.content ?? '';
    }
    const combined = `${argText}\n${bodyText}`;
    const hasDismiss =
      /\b(?:onDismissRequest|onDismiss|onClose|dismissButton|Close|Cancel|Done|关闭|取消)\b/.test(
        combined,
      );
    if (!hasDismiss) {
      const loc = indexToLineCol(cleaned, mm.index);
      findings.push(
        createFinding({
          ruleId: 'CE-011',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `${mm[1]} is missing onDismissRequest or an explicit close/cancel lifecycle action (CE-011).`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 9. CE-012: Duplicate workspace navigation (SideNavigation/NavigationRail + TabBar/NavigationBar/TabRow)
  const hasSideNav = /\b(?:SideNavigation|NavigationRail)\s*[({]/.test(cleaned);
  const hasTabOrBottomNav = /\b(?:TabBar|NavigationBar|TabRow|ScrollableTabRow)\s*[({]/.test(cleaned);
  if (hasSideNav && hasTabOrBottomNav) {
    const second = /\b(?:TabBar|NavigationBar|TabRow|ScrollableTabRow)\s*[({]/.exec(cleaned);
    const loc = indexToLineCol(cleaned, second.index);
    findings.push(
      createFinding({
        ruleId: 'CE-012',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Competing SideNavigation/NavigationRail and TabBar/NavigationBar in the same screen duplicate workspace navigation (CE-012).',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 10. CE-013: Repeated empty boilerplate
  if (/"Empty"/.test(cleaned) && /"No (?:events|items|data)"/i.test(cleaned)) {
    const m = /"No (?:events|items|data)"/i.exec(cleaned);
    const loc = indexToLineCol(cleaned, m.index);
    findings.push(
      createFinding({
        ruleId: 'CE-013',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Repeated empty-state boilerplate ("Empty" + "No events/items") detected (CE-013); keep empty feedback once in the selected detail pane.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 11. CE-014: Button fill blends into dark parent surface
  const darkButtonFillRegex =
    /\bcontainerColor\s*=\s*(Color\.Black|Color\.DarkGray|Color\(\s*0xFF000000\s*\)|Color\(\s*0xFF1[0-9A-F]{5}\s*\))/gi;
  let dbf;
  while ((dbf = darkButtonFillRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, dbf.index);
    findings.push(
      createFinding({
        ruleId: 'CE-014',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `Dark button containerColor "${dbf[1]}" blends into dark Cloud Crystal panels (CE-014); use a high-contrast accent or light surface token.`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 12. SP-A11Y-001: LaunchedEffect calling requestFocus() on mount
  const launchedFocusRegex = /\bLaunchedEffect\s*\([^)]*\)\s*\{[\s\S]{0,240}?\.requestFocus\s*\(\s*\)/g;
  let lfm;
  while ((lfm = launchedFocusRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, lfm.index);
    findings.push(
      createFinding({
        ruleId: 'SP-A11Y-001',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'LaunchedEffect calls requestFocus() automatically on open (SP-A11Y-001); avoid unsolicited virtual keyboard traps on PICO OS 6.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 13. SP-ERG-001: Interactive controls with explicit size / width / height / minSize < 60.dp
  const interactiveControlRegex =
    /\b(Button|IconButton|OutlinedButton|TextButton|FilledTonalButton|FloatingActionButton|FilterChip|AssistChip|ElevatedButton)\s*\(/g;
  let icm;
  while ((icm = interactiveControlRegex.exec(cleaned)) !== null) {
    const openParen = cleaned.indexOf('(', icm.index);
    const args = extractBalancedParens(cleaned, openParen);
    if (!args) continue;

    // Inspect only the control's own arguments (excludes child Icon(Modifier.size(24.dp)) inside trailing lambda!)
    const dimRegex =
      /\.(?:size|height|width|requiredSize|requiredHeight|requiredWidth)\s*\(\s*(\d+(?:\.\d+)?)\.dp\s*\)|\b(?:minWidth|minHeight)\s*=\s*(\d+(?:\.\d+)?)\.dp\b/g;
    let dm;
    while ((dm = dimRegex.exec(args.content)) !== null) {
      const dp = Number.parseFloat(dm[1] ?? dm[2]);
      if (dp > 0 && dp < 60) {
        const loc = indexToLineCol(cleaned, openParen + 1 + dm.index);
        findings.push(
          createFinding({
            ruleId: 'SP-ERG-001',
            severity: 'error',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Interactive ${icm[1]} declares explicit ${dp}.dp hit target (< 60.dp ergonomic minimum); use SpatialTokens.HitMin (60.dp) or sizeIn(minWidth = 60.dp, minHeight = 60.dp).`,
            snippet: getLineText(source, loc.line),
          }),
        );
        break;
      }
    }
  }

  // Also check clickable modifier chains with sub-60.dp dimensions on the same Modifier expression
  const clickableSizeRegex =
    /Modifier[\s\S]{0,160}?\.(?:size|height|width)\s*\(\s*(\d+(?:\.\d+)?)\.dp\s*\)[\s\S]{0,120}?\.clickable\b|Modifier[\s\S]{0,120}?\.clickable\b[\s\S]{0,120}?\.(?:size|height|width)\s*\(\s*(\d+(?:\.\d+)?)\.dp\s*\)/g;
  let csm;
  while ((csm = clickableSizeRegex.exec(cleaned)) !== null) {
    const dp = Number.parseFloat(csm[1] ?? csm[2]);
    if (dp > 0 && dp < 60) {
      const loc = indexToLineCol(cleaned, csm.index);
      findings.push(
        createFinding({
          ruleId: 'SP-ERG-001',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `Clickable Modifier declares ${dp}.dp hit target (< 60.dp ergonomic minimum, SP-ERG-001); use SpatialTokens.HitMin (60.dp).`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // 14. SP-ERG-002: Tight button packing in Row/Column (spacedBy < 16.dp or missing spacing between sibling Buttons)
  const layoutRegex = /\b(Row|Column)\s*\(/g;
  let lm;
  while ((lm = layoutRegex.exec(cleaned)) !== null) {
    const openParen = cleaned.indexOf('(', lm.index);
    const args = extractBalancedParens(cleaned, openParen);
    if (!args) continue;

    let idx = args.endIdx + 1;
    while (idx < cleaned.length && /\s/.test(cleaned[idx])) idx++;
    const body = extractBalancedBraces(cleaned, idx);
    if (!body) continue;

    const btnMatches = body.content.match(
      /\b(?:Button|IconButton|OutlinedButton|TextButton|FilledTonalButton|FilterChip|AssistChip|ElevatedButton)\s*\(/g,
    );
    const hasInteractiveChildren = (btnMatches?.length ?? 0) >= 2;
    if (!hasInteractiveChildren) continue;

    const spacedMatch = /Arrangement\.spacedBy\s*\(\s*(\d+(?:\.\d+)?)\.dp\s*\)/.exec(args.content);
    const usesGapToken = /SpatialTokens\.(?:GapMin|DestructiveGap|SectionGap)|GapMin|DestructiveGap/.test(
      args.content,
    );
    const usesSpacer = /\bSpacer\s*\(/.test(body.content);

    if (spacedMatch) {
      const dp = Number.parseFloat(spacedMatch[1]);
      if (dp < 16) {
        const loc = indexToLineCol(cleaned, openParen + 1 + spacedMatch.index);
        findings.push(
          createFinding({
            ruleId: 'SP-ERG-002',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `${lm[1]} with interactive buttons uses Arrangement.spacedBy(${dp}.dp) (< 16.dp spatial minimum); use SpatialTokens.GapMin (16.dp) or DestructiveGap (24.dp).`,
            snippet: getLineText(source, loc.line),
          }),
        );
      }
    } else if (!usesGapToken && !usesSpacer && !/Arrangement\.SpaceBetween|Arrangement\.SpaceEvenly|Arrangement\.SpaceAround/.test(args.content)) {
      const loc = indexToLineCol(cleaned, lm.index);
      findings.push(
        createFinding({
          ruleId: 'SP-ERG-002',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message: `${lm[1]} packs multiple interactive controls without Arrangement.spacedBy(>= 16.dp) or SpatialTokens.GapMin (SP-ERG-002).`,
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  return findings;
}
