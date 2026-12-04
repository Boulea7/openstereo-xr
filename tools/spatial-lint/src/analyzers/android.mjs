import fs from 'node:fs';
import path from 'node:path';
import {
  createFinding,
  getLineText,
  indexToLineCol,
  stripCodeCommentsPreserveLines,
  stripXmlCommentsPreserveLines,
} from '../utils.mjs';

const PERCEPTION_PERMISSION_RULES = [
  {
    permission: 'com.picovr.permission.EYE_TRACKING',
    vibelabRe: /\b(?:eye_tracking|eye-tracking|EYE_TRACKING)\b/i,
  },
  {
    permission: 'com.picovr.permission.HAND_TRACKING',
    vibelabRe: /\b(?:hand_tracking|hand-tracking|HAND_TRACKING)\b/i,
  },
  {
    permission: 'com.picovr.permission.SPATIAL_DATA',
    vibelabRe: /\b(?:spatial_data|spatial-data|mixed_reality|mixed-reality|SPATIAL_DATA)\b|style\s*:\s*["']?mixed["']?/i,
  },
  {
    permission: 'com.picovr.permission.SCENE_UNDERSTANDING',
    vibelabRe: /\b(?:scene_understanding|scene-understanding|SCENE_UNDERSTANDING)\b/i,
  },
  {
    permission: 'com.picovr.permission.FACE_TRACKING',
    vibelabRe: /\b(?:face_tracking|face-tracking|FACE_TRACKING)\b/i,
  },
  {
    permission: 'com.picovr.permission.BODY_TRACKING',
    vibelabRe: /\b(?:body_tracking|body-tracking|BODY_TRACKING)\b/i,
  },
  {
    permission: 'com.picovr.permission.PASSTHROUGH',
    vibelabRe: /\b(?:passthrough|mixed_reality|mixed-reality|PASSTHROUGH)\b|style\s*:\s*["']?mixed["']?/i,
  },
  {
    permission: 'android.permission.CAMERA',
    vibelabRe: /\b(?:camera|vst_camera|spatialml|CAMERA)\b/i,
  },
  {
    permission: 'android.permission.RECORD_AUDIO',
    vibelabRe: /\b(?:microphone|voice|RECORD_AUDIO)\b/i,
  },
];

/**
 * Locate and read a sibling or ancestor `vibelab.yaml` / `vibelab.yml` (up to 4 levels up).
 * @param {string} manifestPath
 * @returns {{ path: string, source: string } | null}
 */
function findNearbyVibeLabYaml(manifestPath) {
  let dir = path.dirname(path.resolve(manifestPath));
  for (let depth = 0; depth <= 4; depth++) {
    for (const candidate of ['vibelab.yaml', 'vibelab.yml']) {
      const full = path.join(dir, candidate);
      if (fs.existsSync(full)) {
        try {
          return { path: full, source: fs.readFileSync(full, 'utf8') };
        } catch {
          return null;
        }
      }
    }
    const parent = path.dirname(dir);
    if (parent === dir) break;
    dir = parent;
  }
  return null;
}

function isDebugBuildPath(filePath) {
  const norm = filePath.replace(/\\/g, '/').toLowerCase();
  return norm.includes('/src/debug/') || norm.includes('/debug/');
}

/**
 * Return true when host is loopback (`localhost`, `127.x.x.x`, `::1`), RFC1918 private IPv4,
 * or local mDNS/LAN suffix (`.local`, `.lan`, `.home.arpa`).
 * Uses numeric octet parsing so zero private IP literals appear in source.
 * @param {string} rawHost
 * @returns {boolean}
 */
export function isLoopbackOrRFC1918Host(rawHost) {
  const host = rawHost.trim().toLowerCase().replace(/^\[|\]$/g, '');
  if (!host) return false;
  if (
    host === 'localhost' ||
    host === 'localhost.localdomain' ||
    host === '::1' ||
    host.endsWith('.local') ||
    host.endsWith('.lan') ||
    host.endsWith('.home.arpa')
  ) {
    return true;
  }
  const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
  if (!m) return false;
  const [a, b, c, d] = [Number(m[1]), Number(m[2]), Number(m[3]), Number(m[4])];
  if (a > 255 || b > 255 || c > 255 || d > 255) return false;
  if (a === 127) return true; // Loopback 127.0.0.0/8
  if (a === 10) return true; // RFC1918 10/8
  if (a === 172 && b >= 16 && b <= 31) return true; // RFC1918 172.16/12
  if (a === 192 && b === 168) return true; // RFC1918 192.168/16
  return false;
}

/**
 * Analyze AndroidManifest.xml for PICO Spatial / XR compliance:
 * - SP-ANDROID-001: android.hardware.vr.headtracking, pico.spatial.use_experimental_api, spatial configChanges
 * - SP-ANDROID-003: Commented-out PICO perception permissions conflicting with vibelab.yaml
 * - SP-ANDROID-004: Release android:usesCleartextTraffic="true" outside RFC1918/loopback
 * - CE-006: Delivered drawable/mipmap icon asset check (when res/ directory exists alongside manifest)
 *
 * @param {string} filePath
 * @param {string} source
 * @param {{ checkAssetFiles?: boolean, vibelabSource?: string }} [options]
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeAndroidManifest(filePath, source, options = {}) {
  const checkAssetFiles = options.checkAssetFiles !== false;
  const cleaned = stripXmlCommentsPreserveLines(source);
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  // SP-ANDROID-004: Global release android:usesCleartextTraffic="true" (outside debug source sets)
  if (!isDebugBuildPath(filePath)) {
    const clearMatch = /android:usesCleartextTraffic\s*=\s*["']true["']/i.exec(cleaned);
    if (clearMatch) {
      const loc = indexToLineCol(cleaned, clearMatch.index);
      findings.push(
        createFinding({
          ruleId: 'SP-ANDROID-004',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Release AndroidManifest.xml enables global android:usesCleartextTraffic="true" outside RFC1918/loopback; use android:networkSecurityConfig="@xml/network_security_config" scoped strictly to localhost/RFC1918.',
          snippet: getLineText(source, loc.line),
        }),
      );
    }
  }

  // SP-ANDROID-003: Commented-out PICO perception permissions conflicting with vibelab.yaml
  const vibelabText =
    typeof options.vibelabSource === 'string'
      ? options.vibelabSource
      : checkAssetFiles && fs.existsSync(filePath)
        ? (findNearbyVibeLabYaml(filePath)?.source ?? '')
        : '';

  if (vibelabText) {
    const commentRegex = /<!--([\s\S]*?)-->/g;
    let cm;
    while ((cm = commentRegex.exec(source)) !== null) {
      const commentBody = cm[1];
      const permRe = /<uses-permission\b[^>]*android:name\s*=\s*["']([^"']+)["']/gi;
      let pm;
      while ((pm = permRe.exec(commentBody)) !== null) {
        const permName = pm[1].trim();
        const rule = PERCEPTION_PERMISSION_RULES.find(r => r.permission === permName);
        if (!rule) continue;
        // Skip if this permission is already actively declared outside comments
        const activeRe = new RegExp(
          `<uses-permission\\b[^>]*android:name\\s*=\\s*["']${permName.replace(/\./g, '\\.')}["']`,
          'i',
        );
        if (activeRe.test(cleaned)) continue;
        if (rule.vibelabRe.test(vibelabText)) {
          const absIdx = cm.index + 4 + pm.index;
          const loc = indexToLineCol(source, absIdx);
          findings.push(
            createFinding({
              ruleId: 'SP-ANDROID-003',
              severity: 'error',
              file: filePath,
              line: loc.line,
              column: loc.column,
              message: `Commented-out perception permission "${permName}" conflicts with spatial capability declared in vibelab.yaml.`,
              snippet: getLineText(source, loc.line),
            }),
          );
        }
      }
    }
  }

  const isSpatialManifest =
    /pico\.spatial\.|com\.picovr\.|pvr\.app\.type|SpatialLaunchActivity|SpatialAdapterPlayerActivity|org\.khronos\.openxr/i.test(
      cleaned,
    );
  if (!isSpatialManifest) {
    return findings;
  }

  const isSpatialCompose =
    /pico\.spatial\.windowcontainer\.(?:id|style)|SpatialLaunchActivity|SpatialApplication/i.test(
      cleaned,
    ) && !/SpatialAdapterPlayerActivity|unityplayer\.UnityActivity/i.test(cleaned);

  // 1. android.hardware.vr.headtracking
  if (!/uses-feature[^>]*android:name\s*=\s*["']android\.hardware\.vr\.headtracking["']/i.test(cleaned)) {
    const manifestMatch = /<manifest\b/.exec(cleaned);
    const loc = manifestMatch ? indexToLineCol(cleaned, manifestMatch.index) : { line: 1, column: 1 };
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-001',
        severity: 'warning',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'XR AndroidManifest.xml is missing <uses-feature android:name="android.hardware.vr.headtracking" android:required="false" android:version="1" />.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 2. pico.spatial.use_experimental_api (SDK 6.3.4+ Spatial Compose)
  if (
    isSpatialCompose &&
    !/meta-data[^>]*android:name\s*=\s*["']pico\.spatial\.use_experimental_api["']/i.test(cleaned)
  ) {
    const appMatch = /<application\b/.exec(cleaned);
    const loc = appMatch ? indexToLineCol(cleaned, appMatch.index) : { line: 1, column: 1 };
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-001',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Spatial Compose AndroidManifest.xml is missing <meta-data android:name="pico.spatial.use_experimental_api" android:value="1" /> inside <application> (required by PICO Spatial SDK 6.3.4+).',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 3. Spatial Compose activity configChanges guard against resize recreation flicker
  if (isSpatialCompose) {
    const activityRegex = /<activity\b([\s\S]*?)>/gi;
    let m;
    while ((m = activityRegex.exec(cleaned)) !== null) {
      const attrs = m[1];
      const hasConfigChanges = /android:configChanges\s*=\s*["']([^"']+)["']/i.exec(attrs);
      const loc = indexToLineCol(cleaned, m.index);
      if (!hasConfigChanges) {
        findings.push(
          createFinding({
            ruleId: 'SP-ANDROID-001',
            severity: 'warning',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message:
              'Spatial Compose <activity> is missing android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density|uiMode|keyboardHidden|navigation|keyboard" to prevent window-resize recreations.',
            snippet: getLineText(source, loc.line),
          }),
        );
      } else {
        const val = hasConfigChanges[1];
        const requiredTokens = ['screenSize', 'smallestScreenSize', 'screenLayout', 'orientation', 'density'];
        const missing = requiredTokens.filter(t => !val.includes(t));
        if (missing.length > 0) {
          findings.push(
            createFinding({
              ruleId: 'SP-ANDROID-001',
              severity: 'warning',
              file: filePath,
              line: loc.line,
              column: loc.column,
              message: `Spatial Compose <activity> android:configChanges is missing: ${missing.join(', ')}.`,
              snippet: getLineText(source, loc.line),
            }),
          );
        }
      }
    }
  }

  // 4. CE-006: Check referenced android:icon exists in local res/ when res/ is present (skip Unity overlay manifest)
  const isUnityOverlay = /package\s*=\s*["']com\.unity3d\.player["']/.test(cleaned);
  if (checkAssetFiles && !isUnityOverlay && fs.existsSync(filePath)) {
    const iconMatch = /android:icon\s*=\s*["']@(drawable|mipmap)\/([a-zA-Z0-9_]+)["']/.exec(cleaned);
    if (iconMatch) {
      const resType = iconMatch[1];
      const resName = iconMatch[2];
      const resDir = path.resolve(path.dirname(filePath), 'res');
      if (fs.existsSync(resDir)) {
        const resFolders = fs
          .readdirSync(resDir, { withFileTypes: true })
          .filter(d => d.isDirectory() && (d.name === resType || d.name.startsWith(`${resType}-`)));
        let found = false;
        for (const folder of resFolders) {
          const files = fs.readdirSync(path.join(resDir, folder.name));
          if (files.some(f => f.startsWith(`${resName}.`))) {
            found = true;
            break;
          }
        }
        if (!found) {
          const loc = indexToLineCol(cleaned, iconMatch.index);
          findings.push(
            createFinding({
              ruleId: 'CE-006',
              file: filePath,
              line: loc.line,
              column: loc.column,
              message: `android:icon="@${resType}/${resName}" does not resolve to any delivered file under res/${resType}*/.`,
              snippet: getLineText(source, loc.line),
            }),
          );
        }
      }
    }
  }

  return findings;
}

/**
 * Analyze Android `network_security_config.xml` for release cleartext traffic outside RFC1918/loopback.
 * - SP-ANDROID-004
 *
 * @param {string} filePath
 * @param {string} source
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeNetworkSecurityConfig(filePath, source) {
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];
  if (isDebugBuildPath(filePath)) {
    return findings;
  }

  const cleaned = stripXmlCommentsPreserveLines(source);
  if (!/<network-security-config\b/i.test(cleaned)) {
    return findings;
  }

  // Strip <debug-overrides>...</debug-overrides> while preserving newlines (debug-only rules are safe).
  const releaseXml = cleaned.replace(/<debug-overrides\b[\s\S]*?<\/debug-overrides>/gi, m =>
    m.replace(/[^\n]/g, ' '),
  );

  // 1. Flag <base-config cleartextTrafficPermitted="true"> in release configs.
  const baseRe = /<base-config\b[^>]*\bcleartextTrafficPermitted\s*=\s*["']true["'][^>]*>/gi;
  let bm;
  while ((bm = baseRe.exec(releaseXml)) !== null) {
    const loc = indexToLineCol(releaseXml, bm.index);
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-004',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Release <base-config cleartextTrafficPermitted="true"> permits cleartext HTTP to public internet hosts outside RFC1918/loopback.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 2. Inspect <domain-config cleartextTrafficPermitted="true"> entries and verify every <domain> is loopback or RFC1918.
  const domCfgRe = /<domain-config\b([^>]*)>([\s\S]*?)<\/domain-config>/gi;
  let dcm;
  while ((dcm = domCfgRe.exec(releaseXml)) !== null) {
    const attrs = dcm[1];
    const body = dcm[2];
    if (!/\bcleartextTrafficPermitted\s*=\s*["']true["']/i.test(attrs)) {
      continue;
    }

    const domainRe = /<domain\b[^>]*>([^<]+)<\/domain>/gi;
    const domains = [];
    let dm;
    while ((dm = domainRe.exec(body)) !== null) {
      domains.push({ host: dm[1].trim(), relIdx: dm.index });
    }

    if (domains.length === 0) {
      const loc = indexToLineCol(releaseXml, dcm.index);
      findings.push(
        createFinding({
          ruleId: 'SP-ANDROID-004',
          severity: 'error',
          file: filePath,
          line: loc.line,
          column: loc.column,
          message:
            'Release <domain-config cleartextTrafficPermitted="true"> declares no loopback/RFC1918 <domain> entries.',
          snippet: getLineText(source, loc.line),
        }),
      );
      continue;
    }

    const bodyStart = dcm.index + dcm[0].indexOf('>') + 1;
    for (const d of domains) {
      if (!isLoopbackOrRFC1918Host(d.host)) {
        const loc = indexToLineCol(releaseXml, bodyStart + d.relIdx);
        findings.push(
          createFinding({
            ruleId: 'SP-ANDROID-004',
            severity: 'error',
            file: filePath,
            line: loc.line,
            column: loc.column,
            message: `Release cleartextTrafficPermitted="true" targets non-RFC1918/non-loopback host "${d.host}".`,
            snippet: getLineText(source, loc.line),
          }),
        );
      }
    }
  }

  return findings;
}

/**
 * Analyze build.gradle.kts / build.gradle for 64-bit arm64-v8a & 16 KB JNI nativeLibs compliance.
 * - SP-ANDROID-002
 *
 * @param {string} filePath
 * @param {string} source
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeGradle(filePath, source) {
  const cleaned = stripCodeCommentsPreserveLines(source);
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  // Only inspect Android application modules (skip root plugin declarations)
  const isAppModule =
    /\bcom\.android\.application\b|\bandroid\.application\b|\bapplicationId\s*=/.test(cleaned) &&
    /\bandroid\s*\{/.test(cleaned);
  if (!isAppModule) {
    return findings;
  }

  // 1. Flag 32-bit ABIs (armeabi-v7a / x86)
  const badAbiRegex = /["'](armeabi-v7a|armeabi|x86)["']/g;
  let abiMatch;
  while ((abiMatch = badAbiRegex.exec(cleaned)) !== null) {
    const loc = indexToLineCol(cleaned, abiMatch.index);
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-002',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message: `32-bit ABI "${abiMatch[1]}" is rejected on PICO OS 6 / Space Pro; restrict abiFilters strictly to "arm64-v8a".`,
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 2. Require explicit arm64-v8a abiFilter
  if (!/["']arm64-v8a["']/.test(cleaned)) {
    const dcMatch = /\bdefaultConfig\s*\{/.exec(cleaned);
    const loc = dcMatch ? indexToLineCol(cleaned, dcMatch.index) : { line: 1, column: 1 };
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-002',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Android application module is missing ndk { abiFilters.add("arm64-v8a") } for 64-bit PICO Space Pro packaging.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 3. Flag legacy compressed JNI packaging (breaks 16 KB ELF page alignment on Android 15/16 & Vibe Lab)
  const legacyTrueMatch = /\buseLegacyPackaging\s*=\s*true\b|\bextractNativeLibs\s*=\s*true\b/.exec(
    cleaned,
  );
  if (legacyTrueMatch) {
    const loc = indexToLineCol(cleaned, legacyTrueMatch.index);
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-002',
        severity: 'error',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'useLegacyPackaging = true / extractNativeLibs = true breaks 16 KB ELF page alignment required by Android 16 & PICO Vibe Lab.',
        snippet: getLineText(source, loc.line),
      }),
    );
  } else if (!/jniLibs\s*\{[\s\S]*?useLegacyPackaging\s*=\s*false/m.test(cleaned)) {
    const androidMatch = /\bandroid\s*\{/.exec(cleaned);
    const loc = androidMatch ? indexToLineCol(cleaned, androidMatch.index) : { line: 1, column: 1 };
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-002',
        severity: 'warning',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          '16 KB JNI alignment hint: add packaging { jniLibs { useLegacyPackaging = false } } so arm64-v8a .so libraries stay uncompressed and 16 KB page-aligned.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  // 4. Spatial asset noCompress check when Spatial SDK dependencies are used
  const usesSpatialSdk = /spatial|com\.pico\.spatial/.test(cleaned);
  if (usesSpatialSdk && !/\bnoCompress\b/.test(cleaned)) {
    const androidMatch = /\bandroid\s*\{/.exec(cleaned);
    const loc = androidMatch ? indexToLineCol(cleaned, androidMatch.index) : { line: 1, column: 1 };
    findings.push(
      createFinding({
        ruleId: 'SP-ANDROID-002',
        severity: 'warning',
        file: filePath,
        line: loc.line,
        column: loc.column,
        message:
          'Spatial SDK module is missing androidResources { noCompress += listOf(".bundle", ".glb", ".ktx", ".usdz") } for 3D asset streaming.',
        snippet: getLineText(source, loc.line),
      }),
    );
  }

  return findings;
}
