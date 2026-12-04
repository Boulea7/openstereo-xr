import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, it } from 'node:test';
import zlib from 'node:zlib';
import {
  RULE_IDS,
  RULES,
  analyzeElf16kAlignment,
  analyzePxrcIconBackground,
  lintBinaryBuffer,
  lintSource,
} from '../src/index.mjs';

/**
 * Helper: build a minimal valid uncompressed-filter RGBA PNG buffer in memory for unit tests.
 * @param {number} width
 * @param {number} height
 * @param {(x: number, y: number) => [number, number, number, number]} pixelFn
 * @returns {Buffer}
 */
function createRgbaPng(width, height, pixelFn) {
  const crcTable = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) {
      c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    }
    crcTable[n] = c >>> 0;
  }
  const crc32 = buf => {
    let c = 0xffffffff;
    for (let i = 0; i < buf.length; i++) {
      c = crcTable[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
    }
    return (c ^ 0xffffffff) >>> 0;
  };
  const makeChunk = (type, data) => {
    const typeBuf = Buffer.from(type, 'ascii');
    const lenBuf = Buffer.alloc(4);
    lenBuf.writeUInt32BE(data.length, 0);
    const crcBuf = Buffer.alloc(4);
    crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
    return Buffer.concat([lenBuf, typeBuf, data, crcBuf]);
  };

  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;

  const stride = 1 + width * 4;
  const raw = Buffer.alloc(stride * height);
  for (let y = 0; y < height; y++) {
    raw[y * stride] = 0; // filter None
    for (let x = 0; x < width; x++) {
      const [r, g, b, a] = pixelFn(x, y);
      const off = y * stride + 1 + x * 4;
      raw[off] = r;
      raw[off + 1] = g;
      raw[off + 2] = b;
      raw[off + 3] = a;
    }
  }
  const idat = zlib.deflateSync(raw);
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  return Buffer.concat([sig, makeChunk('IHDR', ihdr), makeChunk('IDAT', idat), makeChunk('IEND', Buffer.alloc(0))]);
}

/**
 * Helper: build a minimal ELF64 little-endian buffer with one PT_LOAD program header.
 * @param {{ elfClass?: number, eMachine?: number, pAlign?: bigint }} opts
 */
function createSyntheticElf({ elfClass = 2, eMachine = 183, pAlign = 0x4000n } = {}) {
  const buf = Buffer.alloc(128);
  buf[0] = 0x7f;
  buf[1] = 0x45;
  buf[2] = 0x4c;
  buf[3] = 0x46;
  buf[4] = elfClass;
  buf[5] = 1; // little-endian
  buf[6] = 1; // version
  if (elfClass === 2) {
    buf.writeUInt16LE(3, 16); // ET_DYN
    buf.writeUInt16LE(eMachine, 18);
    buf.writeBigUInt64LE(64n, 32); // e_phoff = 64
    buf.writeUInt16LE(56, 54); // e_phentsize
    buf.writeUInt16LE(1, 56); // e_phnum = 1
    // PT_LOAD at offset 64
    buf.writeUInt32LE(1, 64); // p_type = PT_LOAD
    buf.writeBigUInt64LE(pAlign, 64 + 48); // p_align
  }
  return buf;
}

describe('Rule Catalog Completeness', () => {
  it('encodes all CE-001 through CE-016 and SP-* ergonomics/platform rules', () => {
    for (let i = 1; i <= 16; i++) {
      const id = `CE-${String(i).padStart(3, '0')}`;
      assert.ok(RULES[id], `Missing catalog entry for ${id}`);
    }
    for (const id of [
      'SP-MANIFEST-001',
      'SP-MANIFEST-002',
      'SP-A11Y-001',
      'SP-ERG-001',
      'SP-ERG-002',
      'SP-ERG-003',
      'SP-ANDROID-001',
      'SP-ANDROID-002',
      'SP-ANDROID-003',
      'SP-ANDROID-004',
      'SP-WEBSPATIAL-001',
      'SP-PXRC-R1001',
      'SP-VIBELAB-001',
      'SP-ELF-16K',
    ]) {
      assert.ok(RULES[id], `Missing catalog entry for ${id}`);
    }
    assert.equal(RULE_IDS.length, 30);
  });
});

describe('CE-001..CE-016 Counterexample Rules', () => {
  it('CE-001 flags opaque #fff/#ffffff/#000 slabs in CSS, TSX, and Kotlin, while allowing Cloud Crystal glass', () => {
    const badCss = `
      .window { background: #ffffff; }
      .panel { background-color: #000; }
      body { background: #121620; }
      .card .card { background: rgba(20, 24, 34, 0.9); }
    `;
    const cssFindings = lintSource('styles.css', badCss).filter(f => f.ruleId === 'CE-001');
    assert.equal(cssFindings.length, 4);

    const goodCss = `
      :root { --xr-background-material: translucent; }
      body { background: transparent; color: #ffffff; }
      .panel { background: rgba(18, 24, 38, 0.62); --xr-background-material: translucent; }
    `;
    assert.equal(lintSource('good.css', goodCss).filter(f => f.ruleId === 'CE-001').length, 0);

    const badTsx = `export const Panel = () => <main className="bg-white" style={{ background: '#000' }} />;`;
    assert.equal(lintSource('Panel.tsx', badTsx).filter(f => f.ruleId === 'CE-001').length, 2);

    const badKt = `
      import com.pico.spatial.ui.foundation.dsl.*
      @Composable fun Bad() {
        Column(Modifier.background(Color.White)) { Text("Slab") }
        WindowContainer(form = Form.Volumetric, enableMaterialBackground = false) {
          Column { Text("Floating unbacked") }
        }
      }
    `;
    assert.equal(lintSource('Bad.kt', badKt).filter(f => f.ruleId === 'CE-001').length, 2);

    const goodKt = `
      import com.pico.spatial.ui.foundation.dsl.*
      @Composable fun Good() {
        WindowContainer(form = Form.Volumetric, enableMaterialBackground = false) {
          Column(Modifier.backgroundMaterial(MaterialType.Translucent)) { Text("Backed") }
        }
      }
    `;
    assert.equal(lintSource('Good.kt', goodKt).filter(f => f.ruleId === 'CE-001').length, 0);
  });

  it('CE-002 flags thin/editorial weights and sub-readable spatial typography', () => {
    const badCss = `
      body { font-size: 15px; font-weight: 450; }
      .meta { font-size: 11px; font-weight: 200; }
    `;
    const f = lintSource('type.css', badCss).filter(x => x.ruleId === 'CE-002');
    assert.equal(f.length, 4);

    const goodCss = `
      body { font-size: 17px; font-weight: 500; }
      .meta { font-size: 14px; font-weight: 500; }
    `;
    assert.equal(lintSource('good.css', goodCss).filter(x => x.ruleId === 'CE-002').length, 0);

    const badKt = `@Composable fun T() { Text("Hi", fontSize = 11.sp, fontWeight = FontWeight.Light) }`;
    assert.equal(lintSource('T.kt', badKt).filter(x => x.ruleId === 'CE-002').length, 2);
  });

  it('CE-003 flags mismatched grid column anchors in CSS and Kotlin', () => {
    const badCss = `
      .calendar-weekdays { display: grid; grid-template-columns: repeat(7, 1fr); text-align: center; }
      .calendar-days { display: grid; grid-template-columns: repeat(7, 1fr); text-align: left; }
    `;
    assert.equal(lintSource('cal.css', badCss).filter(x => x.ruleId === 'CE-003').length, 1);

    const badKt = `
      @Composable fun Calendar() {
        HeaderRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {}
        DayRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {}
      }
    `;
    assert.equal(lintSource('Cal.kt', badKt).filter(x => x.ruleId === 'CE-003').length, 1);
  });

  it('CE-004 flags dual stacked headers and competing TitleBars', () => {
    const badTsx = `
      export function Page() {
        return <main><header><h1>App</h1></header><header><h1>Proxies</h1></header></main>;
      }
    `;
    const findings = lintSource('Page.tsx', badTsx).filter(x => x.ruleId === 'CE-004');
    assert.ok(findings.length >= 2);

    const stackedChrome = `
      export function Page() {
        return <main><header><h1>App</h1></header><div className="sub-header">Extra</div></main>;
      }
    `;
    assert.equal(lintSource('Stacked.tsx', stackedChrome).filter(x => x.ruleId === 'CE-004').length, 1);

    // Mutually exclusive early-return branches should NOT false-positive on CE-004
    const separateReturns = `
      export function Page({ alt }) {
        if (alt) {
          return (<main><header><h1>Alt View</h1></header></main>);
        }
        return (<main><header><h1>Main View</h1></header></main>);
      }
    `;
    assert.equal(lintSource('MutuallyExclusive.tsx', separateReturns).filter(x => x.ruleId === 'CE-004').length, 0);

    const badKt = `
      @Composable fun Screen() {
        TitleBar(title = "Main")
        TopAppBar(title = { Text("Dup") })
      }
    `;
    assert.equal(lintSource('Screen.kt', badKt).filter(x => x.ruleId === 'CE-004').length, 1);
  });

  it('CE-005 flags MaterialTheme replacing PicoTheme and global category color bleed', () => {
    const badKt = `
      import com.pico.spatial.ui.design.PicoTheme
      @Composable fun Screen() { MaterialTheme { Text("Oops") } }
    `;
    assert.equal(lintSource('Theme.kt', badKt).filter(x => x.ruleId === 'CE-005').length, 1);

    const badCss = `* { background: orange; }`;
    assert.equal(lintSource('theme.css', badCss).filter(x => x.ruleId === 'CE-005').length, 1);
  });

  it('CE-006 flags preview-only icon tokens and missing delivered manifest icons', () => {
    const badTsx = `export const Nav = () => <span data-icon="ic_preview_globe" />;`;
    assert.equal(lintSource('Nav.tsx', badTsx).filter(x => x.ruleId === 'CE-006').length, 1);

    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'spatial-lint-ce006-'));
    try {
      const manifestPath = path.join(tmpDir, 'app.webmanifest');
      const manifest = JSON.stringify({
        name: 'Test',
        start_url: '/',
        icons: [{ src: '/missing-icon.png', sizes: '512x512', type: 'image/png' }],
        xr_main_scene: { type: 'window', baseplate_visibility: 'hidden' },
      });
      fs.writeFileSync(manifestPath, manifest);
      const findings = lintSource(manifestPath, manifest).filter(x => x.ruleId === 'CE-006');
      assert.equal(findings.length, 1);
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  });

  it('CE-007 flags full-width banner missing grid-column: 1 / -1 inside multi-column grid CSS', () => {
    const badCss = `
      .layout { display: grid; grid-template-columns: 1fr 1fr; }
      .hero-banner { width: 100%; position: relative; }
    `;
    assert.equal(lintSource('banner.css', badCss).filter(x => x.ruleId === 'CE-007').length, 1);

    const goodCss = `
      .layout { display: grid; grid-template-columns: 1fr 1fr; }
      .hero-banner { width: 100%; grid-column: 1 / -1; }
    `;
    assert.equal(lintSource('banner-ok.css', goodCss).filter(x => x.ruleId === 'CE-007').length, 0);
  });

  it('CE-008 flags flex overflow without min-height: 0, overflow: scroll, and Compose scroll conflicts', () => {
    const badCss = `
      .body { flex: 1; overflow-y: auto; }
      .box { overflow: scroll; }
    `;
    assert.equal(lintSource('scroll.css', badCss).filter(x => x.ruleId === 'CE-008').length, 2);

    const goodCss = `.body { flex: 1; min-height: 0; overflow-y: auto; }`;
    assert.equal(lintSource('scroll-ok.css', goodCss).filter(x => x.ruleId === 'CE-008').length, 0);

    const badKt = `
      @Composable fun List() {
        Column(Modifier.verticalScroll(rememberScrollState()).wrapContentHeight()) {}
        LazyColumn(modifier = Modifier.verticalScroll(rememberScrollState())) {}
      }
    `;
    assert.equal(lintSource('Scroll.kt', badKt).filter(x => x.ruleId === 'CE-008').length, 2);
  });

  it('CE-009 flags centered title containers that render start-aligned', () => {
    const badHtml = `<sui-title-bar alignment="center"></sui-title-bar>`;
    assert.equal(lintSource('bar.html', badHtml).filter(x => x.ruleId === 'CE-009').length, 1);

    const badCss = `.title-bar { display: flex; width: 100%; align-items: center; text-align: center; }`;
    assert.equal(lintSource('bar.css', badCss).filter(x => x.ruleId === 'CE-009').length, 1);
  });

  it('CE-010 flags redrawn clickable <div> buttons and raw Compose Box.clickable', () => {
    const badTsx = `export const C = () => <div className="btn" onClick={() => {}}>Go</div>;`;
    assert.equal(lintSource('C.tsx', badTsx).filter(x => x.ruleId === 'CE-010').length, 1);

    const modalBackdrop = `export const M = () => <div className="modal-backdrop" onClick={onClose} />;`;
    assert.equal(lintSource('M.tsx', modalBackdrop).filter(x => x.ruleId === 'CE-010').length, 0);

    const badKt = `
      import com.pico.spatial.ui.design.Text
      @Composable fun C() { Box(Modifier.clickable { }) { Text("Go") } }
    `;
    assert.equal(lintSource('C.kt', badKt).filter(x => x.ruleId === 'CE-010').length, 1);
  });

  it('CE-011 flags modal/dialog/panel without dismiss/close lifecycle', () => {
    const badTsx = `export const D = () => <div role="dialog"><p>Details</p></div>;`;
    assert.equal(lintSource('D.tsx', badTsx).filter(x => x.ruleId === 'CE-011').length, 1);

    const goodTsx = `export const D = ({ onClose }) => <div role="dialog"><button onClick={onClose}>Close</button></div>;`;
    assert.equal(lintSource('DOk.tsx', goodTsx).filter(x => x.ruleId === 'CE-011').length, 0);

    const badKt = `@Composable fun D() { AlertDialog(title = { Text("Info") }, confirmButton = {}) }`;
    assert.equal(lintSource('D.kt', badKt).filter(x => x.ruleId === 'CE-011').length, 1);
  });

  it('CE-012 flags duplicate workspace navigation and overcrowded >5-item spatial rails', () => {
    const dupNav = `
      export const App = () => (
        <div>
          <nav><button>Home</button><button>Docs</button></nav>
          <nav><button>Home</button><button>Docs</button></nav>
        </div>
      );
    `;
    assert.equal(lintSource('DupNav.tsx', dupNav).filter(x => x.ruleId === 'CE-012').length, 1);

    const crowdedRail = `
      export const App = () => (
        <nav>
          <button>1</button><button>2</button><button>3</button>
          <button>4</button><button>5</button><button>6</button>
        </nav>
      );
    `;
    assert.equal(lintSource('Rail.tsx', crowdedRail).filter(x => x.ruleId === 'CE-012').length, 1);

    const badKt = `
      @Composable fun App() {
        SideNavigation {}
        TabBar {}
      }
    `;
    assert.equal(lintSource('Nav.kt', badKt).filter(x => x.ruleId === 'CE-012').length, 1);
  });

  it('CE-013 flags repeated empty-state boilerplate and duplicate action labels', () => {
    const badTsx = `
      export const Grid = () => (
        <div>
          <span>Empty</span><span>No events</span>
          <div className="actions"><button>Save</button><button>Save</button></div>
        </div>
      );
    `;
    assert.equal(lintSource('Grid.tsx', badTsx).filter(x => x.ruleId === 'CE-013').length, 2);
  });

  it('CE-014 flags low-contrast dark button fills blending into dark panels', () => {
    const badCss = `
      button { background: #111; border: none; }
      .cta { background: transparent; border: none; }
    `;
    assert.equal(lintSource('btn.css', badCss).filter(x => x.ruleId === 'CE-014').length, 2);

    const badKt = `
      @Composable fun B() {
        Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = Color.Black)) { Text("Run") }
      }
    `;
    assert.equal(lintSource('B.kt', badKt).filter(x => x.ruleId === 'CE-014').length, 1);
  });

  it('CE-015 flags <sui-button text="..."> shorthand', () => {
    const badHtml = `<sui-button slot="buttons" text="Done"></sui-button>`;
    assert.equal(lintSource('dialog.html', badHtml).filter(x => x.ruleId === 'CE-015').length, 1);

    const goodHtml = `<sui-button slot="buttons"><sui-text text="Done"></sui-text></sui-button>`;
    assert.equal(lintSource('dialog-ok.html', goodHtml).filter(x => x.ruleId === 'CE-015').length, 0);
  });

  it('CE-016 flags slot layout hidden in an opaque CSS class without inline flex/gap style', () => {
    const badHtml = `<div slot="content" class="inspection-content"><sui-text text="A"></sui-text></div>`;
    assert.equal(lintSource('slot.html', badHtml).filter(x => x.ruleId === 'CE-016').length, 1);

    const goodHtml = `<div slot="content" style="display: flex; flex-direction: column; gap: 16px"><sui-text text="A"></sui-text></div>`;
    assert.equal(lintSource('slot-ok.html', goodHtml).filter(x => x.ruleId === 'CE-016').length, 0);
  });
});

describe('visionOS -> PICO OS 6 Spatial Ergonomics & Platform Rules (SP-*)', () => {
  it('SP-MANIFEST-001 & SP-MANIFEST-002 enforce xr_main_scene and baseplate_visibility: hidden', () => {
    const noScene = JSON.stringify({ name: 'App', start_url: '/', display: 'standalone' });
    assert.equal(
      lintSource('app.webmanifest', noScene, { checkAssetFiles: false }).filter(
        f => f.ruleId === 'SP-MANIFEST-001',
      ).length,
      1,
    );

    const missingBaseplate = JSON.stringify({
      name: 'App',
      start_url: '/',
      display: 'standalone',
      xr_main_scene: { type: 'window', default_size: { width: 1000, height: 680 } },
    });
    assert.equal(
      lintSource('app.webmanifest', missingBaseplate, { checkAssetFiles: false }).filter(
        f => f.ruleId === 'SP-MANIFEST-002',
      ).length,
      1,
    );

    const validManifest = JSON.stringify({
      name: 'App',
      start_url: '/',
      display: 'standalone',
      xr_main_scene: {
        type: 'window',
        default_size: { width: 1000, height: 680 },
        baseplate_visibility: 'hidden',
      },
    });
    assert.equal(lintSource('app.webmanifest', validManifest, { checkAssetFiles: false }).length, 0);

    // Unity Packages/manifest.json must NOT be treated as a WebSpatial manifest
    const unityPkg = JSON.stringify({ dependencies: { 'com.unity.xr.openxr': '1.14.0' } });
    assert.equal(lintSource('Packages/manifest.json', unityPkg, { checkAssetFiles: false }).length, 0);
  });

  it('SP-A11Y-001 flags autoFocus, autofocus, useEffect .focus(), and Compose LaunchedEffect requestFocus()', () => {
    const badTsx = `
      export function Search() {
        useEffect(() => { inputRef.current?.focus() }, []);
        return <input type="search" autoFocus />;
      }
    `;
    assert.equal(lintSource('Search.tsx', badTsx).filter(f => f.ruleId === 'SP-A11Y-001').length, 2);

    const badHtml = `<input type="text" autofocus />`;
    assert.equal(lintSource('form.html', badHtml).filter(f => f.ruleId === 'SP-A11Y-001').length, 1);

    const safeTsx = `export const Search = () => <input type="search" autoFocus={false} />;`;
    assert.equal(lintSource('Safe.tsx', safeTsx).filter(f => f.ruleId === 'SP-A11Y-001').length, 0);

    const badKt = `
      @Composable fun Search() {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
      }
    `;
    assert.equal(lintSource('Search.kt', badKt).filter(f => f.ruleId === 'SP-A11Y-001').length, 1);
  });

  it('SP-ERG-001 flags sub-60px/60dp interactive targets while exempting inner 24px/dp icons', () => {
    const badCss = `
      .icon-btn { width: 44px; height: 44px; }
      .icon-btn svg { width: 20px; height: 20px; }
    `;
    const cssFindings = lintSource('erg.css', badCss).filter(f => f.ruleId === 'SP-ERG-001');
    assert.equal(cssFindings.length, 2); // width & height on .icon-btn only, NOT svg

    const badTsx = `
      export const Bar = () => (
        <div className="gap-4">
          <button style={{ height: 40 }}>Tiny</button>
          <button className="h-10 w-10">TinyTW</button>
        </div>
      );
    `;
    assert.equal(lintSource('Bar.tsx', badTsx).filter(f => f.ruleId === 'SP-ERG-001').length, 2);

    const badKt = `
      @Composable fun Bar() {
        IconButton(onClick = {}, modifier = Modifier.size(44.dp)) {
          Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(24.dp))
        }
      }
    `;
    assert.equal(lintSource('Bar.kt', badKt).filter(f => f.ruleId === 'SP-ERG-001').length, 1);

    const goodKt = `
      @Composable fun Bar() {
        IconButton(onClick = {}, modifier = Modifier.size(60.dp)) {
          Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(24.dp))
        }
      }
    `;
    assert.equal(lintSource('GoodBar.kt', goodKt).filter(f => f.ruleId === 'SP-ERG-001').length, 0);
  });

  it('SP-ERG-002 flags tight button packing (<16px/dp, <24px/dp destructive)', () => {
    const badCss = `
      .actions { display: flex; gap: 8px; }
      .destructive { display: flex; gap: 16px; }
    `;
    assert.equal(lintSource('pack.css', badCss).filter(f => f.ruleId === 'SP-ERG-002').length, 2);

    const badTsx = `
      export const Bar = () => (
        <div style={{ display: 'flex' }}><button>One</button><button>Two</button></div>
      );
    `;
    assert.equal(lintSource('Pack.tsx', badTsx).filter(f => f.ruleId === 'SP-ERG-002').length, 1);

    const badKt = `
      @Composable fun Bar() {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(onClick = {}) { Text("A") }
          Button(onClick = {}) { Text("B") }
        }
      }
    `;
    assert.equal(lintSource('Pack.kt', badKt).filter(f => f.ruleId === 'SP-ERG-002').length, 1);
  });

  it('SP-ERG-003 flags layout-shifting hover rules and hover-triggered audio/navigation', () => {
    const badCss = `
      .pill-btn:hover { padding: 14px 22px; transform: scale(1.18); }
    `;
    assert.equal(lintSource('hover.css', badCss).filter(f => f.ruleId === 'SP-ERG-003').length, 2);

    const badTsx = `
      export const Card = () => <button onMouseEnter={() => playHoverSfx()}>Inspect</button>;
    `;
    assert.equal(lintSource('Hover.tsx', badTsx).filter(f => f.ruleId === 'SP-ERG-003').length, 1);
  });

  it('SP-ANDROID-001 flags missing headtracking, use_experimental_api, and spatial configChanges', () => {
    const badManifest = `
      <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        <application android:name=".SpatialApplication">
          <activity android:name=".LaunchActivity" android:exported="true">
            <meta-data android:name="pico.spatial.windowcontainer.id" android:value="Main" />
            <meta-data android:name="pico.spatial.windowcontainer.style" android:value="1" />
          </activity>
        </application>
      </manifest>
    `;
    const findings = lintSource('AndroidManifest.xml', badManifest, { checkAssetFiles: false });
    assert.equal(findings.filter(f => f.ruleId === 'SP-ANDROID-001').length, 3);

    const goodManifest = `
      <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        <uses-feature android:name="android.hardware.vr.headtracking" android:required="false" android:version="1" />
        <application android:name=".SpatialApplication">
          <meta-data android:name="pico.spatial.use_experimental_api" android:value="1" />
          <activity
            android:name=".LaunchActivity"
            android:exported="true"
            android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density|uiMode|keyboardHidden|navigation|keyboard">
            <meta-data android:name="pico.spatial.windowcontainer.id" android:value="Main" />
            <meta-data android:name="pico.spatial.windowcontainer.style" android:value="1" />
          </activity>
        </application>
      </manifest>
    `;
    assert.equal(lintSource('AndroidManifest.xml', goodManifest, { checkAssetFiles: false }).length, 0);
  });

  it('SP-ANDROID-002 flags 32-bit ABIs, legacy JNI packaging, and missing 16KB packaging block', () => {
    const badGradle = `
      plugins { alias(libs.plugins.android.application) }
      android {
        defaultConfig {
          applicationId = "com.example.demo"
          ndk { abiFilters.add("armeabi-v7a") }
        }
        packaging { jniLibs { useLegacyPackaging = true } }
      }
      dependencies { implementation(libs.spatial.core) }
    `;
    const findings = lintSource('app/build.gradle.kts', badGradle).filter(
      f => f.ruleId === 'SP-ANDROID-002',
    );
    assert.equal(findings.length, 4);

    const goodGradle = `
      plugins { alias(libs.plugins.android.application) }
      android {
        defaultConfig {
          applicationId = "com.example.demo"
          ndk { abiFilters.add("arm64-v8a") }
          androidResources { noCompress += listOf(".bundle", ".glb", ".ktx", ".usdz") }
        }
        packaging { jniLibs { useLegacyPackaging = false } }
      }
      dependencies { implementation(libs.spatial.core) }
    `;
    assert.equal(lintSource('app/build.gradle.kts', goodGradle).length, 0);
  });

  it('SP-PXRC-R1001 checks PNG 1024x1024 and inscribed-circle alpha === 255 opacity', () => {
    // 16x16 with transparent pixel right at center (inside inscribed circle)
    const badPng = createRgbaPng(16, 16, (x, y) => (x === 8 && y === 8 ? [10, 20, 30, 128] : [10, 20, 30, 255]));
    const badFindings = analyzePxrcIconBackground('icon_bg.png', badPng, { require1024: false });
    assert.equal(badFindings.length, 1);
    assert.equal(badFindings[0].ruleId, 'SP-PXRC-R1001');
    assert.match(badFindings[0].message, /alpha=128/);

    // 16x16 with transparent corner pixel (0,0) OUTSIDE inscribed circle -> passes opacity check
    const cornerTransparentPng = createRgbaPng(16, 16, (x, y) =>
      x === 0 && y === 0 ? [0, 0, 0, 0] : [20, 40, 80, 255],
    );
    assert.equal(
      analyzePxrcIconBackground('icon_bg.png', cornerTransparentPng, { require1024: false }).length,
      0,
    );

    // Dimension enforcement when require1024 is true
    const dimFindings = lintBinaryBuffer('icon_bg.png', cornerTransparentPng);
    assert.equal(dimFindings.length, 1);
    assert.match(dimFindings[0].message, /16x16/);
  });

  it('SP-ELF-16K checks arm64-v8a ELF64 PT_LOAD 16 KB (0x4000) page alignment', () => {
    const unaligned4k = createSyntheticElf({ elfClass: 2, eMachine: 183, pAlign: 0x1000n });
    const bad = analyzeElf16kAlignment('libnative.so', unaligned4k);
    assert.equal(bad.length, 1);
    assert.equal(bad[0].ruleId, 'SP-ELF-16K');
    assert.match(bad[0].message, /0x1000/);

    const elf32 = createSyntheticElf({ elfClass: 1 });
    assert.equal(analyzeElf16kAlignment('lib32.so', elf32).length, 1);

    const aligned16k = createSyntheticElf({ elfClass: 2, eMachine: 183, pAlign: 0x4000n });
    assert.equal(analyzeElf16kAlignment('libgood.so', aligned16k).length, 0);
  });

  it('SP-VIBELAB-001 verifies delivered asset dimensions referenced in vibelab.yaml', () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'spatial-lint-vibelab-'));
    try {
      const badPoster = createRgbaPng(800, 600, () => [20, 30, 40, 255]);
      fs.writeFileSync(path.join(tmpDir, 'poster.png'), badPoster);
      const yamlPath = path.join(tmpDir, 'vibelab.yaml');
      const yaml = `wide_poster: poster.png\nsquare_poster: missing_square.png\n`;
      fs.writeFileSync(yamlPath, yaml);
      const findings = lintSource(yamlPath, yaml);
      assert.equal(findings.filter(f => f.ruleId === 'SP-VIBELAB-001').length, 2);
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  });

  it('SP-ANDROID-003 flags commented-out PICO perception permissions conflicting with vibelab.yaml', () => {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'spatial-lint-sp003-'));
    try {
      const manifestDir = path.join(tmpDir, 'app', 'src', 'main');
      fs.mkdirSync(manifestDir, { recursive: true });
      fs.writeFileSync(
        path.join(tmpDir, 'vibelab.yaml'),
        'build:\n  features:\n    - eye_tracking\n    - hand_tracking\n    - mixed_reality\n',
      );
      const manifestPath = path.join(manifestDir, 'AndroidManifest.xml');
      const manifest = `
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
          <uses-feature android:name="android.hardware.vr.headtracking" android:required="false" android:version="1" />
          <!-- <uses-permission android:name="com.picovr.permission.EYE_TRACKING" /> -->
          <!-- <uses-permission android:name="com.picovr.permission.SPATIAL_DATA" /> -->
          <uses-permission android:name="com.picovr.permission.HAND_TRACKING" />
          <application android:name=".SpatialApplication">
            <meta-data android:name="pico.spatial.use_experimental_api" android:value="1" />
          </application>
        </manifest>
      `;
      fs.writeFileSync(manifestPath, manifest);
      const findings = lintSource(manifestPath, manifest).filter(f => f.ruleId === 'SP-ANDROID-003');
      assert.equal(findings.length, 2);
      assert.match(findings[0].message, /EYE_TRACKING/);
      assert.match(findings[1].message, /SPATIAL_DATA/);
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  });

  it('SP-WEBSPATIAL-001 flags disallowed WebSpatial <Ornament> top/topFront/topBack anchors', () => {
    const badTsx = `
      export const Hud = () => (
        <div>
          <Ornament anchor="top">Top Bar</Ornament>
          <Ornament contentAlignment="topFront">Front</Ornament>
          <sui-ornament position="topBack"></sui-ornament>
          <Ornament anchor="bottom">Allowed Bottom</Ornament>
          <Ornament anchor="leading">Allowed Leading</Ornament>
        </div>
      );
    `;
    const findings = lintSource('Hud.tsx', badTsx).filter(f => f.ruleId === 'SP-WEBSPATIAL-001');
    assert.equal(findings.length, 3);
  });

  it('SP-ANDROID-004 flags release cleartextTrafficPermitted="true" outside RFC1918/loopback while allowing loopback & RFC1918', () => {
    const lanHost = ['192', '168', '1', '50'].join('.');
    const emuHost = ['10', '0', '2', '2'].join('.');
    const badNetSec = `
      <network-security-config>
        <base-config cleartextTrafficPermitted="true" />
        <domain-config cleartextTrafficPermitted="true">
          <domain includeSubdomains="true">api.example.com</domain>
        </domain-config>
        <debug-overrides>
          <domain-config cleartextTrafficPermitted="true">
            <domain>staging.example.com</domain>
          </domain-config>
        </debug-overrides>
      </network-security-config>
    `;
    const badFindings = lintSource('app/src/main/res/xml/network_security_config.xml', badNetSec).filter(
      f => f.ruleId === 'SP-ANDROID-004',
    );
    assert.equal(badFindings.length, 2);

    const goodNetSec = `
      <network-security-config>
        <base-config cleartextTrafficPermitted="false" />
        <domain-config cleartextTrafficPermitted="true">
          <domain includeSubdomains="false">127.0.0.1</domain>
          <domain includeSubdomains="false">localhost</domain>
          <domain includeSubdomains="false">${lanHost}</domain>
          <domain includeSubdomains="false">${emuHost}</domain>
        </domain-config>
      </network-security-config>
    `;
    assert.equal(
      lintSource('app/src/main/res/xml/network_security_config.xml', goodNetSec).filter(
        f => f.ruleId === 'SP-ANDROID-004',
      ).length,
      0,
    );

    const badManifest = `
      <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        <application android:usesCleartextTraffic="true" />
      </manifest>
    `;
    assert.equal(
      lintSource('app/src/main/AndroidManifest.xml', badManifest, { checkAssetFiles: false }).filter(
        f => f.ruleId === 'SP-ANDROID-004',
      ).length,
      1,
    );
    assert.equal(
      lintSource('app/src/debug/AndroidManifest.xml', badManifest, { checkAssetFiles: false }).filter(
        f => f.ruleId === 'SP-ANDROID-004',
      ).length,
      0,
    );
  });

  it('honors inline spatial-lint-disable-next-line and file-wide suppressions', () => {
    const suppressedCss = `
      /* spatial-lint-disable-next-line CE-001 */
      .window { background: #ffffff; }
    `;
    assert.equal(lintSource('ok.css', suppressedCss).length, 0);

    const suppressedTsx = `
      // spatial-lint-disable SP-A11Y-001
      export const Input = () => <input autoFocus />;
    `;
    assert.equal(lintSource('ok.tsx', suppressedTsx).length, 0);
  });
});
