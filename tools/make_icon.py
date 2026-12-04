#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""OpenStereo 商店图标生成器（WP10，原创品牌资产，MIT）。

品牌符号：纯白液态玻璃光底上，一双左右并排的「眼睛半幅」（SBS 语义）——
左眼冷青 #4CC9F0、右眼暖琥珀 #FFB454，两半带轻微视差错位与深度环，
中缝表示 SideBySide 分眼；柔和径向打光与玻璃高光，无黑边、无第三方 IP。

产出：
  store/icon-1024.jpg   精确 1024x1024 JPEG，<= 4 MiB，sRGB，无 EXIF。

用法（需要 Pillow）：
  python3 tools/make_icon.py
  python3 tools/make_icon.py --root REPO --check
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFilter
except ImportError:  # pragma: no cover
    sys.stderr.write("ERROR: Pillow required: .venv/bin/pip install pillow\n")
    raise SystemExit(2)

SIZE = 1024
CENTER = SIZE // 2

# OpenStereo 品牌色（对齐 app tokens/OpenTokens.kt 的冷青/暖琥珀 + 白玻璃）。
WHITE = (255, 255, 255)
GLASS_TOP = (252, 253, 255)
GLASS_BOTTOM = (232, 240, 248)
CYAN = (0x4C, 0xC9, 0xF0)        # #4CC9F0 立体主色（亮）
CYAN_DEEP = (0x0E, 0x6E, 0x96)   # 浅底可读深青（描边/瞳孔）
AMBER = (0xFF, 0xB4, 0x54)       # #FFB454 深度近景强调（亮）
AMBER_DEEP = (0xA8, 0x64, 0x14)  # 浅底可读深琥珀
INK = (0x10, 0x20, 0x2E)         # 深墨蓝（最小文字/轮廓）
SHADOW = (28, 52, 74)


def _mix(c1: tuple[int, int, int], c2: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return tuple(int(round(c1[i] + (c2[i] - c1[i]) * t)) for i in range(3))  # type: ignore


def _radial(cx: int, cy: int, radius: int, inner: tuple[int, int, int],
            outer: tuple[int, int, int]) -> Image.Image:
    img = Image.new("RGB", (SIZE, SIZE), outer)
    d = ImageDraw.Draw(img)
    steps = 64
    for i in range(steps, -1, -1):
        t = i / steps
        r = max(1, int(radius * t))
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=_mix(inner, outer, t))
    return img


def _rounded(d: ImageDraw.ImageDraw, box, radius: int, **kw) -> None:
    d.rounded_rectangle(box, radius=radius, **kw)


def render_icon() -> Image.Image:
    """渲染 1024² 商店图标（RGB）。"""
    # 1) 白玻璃径向底 + 青/琥珀双色柔光（真实打光，非平涂、无黑边）。
    icon = _radial(CENTER, 430, 760, GLASS_TOP, GLASS_BOTTOM).convert("RGBA")
    glow = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([-180, -220, 620, 560], fill=CYAN + (70,))
    gd.ellipse([430, 520, 1220, 1300], fill=AMBER + (64,))
    glow = glow.filter(ImageFilter.GaussianBlur(120))
    icon.alpha_composite(glow)

    d = ImageDraw.Draw(icon)

    # 2) 外层玻璃卡（白色半透明 + 细高光边 + 柔影），承载双眼 SBS 符号。
    card = (118, 236, 906, 760)
    shadow = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    _rounded(sd, (card[0], card[1] + 26, card[2], card[3] + 26), 118,
             fill=SHADOW + (96,))
    shadow = shadow.filter(ImageFilter.GaussianBlur(46))
    icon.alpha_composite(shadow)

    card_layer = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    cd = ImageDraw.Draw(card_layer)
    _rounded(cd, card, 118, fill=(255, 255, 255, 244),
             outline=(255, 255, 255, 255), width=4)
    icon.alpha_composite(card_layer)
    # 卡顶玻璃光泽：独立半透明层合成（直接在 RGBA 上画半透明色会替换 alpha）。
    gloss = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    gld = ImageDraw.Draw(gloss)
    _rounded(gld, (card[0] + 12, card[1] + 12, card[2] - 12, card[1] + 236), 104,
            fill=(255, 255, 255, 96))
    gloss = gloss.filter(ImageFilter.GaussianBlur(6))
    icon.alpha_composite(gloss)
    d = ImageDraw.Draw(icon)

    # 3) 深度层：卡内三条递进 Chevron（冷青 → 中青 → 暖琥珀），表达相对深度/DIBR。
    chev = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    chd = ImageDraw.Draw(chev)
    for i, color in enumerate((CYAN, (0x6F, 0xC4, 0xE8), AMBER)):
        y = 300 + i * 48
        chd.line([(330, y), (512, y + 52), (694, y)], fill=color + (200,), width=14,
                 joint="curve")
    icon.alpha_composite(chev)
    d = ImageDraw.Draw(icon)

    # 4) 一双错位半幅眼睛（SBS）：左眼青、右眼琥珀，视差错位 18px。
    eye_w, eye_h = 300, 250
    left_box = (196, 470, 196 + eye_w, 470 + eye_h)
    right_box = (528, 488, 528 + eye_w, 488 + eye_h)  # 右下错位 → 视差

    for box, main, deep, side in (
        (left_box, CYAN, CYAN_DEEP, "L"),
        (right_box, AMBER, AMBER_DEEP, "R"),
    ):
        x0, y0, x1, y1 = box
        # 眼片柔影。
        es = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
        esd = ImageDraw.Draw(es)
        _rounded(esd, (x0, y0 + 14, x1, y1 + 14), 70, fill=SHADOW + (70,))
        es = es.filter(ImageFilter.GaussianBlur(22))
        icon.alpha_composite(es)
        # 眼片品牌实底（商店小尺寸下比淡填更醒目）+ 深档描边。
        _rounded(d, box, 70, fill=main + (255,), outline=deep + (255,), width=12)
        # 眼睛：杏仁轮廓 + 瞳孔深度环。
        cx, cy = (x0 + x1) // 2, (y0 + y1) // 2 + 6
        d.ellipse([cx - 96, cy - 78, cx + 96, cy + 78], fill=WHITE + (255,),
                  outline=deep + (255,), width=10)
        d.ellipse([cx - 46, cy - 46, cx + 46, cy + 46], fill=deep + (255,))
        d.ellipse([cx - 18, cy - 22, cx + 10, cy + 6], fill=WHITE + (255,))
        # L/R 眼序标记（系统中文字体自带的粗拉丁字形，原创排版）。
        d.text((x0 + 30, y0 + 20), side, fill=deep + (255,),
               font=_load_font(58, bold=True), anchor="la")

    # 5) 中缝 SBS 分隔（细深墨线 + 两端小圆点），圆点收在两半眼片之间的缝内。
    seam = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    smd = ImageDraw.Draw(seam)
    smd.line([(512, 486), (512, 726)], fill=INK + (150,), width=5)
    smd.ellipse([497, 463, 527, 493], fill=INK + (255,))
    smd.ellipse([497, 715, 527, 745], fill=INK + (255,))
    icon.alpha_composite(seam)
    d = ImageDraw.Draw(icon)

    # 6) 外圈品牌细环（青→琥珀渐变感用两段弧近似）+ 顶部高光，保证小尺寸轮廓。
    d.ellipse([14, 14, SIZE - 14, SIZE - 14], outline=CYAN_DEEP + (200,), width=10)
    d.arc([14, 14, SIZE - 14, SIZE - 14], start=200, end=320, fill=AMBER_DEEP + (220,), width=10)
    return icon.convert("RGB")


def _load_font(size: int, bold: bool = False):
    from PIL import ImageFont
    # 本机 macOS 有 STHeiti Medium / Hiragino Sans GB（含粗拉丁字形）；
    # PingFang 在部分环境路径缺失；tools/fonts/NotoSansSC-VF.ttf 为可选
    # （17.7MB，gitignore，不入库；OFL 许可证文本已入库）。
    candidates = (
        "/System/Library/Fonts/STHeiti Medium.ttc",
        "/System/Library/Fonts/Hiragino Sans GB.ttc",
        "/System/Library/Fonts/PingFang.ttc",
        "/System/Library/Fonts/HelveticaNeue.ttc",
        "/System/Library/Fonts/Helvetica.ttc",
        str(Path(__file__).resolve().parent / "fonts" / "NotoSansSC-VF.ttf"),
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    )
    for path in candidates:
        if Path(path).exists():
            try:
                return ImageFont.truetype(path, size)
            except Exception:
                continue
    return ImageFont.load_default()


def save_jpeg(img: Image.Image, path: Path, max_bytes: int = 4 * 1024 * 1024) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    q = 92
    while q >= 60:
        img.save(path, "JPEG", quality=q, optimize=True, progressive=True)
        if path.stat().st_size <= max_bytes:
            return
        q -= 6
    img.save(path, "JPEG", quality=60, optimize=True)
    if path.stat().st_size > max_bytes:
        raise SystemExit(f"icon too large: {path.stat().st_size} bytes")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Generate OpenStereo store icon (original brand).")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--check", action="store_true", help="Only verify existing store/icon-1024.jpg.")
    args = parser.parse_args(argv)
    root = args.root.resolve()
    out = root / "store" / "icon-1024.jpg"
    if args.check:
        if not out.is_file():
            print(f"icon missing: {out}", file=sys.stderr)
            return 1
        with Image.open(out) as im:
            assert im.size == (SIZE, SIZE), im.size
            assert out.stat().st_size <= 4 * 1024 * 1024
        print(f"icon check OK: {out.relative_to(root)} {SIZE}x{SIZE} {out.stat().st_size//1024} KiB")
        return 0
    img = render_icon()
    save_jpeg(img, out)
    print(f"wrote {out.relative_to(root)}  {SIZE}x{SIZE}  {out.stat().st_size // 1024} KiB")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
