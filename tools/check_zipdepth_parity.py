#!/usr/bin/env python3
"""Compare the packaged ZipDepth export to its pinned official PyTorch checkpoint on CPU."""

import argparse
import hashlib
import json
from pathlib import Path
import sys

import numpy as np
from PIL import Image
import torch
from ai_edge_litert.interpreter import Interpreter


ROOT = Path(__file__).resolve().parents[1]


def verify(path, expected):
    with path.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
            raise ValueError(f"Unexpected SHA-256 for {path.name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("upstream", type=Path, help="Local checkout of the pinned official ZipDepth revision")
    args = parser.parse_args()
    manifest = json.loads((ROOT / "app/src/main/assets/model-manifest.json").read_text())
    spec = next(model for model in manifest["models"] if model["id"] == "zipdepth-base-fp16")
    model_file = ROOT / "app/build/generated/depth-assets" / spec["asset"]
    checkpoint = args.upstream / spec["checkpoint"]
    verify(model_file, spec["sha256"])
    verify(checkpoint, spec["checkpointSha256"])

    sys.path.insert(0, str(args.upstream.resolve()))
    from zipdepth import create_model

    torch.set_num_threads(2)
    reference = create_model(variant="base", global_mode="balanced", upsample_unfold=False).eval()
    weights = torch.load(checkpoint, map_location="cpu", weights_only=True)
    reference.load_state_dict(weights.get("model_state_dict", weights), strict=True)

    runner = Interpreter(model_path=str(model_file), num_threads=2)
    runner.allocate_tensors()
    input_index = runner.get_input_details()[0]["index"]
    output_index = runner.get_output_details()[0]["index"]
    with Image.open(ROOT / "app/src/main/res/raw/sample_photo.webp") as photo:
        rgb = (
            np.asarray(
                photo.convert("RGB").resize(tuple(spec["input"]), Image.Resampling.BILINEAR), dtype=np.float32
            )
            / 255
        )
    noise = np.random.default_rng(7).random(rgb.shape, dtype=np.float32)
    for name, pixels in (("sample", rgb), ("mirror", rgb[:, ::-1]), ("seeded noise", noise)):
        nhwc = np.ascontiguousarray(pixels[None])
        with torch.inference_mode():
            baseline = reference(torch.from_numpy(nhwc).permute(0, 3, 1, 2)).squeeze().numpy()
        runner.set_tensor(input_index, nhwc)
        runner.invoke()
        actual = runner.get_tensor(output_index).squeeze()
        correlation = np.corrcoef(actual.ravel(), baseline.ravel())[0, 1]
        relative_mae = np.abs(actual - baseline).mean() / np.abs(baseline).mean()
        print(f"{name}: correlation={correlation:.7f}, relative MAE={relative_mae:.6f}")
        if not (correlation > 0.999 and relative_mae < 0.01):
            raise ValueError(f"{name} exceeds the FP16 parity tolerance")


if __name__ == "__main__":
    main()
