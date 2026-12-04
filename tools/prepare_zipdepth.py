#!/usr/bin/env python3
"""Stage the independently exported ZipDepth model. Only the build host can fetch weights."""

import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "app/src/main/assets/model-manifest.json"
MODEL = next(m for m in json.loads(MANIFEST.read_text())["models"] if m["id"] == "zipdepth-base-fp16")
WORK = ROOT / "app/build/zipdepth"
DEST = ROOT / "app/build/generated/depth-assets" / MODEL["asset"]


def matches(path, size, sha):
    if not path.is_file() or path.stat().st_size != size:
        return False
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest() == sha


def prepare(args):
    if matches(DEST, MODEL["bytes"], MODEL["sha256"]):
        return
    WORK.mkdir(parents=True, exist_ok=True)
    DEST.parent.mkdir(parents=True, exist_ok=True)
    if args.source:
        publish(source=args.source)
        return

    checkpoint = args.checkpoint or WORK / Path(MODEL["checkpoint"]).name
    if not matches(checkpoint, MODEL["checkpointBytes"], MODEL["checkpointSha256"]):
        if args.checkpoint or args.offline:
            raise ValueError("Stage the verified checkpoint with --checkpoint, or the export with --source")
        url = f"https://raw.githubusercontent.com/fabiotosi92/ZipDepth/{MODEL['revision']}/{MODEL['checkpoint']}"
        with tempfile.NamedTemporaryFile(dir=WORK, delete=False) as temp:
            path = Path(temp.name)
        try:
            with urlopen(url, timeout=90) as remote, path.open("wb") as out:
                remaining = MODEL["checkpointBytes"]
                while remaining:
                    block = remote.read(min(1024 * 1024, remaining))
                    if not block:
                        raise ValueError("Incomplete ZipDepth checkpoint")
                    out.write(block)
                    remaining -= len(block)
                if remote.read(1):
                    raise ValueError("Oversize ZipDepth checkpoint")
            if not matches(path, MODEL["checkpointBytes"], MODEL["checkpointSha256"]):
                raise ValueError("ZipDepth checkpoint checksum mismatch")
            path.replace(checkpoint)
        finally:
            path.unlink(missing_ok=True)

    if not all(importlib.util.find_spec(module) for module in ("flatbuffers", "numpy", "tflite")):
        # Keep build-only dependencies out of the system Python and out of the APK.
        env = WORK / "venv"
        python = env / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
        if not python.exists():
            if args.offline:
                raise ValueError("Prepare ZipDepth once online or provide a verified export with --source")
            subprocess.run([sys.executable, "-m", "venv", str(env)], check=True)
        if not args.offline:
            subprocess.run(
                [
                    str(python),
                    "-m",
                    "pip",
                    "install",
                    "--disable-pip-version-check",
                    "-r",
                    str(ROOT / "tools/zipdepth-requirements.txt"),
                ],
                check=True,
            )
        if Path(sys.prefix).resolve() == env.resolve():
            raise ValueError("Install the ZipDepth export requirements in the build environment")
        subprocess.run([str(python), __file__, "--offline", "--checkpoint", str(checkpoint)], check=True)
        return

    # The reader is restricted to the four tensor/collection types in this exact checkpoint.
    # Isolated Python (-I) omits the script directory; load this repository's exporter explicitly.
    spec = importlib.util.spec_from_file_location("zipdepth_litert", ROOT / "tools/zipdepth_litert.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    publish(contents=module.export(checkpoint))


def publish(*, source=None, contents=None):
    with tempfile.NamedTemporaryFile(dir=DEST.parent, delete=False) as output:
        staged = Path(output.name)
    try:
        if source is not None:
            shutil.copyfile(source, staged)
        else:
            staged.write_bytes(contents)
        if not matches(staged, MODEL["bytes"], MODEL["sha256"]):
            raise ValueError("ZipDepth export does not match the pinned length and SHA-256")
        staged.replace(DEST)
    finally:
        staged.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--checkpoint", type=Path, help="Official ZipDepth Base mobile-head .pth")
    group.add_argument("--source", type=Path, help="Previously verified FP16 LiteRT export")
    parser.add_argument("--offline", action="store_true", help="Forbid downloads on this build")
    prepare(parser.parse_args())
    print("ZipDepth asset verified", MODEL["sha256"])
