/**
 * Complete rule catalog for PICO OS 6 Spatial UI Counterexamples (CE-001..CE-016)
 * and visionOS -> PICO OS 6 Spatial Ergonomics / Platform Manifest checks (SP-*).
 */

/**
 * @typedef {'error' | 'warning' | 'info'} Severity
 * @typedef {'webspatial' | 'css' | 'manifest' | 'compose' | 'android' | 'gradle'} Platform
 * @typedef {Object} RuleDefinition
 * @property {string} id
 * @property {string} title
 * @property {Severity} defaultSeverity
 * @property {'counterexample' | 'ergonomics' | 'manifest' | 'android'} category
 * @property {Platform[]} platforms
 * @property {string} description
 * @property {string} remediation
 */

/** @type {Record<string, RuleDefinition>} */
export const RULES = {
  'CE-001': {
    id: 'CE-001',
    title: 'Opaque solid window slab or redundant nested backgrounds',
    defaultSeverity: 'error',
    category: 'counterexample',
    platforms: ['css', 'webspatial', 'compose'],
    description:
      'Avoid opaque #fff/#ffffff/#000/#000000 window slabs, stacked filled application backgrounds, or unbacked 2D content inside a transparent Volume.',
    remediation:
      'Use calibrated Cloud Crystal translucent glass (--xr-background-material: translucent/transparent or Modifier.backgroundMaterial(...)) and keep a single clear surface hierarchy.',
  },
  'CE-002': {
    id: 'CE-002',
    title: 'Unsupported custom typography or sub-readable spatial type',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['css', 'compose'],
    description:
      'Avoid ultra-thin weights (100-300), non-standard editorial weights (450), or sub-readable body/control sizes that shimmer on micro-OLED headsets.',
    remediation:
      'Use platform typography roles (PicoTheme.typography / --sp-font-body >= 17px/dp, metadata >= 14px/dp) with Medium (500+) weight.',
  },
  'CE-003': {
    id: 'CE-003',
    title: 'Mismatched column anchors across header and data grids',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['css', 'compose'],
    description:
      'Grid/calendar headers and data rows must share column tracks, gaps, and horizontal alignment so column anchors do not drift.',
    remediation:
      'Share the same grid-template-columns / gap tokens and alignment between header and body rows.',
  },
  'CE-004': {
    id: 'CE-004',
    title: 'Competing dual stacked headers or duplicate chrome',
    defaultSeverity: 'error',
    category: 'counterexample',
    platforms: ['webspatial', 'compose'],
    description:
      'Avoid stacking competing headers, duplicate TitleBars, or multiple top-level H1 titles that fight for spatial focus.',
    remediation:
      'Give the active view a single clear header/TitleBar and keep global navigation evacuated to a collapsed leading rail.',
  },
  'CE-005': {
    id: 'CE-005',
    title: 'Unrequested theme replacement breaking Cloud Crystal vibrancy',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['css', 'compose'],
    description:
      'Do not replace PicoTheme with generic MaterialTheme or apply category accent colors globally across all chrome controls.',
    remediation:
      'Preserve PicoTheme / Cloud Crystal semantic surfaces and scope category accents strictly to badges, charts, or 3D materials.',
  },
  'CE-006': {
    id: 'CE-006',
    title: 'Missing delivered icon or unresolved preview icon asset',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['manifest', 'webspatial', 'android'],
    description:
      'Referenced application/UI icons must resolve to actual delivered assets rather than missing files or preview-only catalog names.',
    remediation:
      'Deliver actual SVG/PNG icon assets in public/ or Android res/ and ensure manifest icon paths resolve cleanly.',
  },
  'CE-007': {
    id: 'CE-007',
    title: 'Full-width banner artwork confined to a single grid column',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['css'],
    description:
      'Full-bleed banner artwork placed inside a multi-column grid with overlaid text leaves unused columns empty unless it spans all columns.',
    remediation:
      'Add grid-column: 1 / -1 to full-width banners inside multi-column grids or remove unused grid tracks.',
  },
  'CE-008': {
    id: 'CE-008',
    title: 'Overflow declared without bounded scroll container',
    defaultSeverity: 'error',
    category: 'counterexample',
    platforms: ['css', 'compose'],
    description:
      'Flex scroll panes without min-height: 0 cannot scroll inside fixed-height spatial windows, and forced overflow: scroll or nested verticalScroll breaks reachability.',
    remediation:
      'Pair flex: 1 + overflow-y: auto with min-height: 0 in CSS; avoid verticalScroll inside LazyColumn or with unbounded wrapContentHeight in Compose.',
  },
  'CE-009': {
    id: 'CE-009',
    title: 'Centered title container with start-aligned content',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['css', 'webspatial'],
    description:
      'TitleBar alignment="center" or full-width flex rows with only align-items: center leave short titles start-aligned instead of bar-centered.',
    remediation:
      'Use alignment="center-in-bar" on TitleBar or add justify-content: center to full-width flex title groups.',
  },
  'CE-010': {
    id: 'CE-010',
    title: 'Redrawing generic controls instead of standard Spatial UI components',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['webspatial', 'compose'],
    description:
      'Avoid clickable raw <div>/<span> or unsemantic Box(Modifier.clickable) buttons that bypass standard Spatial UI hover/focus/pinch states.',
    remediation:
      'Use semantic <button> with spatial tokens on WebSpatial or com.pico.spatial.ui.design.Button / IconButton in Spatial Compose.',
  },
  'CE-011': {
    id: 'CE-011',
    title: 'Panel, dialog, or modal missing a complete dismiss/close lifecycle',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['webspatial', 'compose'],
    description:
      'Independent panels, dialogs, and subwindows must provide a clear open -> confirm/feedback -> cancel/close lifecycle.',
    remediation:
      'Wire an explicit close/dismiss button and onDismissRequest / Escape handler on every modal, dialog, or detached panel.',
  },
  'CE-012': {
    id: 'CE-012',
    title: 'Persistent cluttered tool panes or duplicate workspace navigation',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['webspatial', 'compose'],
    description:
      'Multiple competing navigation bars or bloated rails (>5 primary destinations) shrink spatial content and duplicate workspace switching.',
    remediation:
      'Use a single collapsed leading vertical rail (<=5 destinations) plus at most one compact bottom pill ornament; open secondary tools on demand.',
  },
  'CE-013': {
    id: 'CE-013',
    title: 'Repeated empty-state boilerplate or duplicate actions',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['webspatial', 'compose'],
    description:
      'Repeating verbose empty placeholders ("Empty" + "No events") across cells or duplicating identical primary actions clutters spatial views.',
    remediation:
      'Keep empty states calm and contextual in the selected detail area, and expose each primary action once.',
  },
  'CE-014': {
    id: 'CE-014',
    title: 'Action button fill blends into its parent surface',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['css', 'webspatial', 'compose'],
    description:
      'Dark or borderless transparent primary buttons blend into dark glass notices and obscure their affordance as interactive controls.',
    remediation:
      'Pair primary actions with a high-contrast calibrated fill or crisp glass border (--sp-accent / light surface on dark notice).',
  },
  'CE-015': {
    id: 'CE-015',
    title: 'Button label hidden inside a shorthand attribute',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['webspatial'],
    description:
      'Using <sui-button text="..."> hides the SDK Button child slot structure instead of exposing explicit <sui-text> content.',
    remediation:
      'Render explicit child slot content: <sui-button><sui-text text="..."></sui-text></sui-button>.',
  },
  'CE-016': {
    id: 'CE-016',
    title: 'Slot layout hidden in an opaque CSS class',
    defaultSeverity: 'warning',
    category: 'counterexample',
    platforms: ['webspatial'],
    description:
      'Hiding a caller-authored slot container layout inside a CSS class obscures direction and spacing during spatial handoff.',
    remediation:
      'Declare flex direction, gap, and alignment directly via inline style on caller-authored slot wrappers.',
  },
  'SP-MANIFEST-001': {
    id: 'SP-MANIFEST-001',
    title: 'WebSpatial manifest missing xr_main_scene configuration',
    defaultSeverity: 'error',
    category: 'manifest',
    platforms: ['manifest'],
    description:
      'PICO OS 6 Space Web App Runtime requires snake_case "xr_main_scene" in app.webmanifest / manifest.webmanifest to launch in Spatial mode.',
    remediation:
      'Add an "xr_main_scene" object with type, default_size, world_scaling, world_alignment, and "baseplate_visibility": "hidden".',
  },
  'SP-MANIFEST-002': {
    id: 'SP-MANIFEST-002',
    title: 'WebSpatial manifest missing "baseplate_visibility": "hidden"',
    defaultSeverity: 'error',
    category: 'manifest',
    platforms: ['manifest'],
    description:
      'Omitting "baseplate_visibility": "hidden" inside "xr_main_scene" renders an opaque system window slab behind Cloud Crystal surfaces.',
    remediation:
      'Set "baseplate_visibility": "hidden" inside "xr_main_scene" (strictly snake_case).',
  },
  'SP-A11Y-001': {
    id: 'SP-A11Y-001',
    title: 'Unsolicited autoFocus / requestFocus virtual keyboard trap',
    defaultSeverity: 'error',
    category: 'ergonomics',
    platforms: ['webspatial', 'compose'],
    description:
      'autoFocus on panel/search inputs or LaunchedEffect requestFocus ambushes headset users with a huge floating virtual keyboard on open.',
    remediation:
      'Remove autoFocus / mount-time requestFocus and let users deliberately pinch/tap an input or use voice/quick-chip actions.',
  },
  'SP-ERG-001': {
    id: 'SP-ERG-001',
    title: 'Interactive hit target smaller than 60px / 60dp ergonomic minimum',
    defaultSeverity: 'error',
    category: 'ergonomics',
    platforms: ['css', 'webspatial', 'compose'],
    description:
      'Eye-gaze + pinch and 6DoF pointer targeting at 1.75m requires interactive controls of at least 60px / 60dp to prevent mis-pinches.',
    remediation:
      'Set min-width / min-height >= 60px (var(--sp-hit-min)) in CSS or sizeIn(minWidth = 60.dp, minHeight = 60.dp) / SpatialTokens.HitMin in Compose.',
  },
  'SP-ERG-002': {
    id: 'SP-ERG-002',
    title: 'Tight interactive button packing below 16px/dp (or 24px/dp destructive) gap',
    defaultSeverity: 'warning',
    category: 'ergonomics',
    platforms: ['css', 'webspatial', 'compose'],
    description:
      'Packing adjacent spatial controls closer than 16px/dp (or destructive controls closer than 24px/dp) causes adjacent gaze-pinch accidents.',
    remediation:
      'Use var(--sp-gap-min) (>= 16px) / var(--sp-destructive-gap) (>= 24px) in CSS or SpatialTokens.GapMin / DestructiveGap in Compose.',
  },
  'SP-ERG-003': {
    id: 'SP-ERG-003',
    title: 'Hover-spam layout shift or gaze-hostile hover side effect',
    defaultSeverity: 'warning',
    category: 'ergonomics',
    platforms: ['css', 'webspatial'],
    description:
      'Layout-shifting :hover animations or onMouseEnter audio/navigation triggers cause saccade jitter and break WebSpatial gaze-privacy semantics.',
    remediation:
      'Restrict hover styling to subtle non-layout specular/tint highlights and fire SFX or state changes only on deliberate pinch/click.',
  },
  'SP-ANDROID-001': {
    id: 'SP-ANDROID-001',
    title: 'AndroidManifest missing PICO Spatial / VR headtracking or experimental API metadata',
    defaultSeverity: 'error',
    category: 'android',
    platforms: ['android'],
    description:
      'PICO OS 6 Spatial Android apps should declare android.hardware.vr.headtracking, pico.spatial.use_experimental_api (SDK 6.3.4+), and full spatial configChanges.',
    remediation:
      'Add <uses-feature android:name="android.hardware.vr.headtracking" android:required="false" android:version="1" />, <meta-data android:name="pico.spatial.use_experimental_api" android:value="1" />, and spatial android:configChanges.',
  },
  'SP-ANDROID-002': {
    id: 'SP-ANDROID-002',
    title: 'Gradle ABI filter or 16 KB JNI nativeLibs page alignment risk',
    defaultSeverity: 'error',
    category: 'gradle',
    platforms: ['gradle'],
    description:
      'PICO OS 6 (Android 16) and Vibe Lab require 64-bit arm64-v8a only and 16 KB ELF page-aligned uncompressed JNI nativeLibs.',
    remediation:
      'Configure ndk { abiFilters.add("arm64-v8a") } (no 32-bit ABIs), packaging { jniLibs { useLegacyPackaging = false } }, and noCompress for .bundle/.glb/.usdz.',
  },
  'SP-PXRC-R1001': {
    id: 'SP-PXRC-R1001',
    title: 'PXRC-Package-R1001 3D icon background opacity & 1024x1024 redline',
    defaultSeverity: 'error',
    category: 'android',
    platforms: ['android'],
    description:
      'PICO Store / Space Program requires 1024x1024 3D layered icon background PNGs with 100% opaque pixels (alpha === 255) inside the inscribed circle.',
    remediation:
      'Export the icon background layer as a non-interlaced 1024x1024 PNG with alpha === 255 everywhere inside the inscribed circle and zero baked shadows/highlights.',
  },
  'SP-VIBELAB-001': {
    id: 'SP-VIBELAB-001',
    title: 'Vibe Lab asset bundle existence & dimension check',
    defaultSeverity: 'error',
    category: 'android',
    platforms: ['android'],
    description:
      'Vibe Lab asset descriptors (vibelab.yaml) require delivered 1024x1024 icon, 2560x1440 wide poster, and 1024x1024 square poster assets.',
    remediation:
      'Provide exact-dimension PNG/JPEG files for icon (1024x1024), wide poster (2560x1440), and square poster (1024x1024).',
  },
  'SP-ELF-16K': {
    id: 'SP-ELF-16K',
    title: 'ELF64 arm64-v8a & 16 KB (p_align >= 0x4000) native library check',
    defaultSeverity: 'error',
    category: 'android',
    platforms: ['android'],
    description:
      'Every native .so shared library shipped for PICO Space Pro must be 64-bit EM_AARCH64 with PT_LOAD p_align >= 0x4000 (16 KB ELF page alignment).',
    remediation:
      'Rebuild native libraries for arm64-v8a with NDK r27+ and linker flag -Wl,-z,max-page-size=16384.',
  },
  'SP-ANDROID-003': {
    id: 'SP-ANDROID-003',
    title: 'Commented-out PICO perception permission conflicts with vibelab.yaml',
    defaultSeverity: 'error',
    category: 'android',
    platforms: ['android'],
    description:
      'Commenting out PICO perception permissions (SPATIAL_DATA, EYE_TRACKING, HAND_TRACKING, SCENE_UNDERSTANDING, CAMERA, RECORD_AUDIO) in AndroidManifest.xml while vibelab.yaml declares those spatial capabilities causes silent runtime permission failures or store review rejection.',
    remediation:
      'Uncomment the required <uses-permission> declaration in AndroidManifest.xml or remove the unused capability from vibelab.yaml so both descriptors match.',
  },
  'SP-WEBSPATIAL-001': {
    id: 'SP-WEBSPATIAL-001',
    title: 'WebSpatial <Ornament> uses disallowed top / topFront / topBack anchor',
    defaultSeverity: 'error',
    category: 'ergonomics',
    platforms: ['webspatial'],
    description:
      'PICO OS 6 WebSpatial reserves the top window edge for system chrome and status bars; placing <Ornament> / <sui-ornament> at top, topFront, or topBack collides with system UI and is disallowed.',
    remediation:
      'Anchor WebSpatial ornaments to bottom, bottomLeading, bottomTrailing, leading, or trailing instead of top/topFront/topBack.',
  },
  'SP-ANDROID-004': {
    id: 'SP-ANDROID-004',
    title: 'Release cleartextTrafficPermitted="true" outside RFC1918 / loopback',
    defaultSeverity: 'error',
    category: 'android',
    platforms: ['android'],
    description:
      'Enabling cleartext HTTP globally (base-config or AndroidManifest usesCleartextTraffic="true") or for public non-RFC1918 domains in release builds exposes production traffic to interception.',
    remediation:
      'Remove android:usesCleartextTraffic="true" and scope cleartextTrafficPermitted="true" in network_security_config.xml strictly to loopback (127.0.0.1 / localhost) or RFC1918 LAN targets (or <debug-overrides>).',
  },
};

export const RULE_IDS = Object.keys(RULES);

/**
 * @param {string} id
 * @returns {RuleDefinition | undefined}
 */
export function getRule(id) {
  return RULES[id];
}
