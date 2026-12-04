#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
make_app_icons.py — OpenStereo PXRC-Package-R1001 三层空间图标 + 启动器图标生成器。

原创矢量/Pillow  artwork（MIT，Copyright (c) 2026 Boulea7），品牌语言与
tools/make_icon.py（store/icon-1024.jpg）一致：纯白液态玻璃底 + 冷青/暖琥珀
双眼 SBS 符号 + 三条深度 Chevron + 中缝。不使用任何第三方美术资源。

R1001 几何契约（口径对齐 vibelab-starter/tools/make_icon.py 的规则实现，MIT；
规则文本见 vibelab-starter/docs/VIBELAB_RULES.md R1001 条）：
  - icon_3d_layer_0.png：1024x1024 RGBA，R1001 内切圆（圆心 512,512、半径 512）
    不透明背景盘，圆内 alpha 恒为 255（circleMinA==255），圆外透明；
  - icon_3d_layer_1.png：唯一一张品牌玻璃卡片，使用 canonical 横向预设盒
    CARD_BOX=(224,316)-(800,708)（576x392，圆角 100，居中 512,512）；
  - icon_3d_layer_2.png：前置 OpenStereo 双眼标记，按 alpha>=128 包围盒自动
    缩放到卡片宽/高的 <=70% 并居中，保证每侧留白 >=12%（--check 实测）；
  - icon_3d_sdf_{0,1,2}.png：由各层轮廓 alpha 派生的柔和深度掩码（确定性；
    正式提交时 PICO 工具链可再导出官方 SDF）；
  - values/drawables_3d.xml：icon_3d_list / icon_sdf_list 数组顺序
    [layer_2, layer_1, layer_0]（与 Manifest meta-data 对应）；
  - mipmap-xxxhdpi/ic_spatial_launcher.png：三层压平的 512x512 传统启动器图标。

用法（需要 Pillow；仓库 `.venv` 已装 Pillow 13，或任意带 Pillow 的 Python 3）：
  .venv/bin/python tools/make_app_icons.py
  .venv/bin/python tools/make_app_icons.py --check

生成结果已提交；CI 与门禁不重新合成。修改品牌后重跑本脚本并逐张读图核对。
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
DRAWABLE = RES / "drawable-nodpi"
VALUES = RES / "values"
MIPMAP = RES / "mipmap-xxxhdpi"

SIZE = 1024
CENTER = SIZE // 2
CIRCLE_R = 512  # 内切圆半径：与 1024 画布四边中点相切

# canonical 横向卡片预设（与 vibelab-starter make_icon.py CARD_PRESETS[0] 一致）
CARD_BOX = (224.0, 316.0, 800.0, 708.0)  # 576 x 392，中心 (512,512)
CARD_RADIUS = 100
ALPHA_BBOX_THRESHOLD = 128
MARK_FIT_FRACTION = 0.70
MARGIN_FAIL = 0.08
MARGIN_OK = 0.12

# OpenStereo 品牌色（对齐 app tokens/OpenTokens.kt 与 tools/make_icon.py）
WHITE = (255, 255, 255)
GLASS_TOP = (252, 253, 255)
GLASS_BOTTOM = (232, 240, 248)
CYAN = (0x4C, 0xC9, 0xF0)
CYAN_DEEP = (0x0E, 0x6E, 0x96)
AMBER = (0xFF, 0xB4, 0x54)
AMBER_DEEP = (0xA8, 0x64, 0x14)
INK = (0x10, 0x20, 0x2E)
SHADOW = (28, 52, 74)


# --------------------------------------------------------------------------- #
# 基础绘制
# --------------------------------------------------------------------------- #
def load_font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont:  # type: ignore[name-defined]
    from PIL import ImageFont

    candidates = (
        "/System/Library/Fonts/STHeiti Medium.ttc",
        "/System/Library/Fonts/Hiragino Sans GB.ttc",
        "/System/Library/Fonts/PingFang.ttc",
        "/System/Library/Fonts/HelveticaNeue.ttc",
        "/System/Library/Fonts/Helvetica.ttc",
        str(ROOT / "tools" / "fonts" / "NotoSansSC-VF.ttf"),
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    )
    for path in candidates:
        if Path(path).exists():
            try:
                return ImageFont.truetype(path, size)
            except Exception:
                continue
    return ImageFont.load_default()


def radial_glass(size: int = SIZE) -> Image.Image:
    """白玻璃径向底（中心偏上亮、边缘冷灰），RGB。"""
    img = Image.new("RGB", (size, size), GLASS_BOTTOM)
    d = ImageDraw.Draw(img)
    steps = 64
    cx, cy, radius = CENTER, 430, 760
    for i in range(steps, -1, -1):
        t = i / steps
        r = max(1, int(radius * t))
        color = tuple(
            int(GLASS_TOP[j] + (GLASS_BOTTOM[j] - GLASS_TOP[j]) * t) for j in range(3)
        )
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=color)
    return img


def brand_glows() -> Image.Image:
    """冷青/暖琥珀双色柔光层（RGBA，未裁剪）。"""
    glow = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([-180, -220, 620, 560], fill=CYAN + (70,))
    gd.ellipse([430, 520, 1220, 1300], fill=AMBER + (64,))
    return glow.filter(ImageFilter.GaussianBlur(120))


def circle_mask() -> Image.Image:
    mask = Image.new("L", (SIZE, SIZE), 0)
    ImageDraw.Draw(mask).ellipse(
        (CENTER - CIRCLE_R, CENTER - CIRCLE_R, CENTER + CIRCLE_R, CENTER + CIRCLE_R),
        fill=255,
    )
    return mask


def alpha_bbox(image: Image.Image, threshold: int = ALPHA_BBOX_THRESHOLD):
    alpha = image.getchannel("A")
    return alpha.point(lambda v: 255 if v >= threshold else 0).getbbox()


# --------------------------------------------------------------------------- #
# layer_0：内切圆不透明背景盘
# --------------------------------------------------------------------------- #
def build_layer0() -> Image.Image:
    art = radial_glass().convert("RGBA")
    art.alpha_composite(brand_glows())
    d = ImageDraw.Draw(art)

    # 外圈品牌细环（青主环 + 顶部暖琥珀弧），收在内切圆之内。
    ring_box = (14, 14, SIZE - 14, SIZE - 14)
    d.ellipse(ring_box, outline=CYAN_DEEP + (200,), width=10)
    d.arc(ring_box, start=200, end=320, fill=AMBER_DEEP + (220,), width=10)

    # 关键契约：圆内 alpha 恒 255、圆外 0。
    art.putalpha(circle_mask())
    return art


# --------------------------------------------------------------------------- #
# layer_1：唯一玻璃卡片（canonical 横向预设盒）
# --------------------------------------------------------------------------- #
def build_layer1() -> Image.Image:
    layer = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    x0, y0, x1, y1 = (int(v) for v in CARD_BOX)

    # 柔影（峰值 alpha 96 < 128，不参与卡片 bbox 判定）。
    shadow = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle(
        (x0, y0 + 18, x1, y1 + 18), radius=CARD_RADIUS, fill=SHADOW + (96,)
    )
    layer.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(40)))

    # 白玻璃卡体（alpha 248 >= 128 → alpha bbox 即预设盒）。
    card = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    cd = ImageDraw.Draw(card)
    cd.rounded_rectangle(
        (x0, y0, x1, y1),
        radius=CARD_RADIUS,
        fill=(255, 255, 255, 248),
        outline=(255, 255, 255, 255),
        width=4,
    )
    # 卡顶玻璃光泽。
    gloss = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    gld = ImageDraw.Draw(gloss)
    gld.rounded_rectangle(
        (x0 + 10, y0 + 10, x1 - 10, y0 + 150), radius=90, fill=(255, 255, 255, 96)
    )
    card.alpha_composite(gloss.filter(ImageFilter.GaussianBlur(6)))
    # 冷青细内描边。
    ImageDraw.Draw(card).rounded_rectangle(
        (x0 + 6, y0 + 6, x1 - 6, y1 - 6),
        radius=CARD_RADIUS - 6,
        outline=CYAN_DEEP + (60,),
        width=2,
    )
    layer.alpha_composite(card)
    return layer


# --------------------------------------------------------------------------- #
# layer_2：OpenStereo 前置双眼标记（设计坐标与 tools/make_icon.py 同源）
# --------------------------------------------------------------------------- #
def draw_brand_mark_design() -> Image.Image:
    """在 1024 画布的设计坐标系内绘制完整品牌标记（未做卡片适配）。"""
    mark = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    d = ImageDraw.Draw(mark)

    # 三条递进深度 Chevron（冷青 → 中青 → 暖琥珀）。
    chev = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    chd = ImageDraw.Draw(chev)
    for i, color in enumerate((CYAN, (0x6F, 0xC4, 0xE8), AMBER)):
        y = 300 + i * 48
        chd.line(
            [(330, y), (512, y + 52), (694, y)],
            fill=color + (200,),
            width=14,
            joint="curve",
        )
    mark.alpha_composite(chev)
    d = ImageDraw.Draw(mark)

    # 一双错位半幅眼睛（SBS）：左青 L、右琥珀 R，视差错位 18px。
    eye_w, eye_h = 300, 250
    left_box = (196, 470, 196 + eye_w, 470 + eye_h)
    right_box = (528, 488, 528 + eye_w, 488 + eye_h)
    for box, main, deep, side in (
        (left_box, CYAN, CYAN_DEEP, "L"),
        (right_box, AMBER, AMBER_DEEP, "R"),
    ):
        x0, y0, x1, y1 = box
        es = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
        esd = ImageDraw.Draw(es)
        esd.rounded_rectangle(
            (x0, y0 + 14, x1, y1 + 14), radius=70, fill=SHADOW + (70,)
        )
        mark.alpha_composite(es.filter(ImageFilter.GaussianBlur(22)))
        d = ImageDraw.Draw(mark)
        d.rounded_rectangle(
            box, radius=70, fill=main + (255,), outline=deep + (255,), width=12
        )
        cx, cy = (x0 + x1) // 2, (y0 + y1) // 2 + 6
        d.ellipse(
            [cx - 96, cy - 78, cx + 96, cy + 78],
            fill=WHITE + (255,),
            outline=deep + (255,),
            width=10,
        )
        d.ellipse([cx - 46, cy - 46, cx + 46, cy + 46], fill=deep + (255,))
        d.ellipse([cx - 18, cy - 22, cx + 10, cy + 6], fill=WHITE + (255,))
        d.text(
            (x0 + 30, y0 + 20),
            side,
            fill=deep + (255,),
            font=load_font(58, bold=True),
            anchor="la",
        )

    # 中缝 SBS 分隔线 + 两端圆点。
    seam = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    smd = ImageDraw.Draw(seam)
    smd.line([(512, 486), (512, 726)], fill=INK + (150,), width=5)
    smd.ellipse([497, 463, 527, 493], fill=INK + (255,))
    smd.ellipse([497, 715, 527, 745], fill=INK + (255,))
    mark.alpha_composite(seam)
    return mark


def fit_mark_to_card(design: Image.Image) -> tuple[Image.Image, dict]:
    """按 alpha>=128 包围盒把标记缩放到卡片 70% 内并居中。"""
    bbox = alpha_bbox(design)
    if bbox is None:
        raise RuntimeError("brand mark has no alpha>=128 pixels")
    mx0, my0, mx1, my1 = bbox
    mw, mh = mx1 - mx0, my1 - my0
    cx0, cy0, cx1, cy1 = CARD_BOX
    card_w, card_h = cx1 - cx0, cy1 - cy0
    scale = min(MARK_FIT_FRACTION * card_w / mw, MARK_FIT_FRACTION * card_h / mh)
    new_w, new_h = max(1, round(mw * scale)), max(1, round(mh * scale))
    cropped = design.crop(bbox)
    scaled = cropped.resize((new_w, new_h), Image.LANCZOS)
    out = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    px = int(round(CENTER - new_w / 2))
    py = int(round(CENTER - new_h / 2))
    out.alpha_composite(scaled, (px, py))
    info = {
        "design_bbox": bbox,
        "scale": scale,
        "placed_bbox": (px, py, px + new_w, py + new_h),
    }
    return out, info


# --------------------------------------------------------------------------- #
# SDF 深度掩码（由层轮廓 alpha 派生的柔和灰度掩码）
# --------------------------------------------------------------------------- #
def sdf_mask_from_layer(layer: Image.Image, blur: int = 10) -> Image.Image:
    alpha = layer.getchannel("A").filter(ImageFilter.GaussianBlur(blur))
    out = Image.new("RGB", (SIZE, SIZE), (0, 0, 0))
    out.paste(alpha.convert("RGB"), (0, 0))
    return out


def build_launcher(l0: Image.Image, l1: Image.Image, l2: Image.Image) -> Image.Image:
    """传统 mipmap 启动器：满幅浅玻璃底 + 三层压平，输出 512x512。"""
    square_bg = radial_glass().convert("RGBA")
    square_bg.alpha_composite(brand_glows())
    square_bg.alpha_composite(l0)
    square_bg.alpha_composite(l1)
    square_bg.alpha_composite(l2)
    return square_bg.convert("RGB").resize((512, 512), Image.LANCZOS)


def write_drawables_xml() -> None:
    VALUES.mkdir(parents=True, exist_ok=True)
    (VALUES / "drawables_3d.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<resources>\n"
        "    <array name=\"icon_3d_list\">\n"
        "        <item>@drawable/icon_3d_layer_2</item>\n"
        "        <item>@drawable/icon_3d_layer_1</item>\n"
        "        <item>@drawable/icon_3d_layer_0</item>\n"
        "    </array>\n"
        "    <array name=\"icon_sdf_list\">\n"
        "        <item>@drawable/icon_3d_sdf_2</item>\n"
        "        <item>@drawable/icon_3d_sdf_1</item>\n"
        "        <item>@drawable/icon_3d_sdf_0</item>\n"
        "    </array>\n"
        "</resources>\n",
        encoding="utf-8",
    )


# --------------------------------------------------------------------------- #
# 校验（口径同 vibelab-starter make_icon.py --check）
# --------------------------------------------------------------------------- #
def side_margins(bbox: tuple[int, int, int, int], box=CARD_BOX) -> dict[str, float]:
    x0, y0, x1, y1 = box
    mx0, my0, mx1, my1 = bbox
    cw, ch = x1 - x0, y1 - y0
    return {
        "left": (mx0 - x0) / cw,
        "right": (x1 - mx1) / cw,
        "top": (my0 - y0) / ch,
        "bottom": (y1 - my1) / ch,
    }


def run_check() -> int:
    failures = 0
    warns = 0
    print("== make_app_icons --check (OpenStereo R1001) ==")

    for name in ("icon_3d_layer_0.png", "icon_3d_layer_1.png", "icon_3d_layer_2.png",
                 "icon_3d_sdf_0.png", "icon_3d_sdf_1.png", "icon_3d_sdf_2.png"):
        p = DRAWABLE / name
        if not p.exists():
            print(f"[FAIL] {p.relative_to(ROOT)} missing; run tools/make_app_icons.py")
            failures += 1
        else:
            with Image.open(p) as im:
                if im.size != (SIZE, SIZE):
                    print(f"[FAIL] {name} size {im.size} != {(SIZE, SIZE)}")
                    failures += 1
    mip = MIPMAP / "ic_spatial_launcher.png"
    if not mip.exists():
        print(f"[FAIL] {mip.relative_to(ROOT)} missing")
        failures += 1
    else:
        with Image.open(mip) as im:
            if im.size != (512, 512):
                print(f"[FAIL] mipmap size {im.size} != (512,512)")
                failures += 1

    l0p = DRAWABLE / "icon_3d_layer_0.png"
    if l0p.exists():
        with Image.open(l0p) as im:
            l0 = im.convert("RGBA")
        px = l0.load()
        bad = []
        for r in range(0, 501, 25):
            for ang in range(0, 360, 15):
                import math

                x = int(round(CENTER + r * math.cos(math.radians(ang))))
                y = int(round(CENTER + r * math.sin(math.radians(ang))))
                if px[x, y][3] != 255:
                    bad.append((x, y, px[x, y][3]))
                    break
            if bad:
                break
        corner_a = px[2, 2][3]
        if bad:
            print(f"[FAIL] layer_0 inscribed circle has non-255 alpha: {bad[:3]}")
            failures += 1
        elif corner_a != 0:
            print(f"[FAIL] layer_0 corner alpha={corner_a} expected 0 (circle outside)")
            failures += 1
        else:
            print("[ok]   layer_0 inscribed-circle disk alpha=255 inside, transparent outside")

    l1p = DRAWABLE / "icon_3d_layer_1.png"
    l2p = DRAWABLE / "icon_3d_layer_2.png"
    card_box = CARD_BOX
    if l1p.exists():
        with Image.open(l1p) as im:
            l1 = im.convert("RGBA")
        cb = alpha_bbox(l1)
        if cb is None:
            print("[FAIL] layer_1 has no alpha>=128 card pixels")
            failures += 1
        else:
            ar = (cb[2] - cb[0]) / max(1, cb[3] - cb[1])
            expected_ar = (CARD_BOX[2] - CARD_BOX[0]) / (CARD_BOX[3] - CARD_BOX[1])
            print(f"[card] layer_1 alpha bbox={cb} aspect={ar:.3f} "
                  f"(preset landscape aspect={expected_ar:.3f})")
            if abs(ar - expected_ar) > 0.02:
                print("[WARN] layer_1 card geometry differs from canonical preset")
                warns += 1
    if l2p.exists():
        with Image.open(l2p) as im:
            l2 = im.convert("RGBA")
        mb = alpha_bbox(l2)
        if mb is None:
            print("[FAIL] layer_2 has no alpha>=128 mark pixels")
            failures += 1
        else:
            margins = side_margins(mb, card_box)
            print(f"[margin] mark bbox={mb}")
            for side, frac in margins.items():
                print(f"[margin]   {side:6s} padding {frac * 100:5.1f}%")
            worst = min(margins.values())
            if worst < MARGIN_FAIL:
                print(f"[FAIL] front mark margin contract violated (worst {worst:.1%} < 8%)")
                failures += 1
            elif worst < MARGIN_OK:
                print(f"[WARN] front mark margins in 8%-12% band (worst {worst:.1%})")
                warns += 1
            else:
                print(f"[ok]   front mark keeps >=12% padding every side (worst {worst:.1%})")

    print(f"check summary: FAIL={failures} WARN={warns}")
    if failures:
        print("check: FAILED")
        return 1
    print("check: OK")
    return 0


# --------------------------------------------------------------------------- #
# 主流程
# --------------------------------------------------------------------------- #
def generate() -> int:
    DRAWABLE.mkdir(parents=True, exist_ok=True)
    VALUES.mkdir(parents=True, exist_ok=True)
    MIPMAP.mkdir(parents=True, exist_ok=True)

    l0 = build_layer0()
    l1 = build_layer1()
    design = draw_brand_mark_design()
    l2, fit_info = fit_mark_to_card(design)
    print(f"[fit] design bbox={fit_info['design_bbox']} scale={fit_info['scale']:.3f} "
          f"placed={fit_info['placed_bbox']}")

    outputs = {
        "icon_3d_layer_0.png": l0,
        "icon_3d_layer_1.png": l1,
        "icon_3d_layer_2.png": l2,
        "icon_3d_sdf_0.png": sdf_mask_from_layer(l0, blur=8),
        "icon_3d_sdf_1.png": sdf_mask_from_layer(l1, blur=10),
        "icon_3d_sdf_2.png": sdf_mask_from_layer(l2, blur=8),
    }
    for name, img in outputs.items():
        p = DRAWABLE / name
        img.save(p, format="PNG", optimize=True)
        print(f"[ok]   wrote {p.relative_to(ROOT)} {img.size[0]}x{img.size[1]} "
              f"{p.stat().st_size // 1024} KiB")

    write_drawables_xml()
    print(f"[ok]   wrote {(VALUES / 'drawables_3d.xml').relative_to(ROOT)}")

    launcher = build_launcher(l0, l1, l2)
    lp = MIPMAP / "ic_spatial_launcher.png"
    launcher.save(lp, format="PNG", optimize=True)
    print(f"[ok]   wrote {lp.relative_to(ROOT)} 512x512 {lp.stat().st_size // 1024} KiB")

    print("make_app_icons: generation complete; running --check ...")
    return run_check()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Generate OpenStereo R1001 three-layer icon set.")
    parser.add_argument("--check", action="store_true", help="Verify existing generated icons.")
    args = parser.parse_args(argv)
    if args.check:
        return run_check()
    return generate()


if __name__ == "__main__":
    sys.exit(main())
