import fs from 'node:fs';
import path from 'node:path';
import { createFinding, indexToLineCol } from '../utils.mjs';

/**
 * Determine whether a JSON/webmanifest file is a Web App Manifest (as opposed to e.g. Unity Packages/manifest.json).
 * @param {string} filePath
 * @param {Record<string, unknown>} data
 * @returns {boolean}
 */
export function isWebAppManifest(filePath, data) {
  const normalized = filePath.replace(/\\/g, '/');
  if (normalized.endsWith('.webmanifest')) return true;
  if (normalized.includes('/Packages/manifest.json')) return false;
  if (data && typeof data === 'object' && 'dependencies' in data && !('start_url' in data) && !('xr_main_scene' in data)) {
    return false;
  }
  return Boolean(
    data &&
      typeof data === 'object' &&
      ('start_url' in data ||
        'display' in data ||
        'short_name' in data ||
        'xr_main_scene' in data ||
        'xrMainScene' in data),
  );
}

/**
 * Find 1-based line number of a JSON key in source text.
 * @param {string} source
 * @param {string} key
 * @returns {number}
 */
function findKeyLine(source, key) {
  const match = new RegExp(`"${key.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}"\\s*:`).exec(source);
  if (!match) return 1;
  return indexToLineCol(source, match.index).line;
}

/**
 * Analyze WebSpatial app.webmanifest / manifest.webmanifest / Web App manifest.json.
 * Checks:
 * - SP-MANIFEST-001: xr_main_scene presence and snake_case syntax
 * - SP-MANIFEST-002: xr_main_scene.baseplate_visibility === "hidden"
 * - CE-006: Delivered icon assets resolve on disk
 *
 * @param {string} filePath
 * @param {string} source
 * @param {{ checkAssetFiles?: boolean }} [options]
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeManifest(filePath, source, options = {}) {
  const checkAssetFiles = options.checkAssetFiles !== false;
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  /** @type {Record<string, any>} */
  let data;
  try {
    data = JSON.parse(source);
  } catch (err) {
    findings.push(
      createFinding({
        ruleId: 'SP-MANIFEST-001',
        file: filePath,
        line: 1,
        message: `Invalid JSON in WebSpatial manifest: ${err instanceof Error ? err.message : String(err)}`,
      }),
    );
    return findings;
  }

  if (!isWebAppManifest(filePath, data)) {
    return findings;
  }

  // SP-MANIFEST-001: xr_main_scene required in snake_case
  if (data.xrMainScene && !data.xr_main_scene) {
    findings.push(
      createFinding({
        ruleId: 'SP-MANIFEST-001',
        file: filePath,
        line: findKeyLine(source, 'xrMainScene'),
        message:
          'Found camelCase "xrMainScene"; PICO OS 6 Space Web App Runtime strictly requires snake_case "xr_main_scene".',
      }),
    );
  } else if (!data.xr_main_scene || typeof data.xr_main_scene !== 'object') {
    findings.push(
      createFinding({
        ruleId: 'SP-MANIFEST-001',
        file: filePath,
        line: 1,
        message:
          'WebSpatial manifest is missing "xr_main_scene"; PICO OS 6 SpaceWebAppRuntime will fall back to a flat 2D browser sheet.',
      }),
    );
  } else {
    const scene = data.xr_main_scene;
    const sceneLine = findKeyLine(source, 'xr_main_scene');

    // Check camelCase inner fields too
    for (const [badKey, goodKey] of [
      ['baseplateVisibility', 'baseplate_visibility'],
      ['defaultSize', 'default_size'],
      ['worldScaling', 'world_scaling'],
      ['worldAlignment', 'world_alignment'],
    ]) {
      if (badKey in scene && !(goodKey in scene)) {
        findings.push(
          createFinding({
            ruleId: badKey === 'baseplateVisibility' ? 'SP-MANIFEST-002' : 'SP-MANIFEST-001',
            file: filePath,
            line: findKeyLine(source, badKey),
            message: `Found camelCase "${badKey}" inside "xr_main_scene"; use snake_case "${goodKey}".`,
          }),
        );
      }
    }

    // SP-MANIFEST-002: baseplate_visibility: "hidden"
    if (scene.baseplate_visibility !== 'hidden') {
      const line =
        'baseplate_visibility' in scene ? findKeyLine(source, 'baseplate_visibility') : sceneLine;
      findings.push(
        createFinding({
          ruleId: 'SP-MANIFEST-002',
          file: filePath,
          line,
          message:
            scene.baseplate_visibility == null
              ? '"xr_main_scene" is missing "baseplate_visibility": "hidden" — PICO OS 6 will render an opaque system slab behind your spatial UI.'
              : `"xr_main_scene.baseplate_visibility" is "${scene.baseplate_visibility}"; set it to "hidden" to expose Cloud Crystal translucent glass cleanly.`,
        }),
      );
    }
  }

  // CE-006: Delivered icon assets
  if (Array.isArray(data.icons) && checkAssetFiles && fs.existsSync(filePath)) {
    const manifestDir = path.dirname(filePath);
    for (const icon of data.icons) {
      if (!icon || typeof icon.src !== 'string') continue;
      const src = icon.src.trim();
      if (!src || /^(https?:|data:|blob:)/i.test(src)) continue;

      const relPath = src.startsWith('/') ? src.slice(1) : src;
      const candidatePaths = [
        path.resolve(manifestDir, relPath),
        path.resolve(manifestDir, '..', 'public', relPath),
        path.resolve(manifestDir, '..', relPath),
      ];
      const exists = candidatePaths.some(p => fs.existsSync(p));
      if (!exists) {
        findings.push(
          createFinding({
            ruleId: 'CE-006',
            file: filePath,
            line: findKeyLine(source, 'icons'),
            message: `Manifest icon "${src}" does not resolve to a delivered file alongside the manifest.`,
          }),
        );
      }
    }
  }

  return findings;
}
