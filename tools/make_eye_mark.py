#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""OpenStereo 原创 L/R 眼序标记片生成器（WP10，供 Day9 佩戴/截图眼序验收）。

生成三张确定性原创 PNG（无第三方 IP、无外部素材）：

  store/eye-mark-L.png       1024x1024 左眼标记（冷青底 + 白色大 L + 左向三角）
  store/eye-mark-R.png       1024x1024 右眼标记（暖琥珀底 + 深墨大 R + 右向三角）
  store/eye-mark-sbs.png     2048x1024 左右并排 SBS 标记片（左半 L / 右半 R），
                             可直接经 OpenStereo 打开并切「左右对照」或佩戴核对：
                             正确眼序下 L 进左眼、R 进右眼；点「交换双眼」后互换。

用法：python3 tools/make_eye_mark.py [--root REPO]
仅依赖 Pillow。
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:  # pragma: no cover
    sys.stderr.write("ERROR: Pillow required: .venv/bin/pip install pillow\n")
    raise SystemExit(2)

CYAN = (0x4C, 0xC9, 0xF0)
CYAN_DEEP = (0x0E, 0x6E, 0x96)
AMBER = (0xFF, 0xB4, 0x54)
AMBER_DEEP = (0xA8, 0x64, 0x14)
WHITE = (255, 255, 255)
INK = (0x10, 0x20, 0x2E)


def load_font(size: int) -> ImageFont.FreeTypeFont:
    candidates = [
        "/System/Library/Fonts/PingFang.ttc",
        "/System/Library/Fonts/Helvetica.ttc",
        str(Path(__file__).resolve().parent / "fonts" / "NotoSansSC-VF.ttf"),
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    ]
    for path in candidates:
        if Path(path).exists():
            try:
                return ImageFont.truetype(path, size)
            except Exception:
                continue
    return ImageFont.load_default()


def render_eye(side: str, size: int = 1024) -> Image.Image:
    """渲染单眼标记。side='L' 冷青左向；side='R' 暖琥珀右向。"""
    is_left = side == "L"
    bg = CYAN if is_left else AMBER
    deep = CYAN_DEEP if is_left else AMBER_DEEP
    fg = WHITE if is_left else INK
    img = Image.new("RGB", (size, size), bg)
    d = ImageDraw.Draw(img)

    # 细内框（不是黑边：用深档品牌色描边）。
    d.rectangle([28, 28, size - 29, size - 29], outline=deep, width=14)

    # 大字母 L / R 居中偏上。
    font = load_font(520)
    d.text((size // 2, size // 2 - 120), side, font=font, fill=fg, anchor="mm")

    # 方向三角：L 指向左、R 指向右（与眼序语义一致的第二编码，不仅靠字母）。
    cy = size - 250
    if is_left:
        tri = [(300, cy), (724, cy - 150), (724, cy + 150)]
    else:
        tri = [(724, cy), (300, cy - 150), (300, cy + 150)]
    d.polygon(tri, fill=fg)

    # 三个定位圆点（近景深度标记，青/琥珀同系）。
    for i in range(3):
        cx = size // 2 + (i - 1) * 150
        d.ellipse([cx - 34, 110 - 34, cx + 34, 110 + 34], fill=deep)
    return img


def render_sbs() -> Image.Image:
    left = render_eye("L", 1024)
    right = render_eye("R", 1024)
    sheet = Image.new("RGB", (2048, 1024), WHITE)
    sheet.paste(left, (0, 0))
    sheet.paste(right, (1024, 0))
    d = ImageDraw.Draw(sheet)
    d.line([(1024, 0), (1024, 1024)], fill=INK, width=10)
    return sheet


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Generate original L/R eye-order marker PNGs.")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args(argv)
    store = args.root.resolve() / "store"
    store.mkdir(parents=True, exist_ok=True)

    outputs = {
        "eye-mark-L.png": render_eye("L"),
        "eye-mark-R.png": render_eye("R"),
        "eye-mark-sbs.png": render_sbs(),
    }
    for name, img in outputs.items():
        path = store / name
        img.save(path, "PNG", optimize=True)
        print(f"wrote {path.relative_to(args.root.resolve())}  {img.size[0]}x{img.size[1]}  "
              f"{path.stat().st_size // 1024} KiB")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
