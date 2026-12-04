import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { createFinding, indexToLineCol } from '../utils.mjs';

const PNG_SIG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
const ELF_MAGIC = Buffer.from([0x7f, 0x45, 0x4c, 0x46]);

export const ICON_BG_FILENAME_RE =
  /(?:icon.*(?:bg|background)|(?:bg|background).*icon|ic_launcher_background|layer_0|layer_bg|r1001.*bg)\.png$/i;

/**
 * Paeth predictor per PNG specification (RFC 2083).
 * @param {number} a
 * @param {number} b
 * @param {number} c
 */
function paethPredictor(a, b, c) {
  const p = a + b - c;
  const pa = Math.abs(p - a);
  const pb = Math.abs(p - b);
  const pc = Math.abs(p - c);
  if (pa <= pb && pa <= pc) return a;
  if (pb <= pc) return b;
  return c;
}

/**
 * Decode a PNG buffer (non-interlaced, 8-bit/16-bit Grayscale/RGB/Indexed/GA/RGBA)
 * into `{ width, height, colorType, bitDepth, hasAlphaChannel, getAlpha(x, y) }`.
 * Zero external dependencies — uses only `node:zlib`.
 *
 * @param {Buffer} buf
 */
export function decodePngMetaAndAlpha(buf) {
  if (buf.length < 33 || !buf.subarray(0, 8).equals(PNG_SIG)) {
    throw new Error('Not a valid PNG file (missing PNG signature).');
  }

  let offset = 8;
  let width = 0;
  let height = 0;
  let bitDepth = 0;
  let colorType = 0;
  let interlace = 0;
  /** @type {Buffer[]} */
  const idatChunks = [];
  /** @type {Buffer | null} */
  let trnsChunk = null;

  while (offset + 8 <= buf.length) {
    const length = buf.readUInt32BE(offset);
    const type = buf.subarray(offset + 4, offset + 8).toString('ascii');
    const dataStart = offset + 8;
    const dataEnd = dataStart + length;
    if (dataEnd > buf.length) break;
    const chunkData = buf.subarray(dataStart, dataEnd);

    if (type === 'IHDR' && length >= 13) {
      width = chunkData.readUInt32BE(0);
      height = chunkData.readUInt32BE(4);
      bitDepth = chunkData[8];
      colorType = chunkData[9];
      interlace = chunkData[12];
    } else if (type === 'IDAT') {
      idatChunks.push(chunkData);
    } else if (type === 'tRNS') {
      trnsChunk = chunkData;
    } else if (type === 'IEND') {
      break;
    }

    offset = dataEnd + 4; // skip CRC
  }

  if (width <= 0 || height <= 0) {
    throw new Error('Invalid PNG IHDR dimensions.');
  }

  const hasExplicitAlpha = colorType === 4 || colorType === 6;
  const hasTransparencyChunk = trnsChunk !== null;

  // Fast path: opaque RGB (2) or Grayscale (0) without tRNS is guaranteed alpha === 255 everywhere!
  if (!hasExplicitAlpha && !hasTransparencyChunk) {
    return {
      width,
      height,
      bitDepth,
      colorType,
      interlace,
      hasAlphaChannel: false,
      checkInscribedCircleOpacity() {
        return { opaque: true, transparentPixels: 0, checkedPixels: 0, firstViolation: null };
      },
    };
  }

  if (interlace !== 0) {
    return {
      width,
      height,
      bitDepth,
      colorType,
      interlace,
      hasAlphaChannel: true,
      checkInscribedCircleOpacity() {
        return {
          opaque: false,
          transparentPixels: -1,
          checkedPixels: 0,
          firstViolation: null,
          unsupportedInterlace: true,
        };
      },
    };
  }

  const raw = zlib.inflateSync(Buffer.concat(idatChunks));
  const channels = colorType === 6 ? 4 : colorType === 4 ? 2 : colorType === 2 ? 3 : 1;
  const bytesPerSample = bitDepth === 16 ? 2 : 1;
  const bpp = Math.max(1, Math.ceil((channels * bitDepth) / 8));
  const rowBytes = Math.ceil((width * channels * bitDepth) / 8);
  const stride = rowBytes + 1;

  if (raw.length < stride * height) {
    throw new Error('Truncated PNG IDAT payload.');
  }

  const pixels = Buffer.alloc(rowBytes * height);

  for (let y = 0; y < height; y++) {
    const filterType = raw[y * stride];
    const srcOff = y * stride + 1;
    const dstOff = y * rowBytes;
    const prevOff = (y - 1) * rowBytes;

    for (let x = 0; x < rowBytes; x++) {
      const filt = raw[srcOff + x];
      const a = x >= bpp ? pixels[dstOff + x - bpp] : 0;
      const b = y > 0 ? pixels[prevOff + x] : 0;
      const c = x >= bpp && y > 0 ? pixels[prevOff + x - bpp] : 0;

      let recon;
      if (filterType === 0) recon = filt;
      else if (filterType === 1) recon = (filt + a) & 0xff;
      else if (filterType === 2) recon = (filt + b) & 0xff;
      else if (filterType === 3) recon = (filt + ((a + b) >> 1)) & 0xff;
      else if (filterType === 4) recon = (filt + paethPredictor(a, b, c)) & 0xff;
      else throw new Error(`Unsupported PNG filter type ${filterType}`);

      pixels[dstOff + x] = recon;
    }
  }

  const getAlpha = (x, y) => {
    const rowOff = y * rowBytes;
    if (colorType === 6) {
      // RGBA
      return pixels[rowOff + x * 4 * bytesPerSample + 3 * bytesPerSample];
    }
    if (colorType === 4) {
      // Gray + Alpha
      return pixels[rowOff + x * 2 * bytesPerSample + bytesPerSample];
    }
    if (colorType === 3 && trnsChunk) {
      // Indexed palette (8-bit)
      const idx = bitDepth === 8 ? pixels[rowOff + x] : 0;
      return idx < trnsChunk.length ? trnsChunk[idx] : 255;
    }
    if (colorType === 2 && trnsChunk && trnsChunk.length >= 6) {
      const r = pixels[rowOff + x * 3 * bytesPerSample];
      const g = pixels[rowOff + x * 3 * bytesPerSample + bytesPerSample];
      const b = pixels[rowOff + x * 3 * bytesPerSample + 2 * bytesPerSample];
      const tr = trnsChunk.readUInt16BE(0) & 0xff;
      const tg = trnsChunk.readUInt16BE(2) & 0xff;
      const tb = trnsChunk.readUInt16BE(4) & 0xff;
      return r === tr && g === tg && b === tb ? 0 : 255;
    }
    if (colorType === 0 && trnsChunk && trnsChunk.length >= 2) {
      const v = pixels[rowOff + x * bytesPerSample];
      const tv = trnsChunk.readUInt16BE(0) & 0xff;
      return v === tv ? 0 : 255;
    }
    return 255;
  };

  return {
    width,
    height,
    bitDepth,
    colorType,
    interlace,
    hasAlphaChannel: true,
    checkInscribedCircleOpacity() {
      const cx = (width - 1) / 2;
      const cy = (height - 1) / 2;
      // Inscribed circle radius inset by 0.5px to avoid aliasing outside the mathematical disk
      const r = Math.min(width, height) / 2 - 0.5;
      const rSq = r * r;

      let checkedPixels = 0;
      let transparentPixels = 0;
      /** @type {{ x: number, y: number, alpha: number } | null} */
      let firstViolation = null;

      for (let y = 0; y < height; y++) {
        const dy = y - cy;
        const dySq = dy * dy;
        for (let x = 0; x < width; x++) {
          const dx = x - cx;
          if (dx * dx + dySq <= rSq) {
            checkedPixels++;
            const alpha = getAlpha(x, y);
            if (alpha < 255) {
              transparentPixels++;
              if (!firstViolation) {
                firstViolation = { x, y, alpha };
              }
            }
          }
        }
      }

      return {
        opaque: transparentPixels === 0,
        transparentPixels,
        checkedPixels,
        firstViolation,
      };
    },
  };
}

/**
 * Read image width/height from a PNG or JPEG header without external libraries.
 * @param {Buffer} buf
 * @returns {{ format: 'png' | 'jpeg', width: number, height: number } | null}
 */
export function readImageDimensions(buf) {
  if (buf.length >= 24 && buf.subarray(0, 8).equals(PNG_SIG)) {
    return {
      format: 'png',
      width: buf.readUInt32BE(16),
      height: buf.readUInt32BE(20),
    };
  }
  // JPEG SOF0/SOF2 marker scan
  if (buf.length >= 4 && buf[0] === 0xff && buf[1] === 0xd8) {
    let off = 2;
    while (off + 9 < buf.length) {
      if (buf[off] !== 0xff) {
        off++;
        continue;
      }
      const marker = buf[off + 1];
      if (marker === 0xd9 || marker === 0xda) break;
      const segLen = buf.readUInt16BE(off + 2);
      if (
        (marker >= 0xc0 && marker <= 0xc3) ||
        (marker >= 0xc5 && marker <= 0xc7) ||
        (marker >= 0xc9 && marker <= 0xcb) ||
        (marker >= 0xcd && marker <= 0xcf)
      ) {
        return {
          format: 'jpeg',
          height: buf.readUInt16BE(off + 5),
          width: buf.readUInt16BE(off + 7),
        };
      }
      if (segLen < 2) break;
      off += 2 + segLen;
    }
  }
  return null;
}

/**
 * Inspect a PICO 3D layered icon background PNG against PXRC-Package-R1001:
 * - Must be 1024x1024 (unless dimension check disabled for unit tests)
 * - Every pixel inside its inscribed circle must have alpha === 255 (100% opaque).
 *
 * @param {string} filePath
 * @param {Buffer} buf
 * @param {{ require1024?: boolean }} [options]
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzePxrcIconBackground(filePath, buf, options = {}) {
  const require1024 = options.require1024 !== false;
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  let decoded;
  try {
    decoded = decodePngMetaAndAlpha(buf);
  } catch (err) {
    findings.push(
      createFinding({
        ruleId: 'SP-PXRC-R1001',
        severity: 'error',
        file: filePath,
        line: 1,
        message: `Failed to parse PNG icon background: ${err instanceof Error ? err.message : String(err)}`,
      }),
    );
    return findings;
  }

  if (require1024 && (decoded.width !== 1024 || decoded.height !== 1024)) {
    findings.push(
      createFinding({
        ruleId: 'SP-PXRC-R1001',
        severity: 'error',
        file: filePath,
        line: 1,
        message: `PXRC-Package-R1001 icon background is ${decoded.width}x${decoded.height}; PICO Space Pro requires 1024x1024 PNG.`,
      }),
    );
  }

  const opacity = decoded.checkInscribedCircleOpacity();
  if (opacity.unsupportedInterlace) {
    findings.push(
      createFinding({
        ruleId: 'SP-PXRC-R1001',
        severity: 'warning',
        file: filePath,
        line: 1,
        message:
          'Interlaced Adam7 PNG detected for PXRC-R1001 icon background; re-export as standard non-interlaced opaque 1024x1024 PNG.',
      }),
    );
  } else if (!opacity.opaque) {
    const first = opacity.firstViolation;
    const coord = first ? ` (first at x=${first.x}, y=${first.y}, alpha=${first.alpha})` : '';
    findings.push(
      createFinding({
        ruleId: 'SP-PXRC-R1001',
        severity: 'error',
        file: filePath,
        line: 1,
        message: `PXRC-Package-R1001 HARD REDLINE: icon background layer has ${opacity.transparentPixels} non-opaque pixel(s) inside its inscribed circle${coord}; all inscribed-circle pixels must have alpha === 255.`,
      }),
    );
  }

  return findings;
}

/**
 * Inspect an ELF shared library (`*.so`) binary for 64-bit ARM64 (`EM_AARCH64`)
 * and Android 16 / Vibe Lab 16 KB ELF LOAD segment alignment (`p_align >= 0x4000`).
 *
 * @param {string} filePath
 * @param {Buffer} buf
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeElf16kAlignment(filePath, buf) {
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];

  if (buf.length < 64 || !buf.subarray(0, 4).equals(ELF_MAGIC)) {
    return findings;
  }

  const elfClass = buf[4]; // 1 = 32-bit, 2 = 64-bit
  const elfData = buf[5]; // 1 = little-endian, 2 = big-endian
  if (elfClass === 1) {
    findings.push(
      createFinding({
        ruleId: 'SP-ELF-16K',
        severity: 'error',
        file: filePath,
        line: 1,
        message: '32-bit ELF shared library detected; PICO OS 6 / Space Pro accepts 64-bit arm64-v8a binaries only.',
      }),
    );
    return findings;
  }
  if (elfClass !== 2 || elfData !== 1) {
    return findings;
  }

  const eMachine = buf.readUInt16LE(18);
  if (eMachine !== 183) {
    findings.push(
      createFinding({
        ruleId: 'SP-ELF-16K',
        severity: 'error',
        file: filePath,
        line: 1,
        message: `ELF64 binary targets e_machine=${eMachine} instead of EM_AARCH64 (183 / arm64-v8a).`,
      }),
    );
  }

  const ePhoff = Number(buf.readBigUInt64LE(32));
  const ePhentsize = buf.readUInt16LE(54);
  const ePhnum = buf.readUInt16LE(56);
  const PT_LOAD = 1;
  const REQUIRED_ALIGN = 0x4000n; // 16384 bytes (16 KB)

  for (let i = 0; i < ePhnum; i++) {
    const off = ePhoff + i * ePhentsize;
    if (off + 56 > buf.length) break;
    const pType = buf.readUInt32LE(off);
    if (pType !== PT_LOAD) continue;
    const pAlign = buf.readBigUInt64LE(off + 48);
    if (pAlign < REQUIRED_ALIGN || pAlign % REQUIRED_ALIGN !== 0n) {
      findings.push(
        createFinding({
          ruleId: 'SP-ELF-16K',
          severity: 'error',
          file: filePath,
          line: 1,
          message: `ELF PT_LOAD segment #${i} has p_align=0x${pAlign.toString(16)} (< 0x4000 / 16 KB); recompile with NDK r27+ (-Wl,-z,max-page-size=16384) for Android 16 & PICO Vibe Lab.`,
        }),
      );
    }
  }

  return findings;
}

/**
 * Analyze `vibelab.yaml` / `vibelab.yml` for PICO Vibe Lab asset bundle requirements:
 * - Icon (1024x1024) + PXRC-R1001 background opacity when icon background path is given
 * - Wide poster / landscape cover (2560x1440)
 * - Square poster (1024x1024)
 *
 * @param {string} filePath
 * @param {string} source
 * @param {{ checkAssetFiles?: boolean }} [options]
 * @returns {import('../utils.mjs').Finding[]}
 */
export function analyzeVibeLabYaml(filePath, source, options = {}) {
  const checkAssetFiles = options.checkAssetFiles !== false;
  /** @type {import('../utils.mjs').Finding[]} */
  const findings = [];
  const baseDir = path.dirname(filePath);

  const assetSpecs = [
    {
      keyRe: /^\s*(?:icon_bg|icon_background|background_layer|launcher_background)\s*:\s*["']?([^"'\n#]+?)["']?\s*(?:#.*)?$/gm,
      label: 'PXRC-R1001 icon background',
      expectedW: 1024,
      expectedH: 1024,
      checkOpacity: true,
    },
    {
      keyRe: /^\s*(?:icon|app_icon|icon_path)\s*:\s*["']?([^"'\n#]+?)["']?\s*(?:#.*)?$/gm,
      label: 'Vibe Lab app icon',
      expectedW: 1024,
      expectedH: 1024,
      checkOpacity: false,
    },
    {
      keyRe: /^\s*(?:wide_poster|landscape_poster|cover_wide|poster_wide|banner)\s*:\s*["']?([^"'\n#]+?)["']?\s*(?:#.*)?$/gm,
      label: 'Vibe Lab wide poster',
      expectedW: 2560,
      expectedH: 1440,
      checkOpacity: false,
    },
    {
      keyRe: /^\s*(?:square_poster|poster_square|cover_square)\s*:\s*["']?([^"'\n#]+?)["']?\s*(?:#.*)?$/gm,
      label: 'Vibe Lab square poster',
      expectedW: 1024,
      expectedH: 1024,
      checkOpacity: false,
    },
  ];

  for (const spec of assetSpecs) {
    let m;
    while ((m = spec.keyRe.exec(source)) !== null) {
      const rawVal = m[1].trim();
      if (!rawVal || /^(https?:|data:)/i.test(rawVal)) continue;
      if (!/\.(?:png|jpe?g)$/i.test(rawVal)) continue;

      const loc = indexToLineCol(source, m.index);
      if (!checkAssetFiles) continue;

      const resolved = path.resolve(baseDir, rawVal);
      if (!fs.existsSync(resolved)) {
        findings.push(
          createFinding({
            ruleId: 'SP-VIBELAB-001',
            severity: 'error',
            file: filePath,
            line: loc.line,
            message: `${spec.label} "${rawVal}" does not exist on disk.`,
          }),
        );
        continue;
      }

      const buf = fs.readFileSync(resolved);
      if (spec.checkOpacity && resolved.toLowerCase().endsWith('.png')) {
        findings.push(...analyzePxrcIconBackground(resolved, buf, { require1024: true }));
        continue;
      }

      const dims = readImageDimensions(buf);
      if (dims && (dims.width !== spec.expectedW || dims.height !== spec.expectedH)) {
        findings.push(
          createFinding({
            ruleId: 'SP-VIBELAB-001',
            severity: 'error',
            file: filePath,
            line: loc.line,
            message: `${spec.label} "${rawVal}" is ${dims.width}x${dims.height}; expected ${spec.expectedW}x${spec.expectedH}.`,
          }),
        );
      }
    }
  }

  return findings;
}
