#!/usr/bin/env python3
# OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
"""Exercise the bundled photo and two actual decoded video frames with desktop LiteRT."""

import argparse
import io
import json
from importlib.metadata import version
from pathlib import Path
import subprocess
import time

import numpy as np
from ai_edge_litert.interpreter import Interpreter, OpResolverType
from PIL import Image

from prepare_model import DEFAULT_DIR, NAME, SHA256, check


ROOT = Path(__file__).resolve().parents[1]
MEDIA = ROOT / "app/src/main/res/raw"
MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)


def video_frame(path, seconds):
    result = subprocess.run(
        ["ffmpeg", "-v", "error", "-ss", str(seconds), "-i", str(path),
         "-frames:v", "1", "-f", "image2pipe", "-vcodec", "png", "-"],
        check=True, capture_output=True,
    )
    with Image.open(io.BytesIO(result.stdout)) as frame:
        return frame.convert("RGB")


def infer(interpreter, image):
    rgb = image.convert("RGB").resize((256, 256), Image.Resampling.BILINEAR)
    values = ((np.asarray(rgb, dtype=np.float32) / 255 - MEAN) / STD)[None]
    interpreter.set_tensor(interpreter.get_input_details()[0]["index"], values)
    start = time.perf_counter()
    interpreter.invoke()
    elapsed_ms = round(1000 * (time.perf_counter() - start), 2)
    depth = interpreter.get_tensor(interpreter.get_output_details()[0]["index"])[0]
    if depth.shape != (256, 256) or depth.dtype != np.float32 or not np.isfinite(depth).all():
        raise ValueError("Unexpected model output.")
    low, high = float(depth.min()), float(depth.max())
    if high <= low:
        raise ValueError("Uniform depth for a nonuniform fixture.")
    return (depth - low) / (high - low), {"raw_min": low, "raw_max": high, "inference_ms": elapsed_ms}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, default=DEFAULT_DIR / NAME)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--depth-image", type=Path, help="Write the 256×256 normalized photo depth as PNG.")
    args = parser.parse_args()
    if not check(args.model):
        parser.error("Run scripts/prepare_model.py before checking the model.")

    interpreter = Interpreter(
        model_path=str(args.model), num_threads=2,
        experimental_op_resolver_type=OpResolverType.BUILTIN_WITHOUT_DEFAULT_DELEGATES,
    )
    interpreter.allocate_tensors()
    with Image.open(MEDIA / "sample_photo.webp") as image:
        photo = image.convert("RGB")
    depth, photo_stats = infer(interpreter, photo)
    mirrored, _ = infer(interpreter, photo.transpose(Image.Transpose.FLIP_LEFT_RIGHT))
    repeated, _ = infer(interpreter, photo)
    photo_stats.update(
        sky_median=float(np.median(depth[:32])), foreground_median=float(np.median(depth[-32:])),
        mirror_correlation=float(np.corrcoef(depth.ravel(), mirrored[:, ::-1].ravel())[0, 1]),
        repeat_max_diff=float(np.abs(depth - repeated).max()),
    )
    if not (photo_stats["sky_median"] < photo_stats["foreground_median"]
            and photo_stats["mirror_correlation"] > 0.8 and photo_stats["repeat_max_diff"] < 1e-5):
        raise ValueError(f"Photo depth did not follow scene geometry: {photo_stats}")

    movie = MEDIA / "sample_motion.webm"
    early, early_stats = infer(interpreter, video_frame(movie, 0.25))
    later, later_stats = infer(interpreter, video_frame(movie, 1.5))
    mean_change = float(np.abs(early - later).mean())
    if mean_change < 0.002:
        raise ValueError(f"Video frame depth remained too similar: {mean_change}")
    report = {
        "runtime": "desktop LiteRT CPU reference", "version": version("ai-edge-litert"),
        "sha256": SHA256, "input_shape": [1, 256, 256, 3], "output_shape": [1, 256, 256],
        "photo": photo_stats, "video": {
            "0.25s": early_stats, "1.50s": later_stats, "normalized_mean_absolute_change": mean_change,
        },
    }
    summary = json.dumps(report, indent=2) + "\n"
    if args.report:
        args.report.write_text(summary, encoding="utf-8")
    if args.depth_image:
        Image.fromarray(np.rint(depth * 255).astype(np.uint8)).save(args.depth_image)
    print(summary, end="")


if __name__ == "__main__":
    main()
