# `spatial-lint` — Automated PICO OS 6 Spatial UI & Ergonomics Linter

Zero-dependency Node.js (`>= 18`) static analyzer and CLI encoding the official PICO Spatial UI counterexamples (**`CE-001`–`CE-016`**) and **visionOS -> PICO OS 6** spatial ergonomics & packaging rules for both **WebSpatial React** (`src/`, `app.webmanifest`/`manifest.webmanifest`, CSS, HTML) and **Kotlin Spatial Compose** (`*.kt`, `AndroidManifest.xml`, `build.gradle.kts`).

## Quick Start

```bash
# Lint the repository examples (human summary)
node tools/spatial-lint/cli.mjs examples/

# Fail on any warning or error (CI mode)
node tools/spatial-lint/cli.mjs --strict examples/

# Machine-readable JSON output
node tools/spatial-lint/cli.mjs --json examples/

# Print all 27 encoded rules
node tools/spatial-lint/cli.mjs --rules

# Run the full unit + CLI test suite (zero npm install needed)
npm --prefix tools/spatial-lint test
```

## Rule Catalog

### Official PICO Spatial UI Counterexamples (`CE-001`–`CE-016`)

| Rule | Default Severity | Targets | What It Checks |
| :--- | :--- | :--- | :--- |
| `CE-001` | `error` / `warning` | CSS, TSX/HTML, Kotlin | Opaque `#fff`/`#ffffff`/`#000` solid window slabs instead of Cloud Crystal translucent glass, stacked filled container backgrounds, or unbacked 2D content inside a transparent `Form.Volumetric` container. |
| `CE-002` | `warning` | CSS, Kotlin | Shimmering thin/editorial font weights (`100`–`300`, `450`, `FontWeight.Thin/Light`) or sub-readable spatial typography (`<14px/sp` metadata, `<17px` body copy). |
| `CE-003` | `warning` | CSS, Kotlin | Mismatched column widths, gaps, or alignments between grid/calendar header rows and data rows. |
| `CE-004` | `error` | TSX/HTML, Kotlin | Competing dual stacked `<header>` / `<h1>` chrome regions, duplicate `TitleBar`s, or `TitleBar` + `TopAppBar`. |
| `CE-005` | `warning` | CSS, Kotlin | Unrequested theme replacement (`MaterialTheme` replacing `PicoTheme`, or global category color bleed on chrome). |
| `CE-006` | `warning` | Manifest, HTML/TSX, Android | Manifest `icons[].src`, `<link rel="icon">`, `android:icon`, or preview catalog icon names without delivered local assets. |
| `CE-007` | `warning` | CSS | Full-width `.banner` artwork in multi-column grids missing `grid-column: 1 / -1`. |
| `CE-008` | `error` / `warning` | CSS, Kotlin | Flex scroll containers (`flex: 1` + `overflow-y: auto`) missing `min-height: 0`, forced `overflow: scroll`, or `verticalScroll` paired with `wrapContentHeight` / `LazyColumn`. |
| `CE-009` | `warning` | CSS, TSX/HTML | `<sui-title-bar alignment="center">` (needs `center-in-bar`) or full-width flex title containers missing `justify-content: center`. |
| `CE-010` | `warning` | TSX/HTML, Kotlin | Clickable raw `<div>`/`<span>` or `Box(Modifier.clickable)` redrawing standard Spatial UI buttons. |
| `CE-011` | `warning` | TSX/HTML, Kotlin | Dialogs, modals, `Subwindow`, or `AttachmentPanel` missing an explicit close/dismiss/cancel lifecycle. |
| `CE-012` | `warning` | TSX/HTML, Kotlin | Duplicate workspace navigation (`>=2` `<nav>` / `tablist`, `SideNavigation` + `TabBar`) or bloated spatial rails (`>5` primary destinations). |
| `CE-013` | `warning` | TSX/HTML, Kotlin | Repeated empty-state boilerplate (`"Empty"` + `"No events"`) or duplicate action button labels in the same container. |
| `CE-014` | `warning` | CSS, Kotlin | Dark or borderless transparent action fills blending into dark glass panels. |
| `CE-015` | `warning` | TSX/HTML | `<sui-button text="...">` shorthand hiding the explicit `<sui-text>` child slot. |
| `CE-016` | `warning` | TSX/HTML | Caller-authored `slot="..."` wrappers hiding flex/grid layout inside an opaque CSS class instead of inline style. |

### visionOS -> PICO OS 6 Spatial Ergonomics & Platform Checks (`SP-*`)

| Rule | Default Severity | Targets | What It Checks |
| :--- | :--- | :--- | :--- |
| `SP-MANIFEST-001` | `error` | `*.webmanifest`, Web `manifest.json` | Missing `xr_main_scene` or camelCase typo (`xrMainScene`) in WebSpatial manifest. |
| `SP-MANIFEST-002` | `error` | `*.webmanifest`, Web `manifest.json` | Missing `"baseplate_visibility": "hidden"` inside `xr_main_scene`. |
| `SP-A11Y-001` | `error` | TSX/HTML, Kotlin | Unsolicited `autoFocus` / `autofocus`, mount-time `useEffect(...focus())`, or `LaunchedEffect(...requestFocus())` keyboard traps. |
| `SP-ERG-001` | `error` | CSS, TSX/HTML, Kotlin | Interactive controls explicitly sized below `60px` / `60dp` ergonomic hit-target minimum. |
| `SP-ERG-002` | `warning` | CSS, TSX/HTML, Kotlin | Interactive button/nav packing with gaps `<16px`/`16dp` (or `<24px`/`24dp` for destructive action groups) or missing spatial gap helpers. |
| `SP-ERG-003` | `warning` | CSS, TSX/HTML | Layout-shifting `:hover` animations, aggressive hover scale jumps (`>1.06`), or `onMouseEnter` audio/navigation side effects. |
| `SP-ANDROID-001` | `error` / `warning` | `AndroidManifest.xml` | Missing `android.hardware.vr.headtracking`, `pico.spatial.use_experimental_api` (Spatial Compose SDK 6.3.4+), or spatial `android:configChanges`. |
| `SP-ANDROID-002` | `error` / `warning` | `build.gradle.kts`, `build.gradle` | 32-bit ABIs (`armeabi-v7a`/`x86`), missing `arm64-v8a`, `useLegacyPackaging = true` / missing `packaging { jniLibs { useLegacyPackaging = false } }` (16 KB ELF alignment), or missing spatial `noCompress`. |
| `SP-PXRC-R1001` | `error` | `*.png` icon background, `vibelab.yaml` | Pure Node PNG decoder verifying `1024×1024` dimensions and **100% opaque (`alpha === 255`) inscribed circle** for PXRC-Package-R1001 3D layered icons. |
| `SP-VIBELAB-001` | `error` | `vibelab.yaml` / `vibelab.yml` | Verifies delivered Vibe Lab asset dimensions (`1024×1024` icon, `2560×1440` wide poster, `1024×1024` square poster). |
| `SP-ELF-16K` | `error` | `*.so` native libraries | Pure binary ELF64 parser verifying `EM_AARCH64` (`arm64-v8a`) and `PT_LOAD` segment `p_align >= 0x4000` (16 KB ELF alignment). |

## Inline Suppressions

Suppress an intentionally approved design exception with a single-line or file-wide directive:

```css
/* spatial-lint-disable-next-line CE-001 */
.approved-brand-canvas { background: #000; }
```

```tsx
// spatial-lint-disable-next-line SP-A11Y-001
<input autoFocus />
```

## Exit Codes

- `0`: No errors (and no warnings when `--strict` is set).
- `1`: Lint violations found.
- `2`: Invalid CLI arguments or nonexistent target path.
