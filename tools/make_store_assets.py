#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
make_store_assets.py — OpenStereo 商店物料合成器（WP10，原创品牌资产，MIT）。

把 Roborazzi + Robolectric 在 JVM 上渲染的**真实 Compose 界面**
（store/screens/real-*.png，由 app/src/test/.../screenshot/*ScreenshotTest.kt 产出，
无需头显/adb）合成进纯白液态玻璃版式；脚本只画玻璃框、标题、胶囊与原创矢量图标，
不画 mock UI、不使用任何第三方 IP 素材。

品牌色对齐 app/src/main/kotlin/.../tokens/OpenTokens.kt 的白玻璃 + 冷青/暖琥珀：
  深墨蓝 INK #10202E（浅底标题）/ 次文字 #33485C / 弱灰 #6B7C8F
  冷青 CYAN #4CC9F0（主强调）/ 深青 CYAN_DEEP #0E6E96（浅底可读）
  暖琥珀 AMBER #FFB454（深度/近景）/ 深琥珀 AMBER_DEEP #A86414
  画布浅渐变 #F7FBFF → #FFFFFF → #FFF6EA（冷白柔光 + 一丝暖琥珀打光）

文案为中英字典（CAPTIONS），措辞与 i18n/OpenStrings.kt 键表一致、只陈述代码已实现
的事实（普通 2D、相对深度、MiDaS Small 轻量、MODEL 帧率依设备、不支持 SBS/TB/全景/
NAS/字幕 v0.2），不使用「最强/媲美」等夸大或比较表述。

用法（需要 Pillow）：
  .venv/bin/python tools/make_store_assets.py
  python3 tools/make_store_assets.py --only details
输出：
  store/poster-2560x1440.jpg  store/square-poster-1024.jpg
  store/detail-1.jpg .. detail-7.jpg（均 2560x1440，<= 5 MiB）
图标 store/icon-1024.jpg 由 tools/make_icon.py 先生成。
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SCREENS = ROOT / "store" / "screens"
STORE = ROOT / "store"

WIDE = (2560, 1440)
SQUARE = 1024
JPEG_QUALITY = 90

# ---- 品牌色（RGB）----
INK = (0x10, 0x20, 0x2E)
INK2 = (0x33, 0x48, 0x5C)
INK3 = (0x6B, 0x7C, 0x8F)
CYAN = (0x4C, 0xC9, 0xF0)
CYAN_DEEP = (0x0E, 0x6E, 0x96)
CYAN_SOFT = (0xE3, 0xF6, 0xFD)
AMBER = (0xFF, 0xB4, 0x54)
AMBER_DEEP = (0xA8, 0x64, 0x14)
AMBER_SOFT = (0xFD, 0xEE, 0xD8)
CANVAS_TOP = (0xF7, 0xFB, 0xFF)
CANVAS_BOTTOM = (0xFF, 0xF6, 0xEA)
GLASS_WHITE = (255, 255, 255)
CAPTION_BG = CYAN_DEEP
CAPTION_FG = (255, 255, 255)

# ---- 中英文案字典（与 OpenStrings 口径一致；不夸大）----
CAPTIONS = {
    "badge_zh": "PICO SPACE PROGRAM · 参赛作品",
    "badge_en": "PICO SPACE PROGRAM · ENTRY",
    "poster_title_line1": "本地 2D",
    "poster_title_line2": "一键变立体",
    "poster_en": "OpenStereo · Local 2D to Stereo",
    "poster_sub_zh": "离线开源的 PICO 本地播放器：普通照片与视频经端侧相对深度与 CPU DIBR 重投影生成双眼 SBS；视频保留原声，支持播放暂停、跳转、强度与眼序调整，全程无网络权限。",
    "poster_sub_en": "Offline open-source PICO player: on-device relative depth and CPU DIBR turn ordinary 2D photos and video into per-eye SBS, with original audio, seek, strength and eye-swap controls. No network permission.",
    "chips": [
        ("本地照片 / 视频", "Local photos / video"),
        ("快速 / MiDaS / 灰度图三档深度", "Quick / MiDaS / depth-map"),
        ("CPU DIBR · 双眼 SBS", "CPU DIBR · per-eye SBS"),
        ("原声 · 进度 · 键盘等价", "Audio · seek · keyboard"),
        ("中英双语 · MIT 开源", "Bilingual · MIT"),
    ],
    "footer": "OpenStereo v0.1 · MIT License · 简体中文 / English · 全程离线",
    "real_frame_pill": "真实 Compose 界面 JVM 渲染 · 非 mock",
    "details": [
        {
            "zh": "选片 · 估深 · SBS 分眼",
            "en": "Pick media · estimate depth · SBS eyes",
            "bullets": [
                ("import", "系统选择器与打开方式", "SAF OpenDocument 选照片/视频，或经 VIEW/SEND 从其他应用调起；不申请存储权限，取消与坏文件有可理解提示。", CYAN_DEEP),
                ("depth", "三档相对深度", "零模型快速色彩估深、固定 SHA 的 MiDaS Small FP16（缺失自动回退）、用户自备对齐灰度图（±2% 宽高比门禁）。", AMBER_DEEP),
                ("stereo", "CPU DIBR 逐像素重投影", "z-buffer 近处覆盖、亚像素逆采样、空洞补齐与透明混合；视差硬限单眼画宽 2%，强度 0 与原图逐像素一致。", CYAN_DEEP),
                ("stereo", "StereoImage 分眼输出", "合成左右半幅 SBS 经 PICO Spatial SDK StereoImage(SideBySide) 分送双眼；平面截图可见左右并排。", INK2),
            ],
            "screens": [("real-w1-library-zh.png", "W1 媒体库 · 简体中文真实渲染"),
                        ("real-w2-pair.png", "W2 左右对照 · 真实 SBS 帧")],
        },
        {
            "zh": "强度 · 预设 · 对比 · 换眼",
            "en": "Strength · presets · compare · swap",
            "bullets": [
                ("settings", "强度滑块 0–100%", "默认 45%（约 0.45% 帧宽，贴近舒适区）；拖动实时重合成，松手持久化；聚焦后 ←/→ ±1%、Shift ±5%。", CYAN_DEEP),
                ("depth", "三档快捷预设", "舒适 30% / 标准 45% / 强 80%，与滑块双向同步；任何档位都受 2% 视差硬限约束。", AMBER_DEEP),
                ("guide", "对比原图", "一键临时把强度归零并记住原值，再点恢复；归零分支左右两半与源像素逐像素相同（单测锁定）。", CYAN_DEEP),
                ("stereo", "交换双眼与左右对照", "眼序开关立即重合成并按文件记忆；左右对照用普通图像显示完整 SBS，便于平面检查与眼序验收。", INK2),
            ],
            "screens": [("real-w2-adjust-model-ready-zh.png", "调整面板 · MODEL 就绪（zh）")],
        },
        {
            "zh": "播放条 · 进度 · 原声 · 键盘",
            "en": "Playback bar · seek · original audio · keys",
            "bullets": [
                ("play", "播放 / 暂停 / 静音", "视频底部常驻控制条，主按钮与 PICO design 控件接 gaze-hover + 捏合/射线/扳机；仅有音轨时显示静音。", CYAN_DEEP),
                ("keyboard", "进度条落点准确", "Slider 命中高度 ≥62dp、拇指尺寸有上限；拖拽中只显示本地时间，松手才 seek，避免 seek 风暴。", AMBER_DEEP),
                ("audio", "原声音轨与焦点降级", "MediaPlayer 播放原声并作为媒体时钟；焦点抢占暂停提示，音轨失败画面继续；sample_sync 标记片用于音画验收。", CYAN_DEEP),
                ("keyboard", "键盘全等价", "Space/Enter 播放暂停，←/→ ±5s（Shift ±15s），M 静音，Esc 按优先级关面板；强度滑块聚焦时方向键 ±1%（Shift ±5%）。", INK2),
            ],
            "screens": [("real-w2-bar-drag.png", "播放条拖拽态 · 真实 Compose 帧"),
                        ("real-w2-audio-banner.png", "音频中断提示横幅 · 真实帧")],
        },
        {
            "zh": "主库窗 + 放映窗双窗",
            "en": "Library window plus player window",
            "bullets": [
                ("grid", "W1 媒体库主窗", "品牌顶栏、打开文件主 CTA、三个内置样片、最近继续卡与可关闭引导；首启即显示内置照片立体预览。", CYAN_DEEP),
                ("stereo", "W2 放映窗", "1180×860 平面窗承载 StereoSurface、字幕行（模式/后端/fps）、播放控制条与调整面板。", AMBER_DEEP),
                ("settings", "调整 / 设置 Subwindow", "深度模式、强度、眼序、深度图与高对比/减动效/关于/许可为独立窄面板；返回键先关面板再关设置。", CYAN_DEEP),
                ("grid", "窗口拓扑有测试锁定", "WindowTopologyTest 断言两个 WindowContainer 与 Manifest / vibelab 三方一致；spatial-lint strict 0 error。", INK2),
            ],
            "screens": [("real-w1-library-zh.png", "W1 主库窗（zh）"),
                        ("real-w2-player-zh.png", "W2 放映窗（zh）")],
        },
        {
            "zh": "调整 · 设置 · 无障碍",
            "en": "Adjust · settings · accessibility",
            "bullets": [
                ("settings", "实底高对比面板", "设置开关切换高对比实底面板，正文对比满足可读性；截图测试覆盖高对比真实树。", CYAN_DEEP),
                ("guide", "减少动效", "减少动效开关关闭面板过渡等有限动画；v0.1 动效本就克制，无无限循环动画与粒子。", AMBER_DEEP),
                ("keyboard", "60dp 热区与语义", "所有可点控件 ≥60dp、Slider 高 ≥62dp，带 contentDescription/liveRegion；spatial-lint 门禁。", CYAN_DEEP),
                ("license", "隐私与许可入口", "设置内关于页列版本、MIT 与第三方许可；PRIVACY 中英双语说明零权限、本地处理与联系方式。", INK2),
            ],
            "screens": [("real-settings-zh.png", "设置 Subwindow（zh）"),
                        ("real-w2-adjust-high-contrast-zh.png", "高对比调整面板（zh）")],
        },
        {
            "zh": "中英双语 · 全量键表",
            "en": "Bilingual zh/en throughout",
            "bullets": [
                ("language", "所有用户可见文案走键表", "OpenCopy ZH/EN 键集合一致由 OpenStringCoverageTest 锁定；源码扫描确保中文仅经 OpenStrings/res。", CYAN_DEEP),
                ("language", "系统语言自动选择", "按系统语言选中文/英文；OpenI18n override 接缝供测试与后续应用内切换，soak 中切换 8 次断言文案。", AMBER_DEEP),
                ("keyboard", "三通道输入等价", "裸手 gaze+捏合、手柄射线+扳机、物理键盘对每个动作都有等价路径，InteractionFocusGuardTest 覆盖九操作。", CYAN_DEEP),
                ("grid", "双语截图无截断", "Roborazzi 渲染 zh/en 全树并人工读图核对：无裁切、无半切标签、无重叠、无 CJK 标点行首。", INK2),
            ],
            "screens": [("real-w1-library-en.png", "W1 Library · English"),
                        ("real-settings-en.png", "Settings · English")],
        },
        {
            "zh": "MIT 开源 · 本地隐私",
            "en": "MIT open source · private by design",
            "bullets": [
                ("license", "MIT 产品代码与原创素材", "内核复用自同源 MIT stereo-viewer 并逐文件登记；MiDaS 权重 MIT、EfficientNet Apache-2.0、LiteRT Apache-2.0、PICO SDK 专有 EULA 仅 Maven。", CYAN_DEEP),
                ("lock", "零权限 · 无 INTERNET", "Manifest 无任何 uses-permission；应用技术上无法联网，模型仅构建期由固定 SHA 脚本拉取，运行期离线。", AMBER_DEEP),
                ("cache", "数据只在应用私有存储", "设置与播放位置存 openstereo_settings（MODE_PRIVATE），allowBackup=false，卸载即清除；SAF 授权可撤销。", CYAN_DEEP),
                ("license", "三道合规门禁", "check-ip-gate / zero-leak-audit / verify-licenses 与 199 个 JVM 测试、45 分钟种子 soak、vibelab_check FAIL 0 共同守门。", INK2),
            ],
            "screens": [("real-legal.png", "关于 / 许可页 · 真实渲染"),
                        ("real-settings-zh.png", "设置 · 隐私与关于入口（zh）")],
        },
    ],
}


# ---------------------------------------------------------------------------
# 字体 / 文本
# ---------------------------------------------------------------------------
_FONT_CACHE: dict[tuple[int, bool], ImageFont.FreeTypeFont] = {}


def font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont:
    key = (max(10, int(size)), bold)
    if key in _FONT_CACHE:
        return _FONT_CACHE[key]
    names = (
        ["STHeiti Medium.ttc", "PingFang.ttc", "Hiragino Sans GB.ttc"]
        if bold
        else ["PingFang.ttc", "Hiragino Sans GB.ttc", "STHeiti Light.ttc", "STHeiti Medium.ttc"]
    )
    paths = [Path("/System/Library/Fonts") / n for n in names]
    paths += [
        ROOT / "tools" / "fonts" / "NotoSansSC-VF.ttf",
        Path("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"),
        Path("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"),
    ]
    for path in paths:
        if path.exists():
            try:
                f = ImageFont.truetype(str(path), max(10, int(size)))
                _FONT_CACHE[key] = f
                return f
            except Exception:
                continue
    f = ImageFont.load_default()
    _FONT_CACHE[key] = f
    return f


def text_size(draw: ImageDraw.ImageDraw, text: str, f: ImageFont.ImageFont) -> tuple[float, float]:
    box = draw.textbbox((0, 0), text, font=f)
    return box[2] - box[0], box[3] - box[1]


def _tokenize(text: str) -> list[str]:
    tokens: list[str] = []
    buf = ""
    for ch in text:
        if ch.isascii() and (ch.isalnum() or ch in "./→°%+-–—()"):
            buf += ch
        else:
            if buf:
                tokens.append(buf)
                buf = ""
            tokens.append(ch)
    if buf:
        tokens.append(buf)
    return tokens


NO_LINE_START = set("，。、；：！？）」』》〉】,.;:!?)]}")


def wrap_text(draw: ImageDraw.ImageDraw, text: str, f: ImageFont.ImageFont, max_width: int) -> list[str]:
    lines: list[str] = []
    line = ""
    for tok in _tokenize(text):
        candidate = line + tok
        w, _ = text_size(draw, candidate, f)
        if w <= max_width or not line:
            line = candidate
        elif tok in NO_LINE_START:
            line = candidate
        else:
            lines.append(line.strip())
            line = "" if tok == " " else tok
    if line.strip():
        lines.append(line.strip())
    return lines


def draw_block(draw: ImageDraw.ImageDraw, text: str, xy: tuple[int, int], f: ImageFont.ImageFont,
               fill: tuple[int, int, int], max_width: int, line_gap: int = 10) -> int:
    x, y = xy
    for line in wrap_text(draw, text, f, max_width):
        draw.text((x, y), line, font=f, fill=fill)
        _, h = text_size(draw, line, f)
        y += int(h) + line_gap
    return y


# ---------------------------------------------------------------------------
# 画布 / 光 / 玻璃
# ---------------------------------------------------------------------------
def gradient_canvas(w: int, h: int, top: tuple[int, int, int], bottom: tuple[int, int, int]) -> Image.Image:
    strip = Image.new("RGB", (1, h))
    px = strip.load()
    for y in range(h):
        t = y / max(1, h - 1)
        px[0, y] = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))  # type: ignore
    return strip.resize((w, h)).convert("RGBA")


def add_glow(canvas: Image.Image, cx: int, cy: int, radius: int, color: tuple[int, int, int], alpha: int) -> None:
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse((cx - radius, cy - radius, cx + radius, cy + radius), fill=color + (alpha,))
    layer = layer.filter(ImageFilter.GaussianBlur(radius // 3))
    canvas.alpha_composite(layer)


def rounded_mask(size: tuple[int, int], radius: int) -> Image.Image:
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius=radius, fill=255)
    return mask


def shadow_layer(size: tuple[int, int], box: tuple[int, int, int, int], radius: int,
                 blur: int = 36, offset: tuple[int, int] = (0, 16), alpha: int = 90) -> Image.Image:
    layer = Image.new("RGBA", size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x0, y0, x1, y1 = box
    d.rounded_rectangle((x0 + offset[0], y0 + offset[1], x1 + offset[0], y1 + offset[1]),
                        radius=radius, fill=(16, 32, 46, alpha))
    return layer.filter(ImageFilter.GaussianBlur(blur))


def glass_card(canvas: Image.Image, box: tuple[int, int, int, int], radius: int = 26,
               fill: tuple[int, int, int, int] = (255, 255, 255, 236),
               border: tuple[int, int, int, int] = (255, 255, 255, 255)) -> ImageDraw.ImageDraw:
    canvas.alpha_composite(shadow_layer(canvas.size, box, radius))
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).rounded_rectangle(box, radius=radius, fill=fill, outline=border, width=2)
    canvas.alpha_composite(layer)
    return ImageDraw.Draw(canvas)


def pill(canvas: Image.Image, center: tuple[int, int], text: str, f: ImageFont.FreeTypeFont,
         bg: tuple[int, int, int, int], fg: tuple[int, int, int], pad_x: int = 28, pad_y: int = 12,
         border: tuple[int, int, int, int] | None = None) -> tuple[int, int]:
    d = ImageDraw.Draw(canvas)
    tw, th = text_size(d, text, f)
    w = int(tw + pad_x * 2)
    h = int(th + pad_y * 2)
    r = h // 2
    cx, cy = center
    box = (cx - w // 2, cy - h // 2, cx + w // 2, cy + h // 2)
    if bg[3] > 0:
        canvas.alpha_composite(shadow_layer(canvas.size, box, r, blur=16, offset=(0, 5), alpha=36))
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    ld.rounded_rectangle(box, radius=r, fill=bg, outline=border, width=2 if border else 0)
    canvas.alpha_composite(layer)
    ImageDraw.Draw(canvas).text((cx, cy - 1), text, font=f, fill=fg, anchor="mm")
    return w, h


# ---------------------------------------------------------------------------
# 真实截图放置
# ---------------------------------------------------------------------------
def load_screen(name: str) -> Image.Image:
    p = SCREENS / name
    if not p.exists():
        raise FileNotFoundError(f"missing real screen {p}; run :app:recordStoreScreens first")
    return Image.open(p).convert("RGBA")


def contain_size(src: tuple[int, int], max_w: int, max_h: int) -> tuple[int, int]:
    scale = min(max_w / src[0], max_h / src[1])
    return max(1, int(src[0] * scale)), max(1, int(src[1] * scale))


def place_screen(canvas: Image.Image, name: str, center: tuple[int, int], max_w: int, max_h: int,
                 radius: int = 28) -> tuple[int, int, int, int]:
    src = load_screen(name)
    w, h = contain_size(src.size, max_w, max_h)
    img = src.resize((w, h), Image.LANCZOS)
    x = int(center[0] - w / 2)
    y = int(center[1] - h / 2)
    box = (x, y, x + w, y + h)
    canvas.alpha_composite(shadow_layer(canvas.size, box, radius, blur=40, offset=(0, 20), alpha=110))
    rounded = img.copy()
    rounded.putalpha(rounded_mask((w, h), radius))
    canvas.alpha_composite(rounded, (x, y))
    d = ImageDraw.Draw(canvas)
    d.rounded_rectangle(box, radius=radius, outline=(255, 255, 255, 255), width=3)
    d.rounded_rectangle((x + 3, y + 3, x + w - 3, y + h - 3), radius=max(4, radius - 3),
                         outline=CYAN_DEEP + (70,), width=1)
    return box


# ---------------------------------------------------------------------------
# 原创矢量 glyph（与 OpenIcons 语义对应）
# ---------------------------------------------------------------------------
def draw_glyph(d: ImageDraw.ImageDraw, kind: str, cx: float, cy: float, r: float,
               color: tuple[int, int, int], width: int = 7) -> None:
    w = width
    if kind == "import":
        d.rounded_rectangle((cx - r * 0.8, cy - r * 0.55, cx + r * 0.8, cy + r * 0.7),
                            radius=int(r * 0.16), outline=color, width=w)
        d.line((cx, cy - r * 0.75, cx, cy + r * 0.15), fill=color, width=w)
        d.line((cx - r * 0.32, cy - r * 0.05, cx, cy + r * 0.28, cx + r * 0.32, cy - r * 0.05),
               fill=color, width=w, joint="curve")
    elif kind == "stereo":
        d.rounded_rectangle((cx - r * 0.95, cy - r * 0.6, cx + r * 0.15, cy + r * 0.6),
                            radius=int(r * 0.18), outline=color, width=w)
        d.rounded_rectangle((cx - r * 0.15, cy - r * 0.6, cx + r * 0.95, cy + r * 0.6),
                            radius=int(r * 0.18), outline=color, width=w)
        d.ellipse((cx - r * 0.62, cy - r * 0.28, cx - r * 0.2, cy + r * 0.14), fill=color)
        d.ellipse((cx + r * 0.2, cy - r * 0.28, cx + r * 0.62, cy + r * 0.14), fill=color)
    elif kind == "depth":
        for i, yy in enumerate((-0.55, 0.0, 0.55)):
            y = cy + r * yy
            d.line((cx - r * 0.85, y, cx, y + r * 0.42, cx + r * 0.85, y),
                   fill=color, width=w, joint="curve")
    elif kind == "settings":
        d.rounded_rectangle((cx - r * 0.9, cy - r * 0.55, cx + r * 0.9, cy - r * 0.15),
                            radius=int(r * 0.2), outline=color, width=w)
        d.rounded_rectangle((cx - r * 0.9, cy + r * 0.15, cx + r * 0.9, cy + r * 0.55),
                            radius=int(r * 0.2), outline=color, width=w)
        d.ellipse((cx - r * 0.28, cy - r * 0.72, cx + r * 0.28, cy - r * 0.12), fill=color)
        d.ellipse((cx + r * 0.12, cy, cx + r * 0.68, cy + r * 0.6), fill=color)
    elif kind == "language":
        d.ellipse((cx - r * 0.8, cy - r * 0.8, cx + r * 0.8, cy + r * 0.8), outline=color, width=w)
        d.line((cx, cy - r * 0.8, cx, cy + r * 0.8), fill=color, width=max(3, w - 2))
        d.arc((cx - r * 0.8, cy - r * 0.45, cx + r * 0.8, cy + r * 0.45), 20, 160, fill=color, width=max(3, w - 2))
        d.arc((cx - r * 0.8, cy - r * 0.45, cx + r * 0.8, cy + r * 0.45), 200, 340, fill=color, width=max(3, w - 2))
    elif kind == "keyboard":
        d.rounded_rectangle((cx - r * 0.95, cy - r * 0.55, cx + r * 0.95, cy + r * 0.55),
                            radius=int(r * 0.16), outline=color, width=w)
        for row in range(2):
            for col in range(5):
                kx = cx - r * 0.66 + col * r * 0.33
                ky = cy - r * 0.22 + row * r * 0.42
                d.rounded_rectangle((kx - r * 0.1, ky - r * 0.09, kx + r * 0.1, ky + r * 0.09),
                                    radius=4, fill=color)
    elif kind == "play":
        d.rounded_rectangle((cx - r * 0.9, cy - r * 0.7, cx + r * 0.9, cy + r * 0.7),
                            radius=int(r * 0.2), outline=color, width=w)
        d.polygon([(cx - r * 0.25, cy - r * 0.4), (cx - r * 0.25, cy + r * 0.4),
                   (cx + r * 0.45, cy)], fill=color)
    elif kind == "audio":
        d.rounded_rectangle((cx - r * 0.75, cy - r * 0.2, cx - r * 0.2, cy + r * 0.45),
                            radius=int(r * 0.12), fill=color)
        d.arc((cx - r * 0.3, cy - r * 0.55, cx + r * 0.55, cy + r * 0.55), -60, 60, fill=color, width=w)
        d.arc((cx - r * 0.55, cy - r * 0.8, cx + r * 0.8, cy + r * 0.8), -50, 50, fill=color, width=max(3, w - 2))
    elif kind == "guide":
        d.ellipse((cx - r * 0.55, cy - r * 0.85, cx + r * 0.55, cy + r * 0.25), outline=color, width=w)
        d.line((cx - r * 0.2, cy + r * 0.45, cx + r * 0.2, cy + r * 0.45), fill=color, width=w)
        d.line((cx - r * 0.12, cy + r * 0.68, cx + r * 0.12, cy + r * 0.68), fill=color, width=w)
        d.line((cx, cy - r * 0.5, cx, cy - r * 0.05), fill=color, width=w)
    elif kind == "license":
        d.rounded_rectangle((cx - r * 0.65, cy - r * 0.8, cx + r * 0.65, cy + r * 0.8),
                            radius=int(r * 0.12), outline=color, width=w)
        d.line((cx - r * 0.35, cy - r * 0.35, cx + r * 0.35, cy - r * 0.35), fill=color, width=max(3, w - 2))
        d.line((cx - r * 0.35, cy - r * 0.05, cx + r * 0.35, cy - r * 0.05), fill=color, width=max(3, w - 2))
        d.ellipse((cx - r * 0.28, cy + r * 0.25, cx + r * 0.28, cy + r * 0.81), outline=color, width=max(3, w - 2))
    elif kind == "lock":
        d.rounded_rectangle((cx - r * 0.6, cy - r * 0.1, cx + r * 0.6, cy + r * 0.75),
                            radius=int(r * 0.14), fill=color)
        d.arc((cx - r * 0.38, cy - r * 0.75, cx + r * 0.38, cy + r * 0.25), 180, 360, fill=color, width=w)
    elif kind == "cache":
        d.rounded_rectangle((cx - r * 0.55, cy - r * 0.55, cx + r * 0.55, cy + r * 0.75),
                            radius=int(r * 0.12), outline=color, width=w)
        d.line((cx - r * 0.75, cy - r * 0.55, cx + r * 0.75, cy - r * 0.55), fill=color, width=w)
        for dx in (-0.2, 0.0, 0.2):
            d.line((cx + r * dx, cy - r * 0.2, cx + r * dx, cy + r * 0.45), fill=color, width=max(3, w - 2))
    elif kind == "grid":
        for ix in (-1, 1):
            for iy in (-1, 1):
                x0 = cx + ix * r * 0.52 - r * 0.34
                y0 = cy + iy * r * 0.52 - r * 0.34
                d.rounded_rectangle((x0, y0, x0 + r * 0.68, y0 + r * 0.68),
                                    radius=int(r * 0.14), fill=color)
    else:
        d.ellipse((cx - r * 0.7, cy - r * 0.7, cx + r * 0.7, cy + r * 0.7), outline=color, width=w)


def bullet_card(canvas: Image.Image, box: tuple[int, int, int, int], kind: str,
                title: str, body: str, accent: tuple[int, int, int]) -> None:
    x0, y0, x1, y1 = box
    glass_card(canvas, box, radius=26)
    d = ImageDraw.Draw(canvas)
    tile = (x0 + 24, y0 + 24, x0 + 24 + 88, y0 + 24 + 88)
    tile_layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    td = ImageDraw.Draw(tile_layer)
    td.rounded_rectangle(tile, radius=24, fill=accent + (30,))
    td.rounded_rectangle(tile, radius=24, outline=accent + (120,), width=2)
    canvas.alpha_composite(tile_layer)
    draw_glyph(ImageDraw.Draw(canvas), kind, tile[0] + 44, tile[1] + 44, 33, accent, width=7)

    tx = tile[2] + 24
    d.text((tx, y0 + 28), title, font=font(36, bold=True), fill=INK)
    draw_block(d, body, (tx, y0 + 80), font(25), INK2, max_width=x1 - tx - 26, line_gap=8)


def save_jpg(canvas: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(path, "JPEG", quality=JPEG_QUALITY, optimize=True, progressive=True)
    size = path.stat().st_size
    with Image.open(path) as im:
        print(f"wrote {path.relative_to(ROOT)}  {im.size[0]}x{im.size[1]}  {size // 1024} KiB")
    if size > 5 * 1024 * 1024:
        raise SystemExit(f"asset too large: {path} {size} bytes")


# ---------------------------------------------------------------------------
# 详情图框架
# ---------------------------------------------------------------------------
def detail_base(index: int, zh_title: str, en_title: str) -> Image.Image:
    c = gradient_canvas(*WIDE, CANVAS_TOP, CANVAS_BOTTOM)
    add_glow(c, 2360, 120, 520, AMBER, 46)
    add_glow(c, 120, 1380, 460, CYAN, 40)
    add_glow(c, 1280, 720, 720, (255, 255, 255), 90)

    d = ImageDraw.Draw(c)
    badge = (96, 60, 192, 156)
    c.alpha_composite(shadow_layer(c.size, badge, 28, blur=20, offset=(0, 8), alpha=70))
    bl = Image.new("RGBA", c.size, (0, 0, 0, 0))
    ImageDraw.Draw(bl).rounded_rectangle(badge, radius=28, fill=CYAN_DEEP + (255,))
    c.alpha_composite(bl)
    ImageDraw.Draw(c).text((badge[0] + 48, badge[1] + 50), f"{index:02d}",
                           font=font(44, bold=True), fill=(255, 255, 255), anchor="mm")

    d.text((220, 62), zh_title, font=font(72, bold=True), fill=INK)
    d.text((224, 156), en_title, font=font(30), fill=INK3)

    lock_f = font(30, bold=True)
    lock_text = "OpenStereo 开源2D转立体"
    lock_w, _ = text_size(d, lock_text, lock_f)
    lock_right = 2464
    d.text((lock_right, 104), lock_text, font=lock_f, fill=INK2, anchor="rm")
    draw_glyph(d, "stereo", lock_right - lock_w - 44, 104, 26, CYAN_DEEP, width=6)

    d.line((96, 1330, 2464, 1330), fill=(16, 32, 46, 38), width=2)
    d.text((96, 1372), CAPTIONS["footer"], font=font(25), fill=INK3)
    pill(c, (2130, 1378), CAPTIONS["real_frame_pill"], font(23, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=24, pad_y=12)
    return c


def _cards_2x2(c: Image.Image, bullets: list) -> None:
    """四张要点卡 2x2 紧凑网格（与顶部双屏版式配套，卡底 1290 避开 1330 分隔线）。"""
    positions = [(96, 950, 1240, 1110), (1320, 950, 2464, 1110),
                 (96, 1130, 1240, 1290), (1320, 1130, 2464, 1290)]
    for (kind, title, body, accent), box in zip(bullets, positions):
        bullet_card(c, box, kind, title, body, accent)


def layout_two_top_grid(c: Image.Image, screens: list, bullets: list) -> None:
    """两张截图并排置顶（各占左右槽位，contain 不裁切），标题胶囊在帧下，
    四张要点卡 2x2 在下。detail-4 首版验证无重叠；用于 1/3/4/6/7。"""
    place_screen(c, screens[0][0], center=(620, 560), max_w=1080, max_h=620, radius=28)
    place_screen(c, screens[1][0], center=(1940, 560), max_w=1080, max_h=620, radius=28)
    pill(c, (620, 902), screens[0][1], font(23, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=22, pad_y=10)
    pill(c, (1940, 902), screens[1][1], font(23, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=22, pad_y=10)
    _cards_2x2(c, bullets)


def layout_single_left_cards(c: Image.Image, screens: list, bullets: list) -> None:
    """左列四张高卡，右侧一张高截图（detail-2：强度/预设/对比/换眼，单张调整面板）。"""
    y = 236
    for kind, title, body, accent in bullets:
        bullet_card(c, (96, y, 1120, y + 240), kind, title, body, accent)
        y += 252
    name, cap = screens[0]
    place_screen(c, name, center=(1790, 720), max_w=1280, max_h=1010, radius=32)
    pill(c, (1790, 1262), cap, font(25, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=26, pad_y=12)


def layout_detail5(c: Image.Image, screens: list, bullets: list) -> None:
    """detail-5：左列四张高卡，右侧两张竖面板错位并排（设置 + 高对比调整）。"""
    y = 236
    for kind, title, body, accent in bullets:
        bullet_card(c, (96, y, 1180, y + 240), kind, title, body, accent)
        y += 252
    place_screen(c, screens[0][0], center=(1700, 560), max_w=760, max_h=620, radius=28)
    place_screen(c, screens[1][0], center=(2180, 760), max_w=560, max_h=980, radius=28)
    pill(c, (1700, 902), screens[0][1], font(22, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=20, pad_y=10)
    pill(c, (2180, 1280), screens[1][1], font(22, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=20, pad_y=10)


def build_detail(index: int, spec: dict) -> Image.Image:
    c = detail_base(index, spec["zh"], spec["en"])
    bullets = spec["bullets"]
    screens = spec["screens"]
    if len(screens) == 1:
        layout_single_left_cards(c, screens, bullets)
    elif index == 5:
        layout_detail5(c, screens, bullets)
    else:
        # index 1/3/4/6/7：统一双屏置顶 + 2x2 卡片，杜绝右侧截图互相压盖。
        layout_two_top_grid(c, screens, bullets)
    return c


# ---------------------------------------------------------------------------
# 海报 / 方海报
# ---------------------------------------------------------------------------
def build_poster() -> Image.Image:
    c = gradient_canvas(*WIDE, CANVAS_TOP, CANVAS_BOTTOM)
    add_glow(c, 2050, 700, 760, AMBER, 60)
    add_glow(c, 2350, 250, 420, CYAN, 40)
    add_glow(c, 300, 1250, 520, CYAN, 26)

    d = ImageDraw.Draw(c)
    # 右侧装饰同心环（青/琥珀细线），圆心与右侧播放器帧对齐。
    for r, color, a in ((620, CYAN_DEEP, 50), (560, AMBER_DEEP, 40), (500, CYAN_DEEP, 30)):
        ring = Image.new("RGBA", c.size, (0, 0, 0, 0))
        rd = ImageDraw.Draw(ring)
        rd.ellipse((1990 - r, 700 - r, 1990 + r, 700 + r), outline=color + (a,), width=3)
        c.alpha_composite(ring)

    pill(c, (360, 150), CAPTIONS["badge_zh"], font(32, bold=True),
         bg=CYAN + (30,), fg=CYAN_DEEP, pad_x=30, pad_y=14, border=CYAN_DEEP + (150,))
    d = ImageDraw.Draw(c)
    # 主标题两行，字号 156（字高约 156px ≥ 1440*6%=86.4px），左栏宽 ≤1180。
    d.text((110, 236), CAPTIONS["poster_title_line1"], font=font(156, bold=True), fill=INK)
    d.text((110, 418), CAPTIONS["poster_title_line2"], font=font(156, bold=True), fill=CYAN_DEEP)
    d.text((116, 610), CAPTIONS["poster_en"], font=font(52, bold=True), fill=AMBER_DEEP)
    draw_block(d, CAPTIONS["poster_sub_zh"], (116, 700), font(36), INK2, max_width=1080, line_gap=14)

    cx, cy = 116, 1010
    for zh, _en in CAPTIONS["chips"]:
        f = font(29, bold=True)
        tw, th = text_size(d, zh, f)
        cw, ch = int(tw + 48), int(th + 24)
        if cx + cw > 1200:
            cx = 116
            cy += ch + 20
        pill(c, (cx + cw // 2, cy + ch // 2), zh, f,
             bg=(255, 255, 255, 238), fg=INK, pad_x=24, pad_y=12, border=CYAN_DEEP + (110,))
        cx += cw + 20

    d.text((116, 1330), CAPTIONS["footer"], font=font(26), fill=INK3)

    # 右侧真实播放器帧（任务要求：右真实 Roborazzi 播放器帧 + 安全区）。
    # 约束在 x 1280..2460 / y 276..1136，右缘距画布 100px、不压底部分隔线。
    place_screen(c, "real-w2-player-zh.png", center=(1870, 706), max_w=1180, max_h=880, radius=34)
    pill(c, (1870, 1206), "真实 W2 播放器 · 简体中文 Compose 渲染", font(27, bold=True),
         bg=CAPTION_BG + (238,), fg=CAPTION_FG, pad_x=28, pad_y=13)
    return c


def build_square() -> Image.Image:
    c = gradient_canvas(SQUARE, SQUARE, CANVAS_TOP, CANVAS_BOTTOM)
    add_glow(c, 512, 360, 420, CYAN, 70)
    add_glow(c, 180, 900, 300, AMBER, 40)
    d = ImageDraw.Draw(c)

    icon_path = STORE / "icon-1024.jpg"
    if icon_path.exists():
        icon = Image.open(icon_path).convert("RGBA").resize((440, 440), Image.LANCZOS)
        box = (292, 108, 732, 548)
        c.alpha_composite(shadow_layer(c.size, box, 104, blur=44, offset=(0, 22), alpha=130))
        icon_r = icon.copy()
        icon_r.putalpha(rounded_mask((440, 440), 104))
        c.alpha_composite(icon_r, (292, 108))
        d.rounded_rectangle(box, radius=104, outline=(255, 255, 255, 235), width=4)
    else:
        draw_glyph(d, "stereo", 512, 330, 170, CYAN_DEEP, width=18)

    d.text((512, 668), "OpenStereo", font=font(104, bold=True), fill=INK, anchor="mm")
    d.text((512, 772), "开源 2D 转立体", font=font(52, bold=True), fill=CYAN_DEEP, anchor="mm")
    pill(c, (512, 868), "离线 · MIT 开源 · 中英双语 · 双眼 SBS", font(27, bold=True),
         bg=(255, 255, 255, 238), fg=INK2, pad_x=28, pad_y=13, border=CYAN_DEEP + (130,))
    d = ImageDraw.Draw(c)
    d.text((512, 952), "PICO Space Pro · Spatial SDK 6.3.4", font=font(24), fill=INK3, anchor="mm")
    return c


DETAIL_SPECS = CAPTIONS["details"]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Composite OpenStereo store assets from real screens.")
    parser.add_argument("--only", choices=["poster", "square", "details", "all"], default="all")
    args = parser.parse_args(argv)

    if args.only in ("all", "poster"):
        save_jpg(build_poster(), STORE / "poster-2560x1440.jpg")
    if args.only in ("all", "square"):
        save_jpg(build_square(), STORE / "square-poster-1024.jpg")
    if args.only in ("all", "details"):
        for i, spec in enumerate(DETAIL_SPECS, start=1):
            save_jpg(build_detail(i, spec), STORE / f"detail-{i}.jpg")
    print("make_store_assets: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
