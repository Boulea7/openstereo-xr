# store/ — OpenStereo 商店物料与真实截图

本目录存放 OpenStereo 的 PICO Vibe Lab / PICO Space Program 商店物料。
所有**界面帧都是 Roborazzi + Robolectric 在 JVM 上渲染的真实 Compose 树**
（`app/src/test/kotlin/io/github/boulea7/openstereo/screenshot/`），
合成脚本只绘制玻璃版式、标题、胶囊与原创矢量符号，不画 mock UI，
不使用任何第三方影视/游戏 IP 素材或外部图片。

## 物料清单与 vibelab.yaml 映射

| 文件 | 尺寸 | 用途 / 清单字段 | 生成器 |
| --- | --- | --- | --- |
| `icon-1024.jpg` | 1024×1024 JPEG，≤4 MiB | 应用图标（原创青/琥珀双眼 SBS 品牌符号）；`app.icon` | `tools/make_icon.py` |
| `poster-2560x1440.jpg` | 2560×1440 JPEG，≤5 MiB | 宽海报/Feature Graphic，左标题「本地 2D 一键变立体」（字高 ≥ 画布 6%）+ 右侧真实 W2 播放器帧（安全区内）；`app.landscape` | `tools/make_store_assets.py` |
| `square-poster-1024.jpg` | 1024×1024 JPEG，≤5 MiB | 赛事方方海报（嵌入 `icon-1024.jpg`）；Vibe Lab 方海报检查项 | `tools/make_store_assets.py`（`--only square`） |
| `detail-1.jpg` | 2560×1440 JPEG | ① 选片 · 估深 · SBS 分眼（W1 媒体库 zh + W2 左右对照 SBS 帧）；`app.detail_images[0]` | 同上（`--only details`） |
| `detail-2.jpg` | 2560×1440 JPEG | ② 强度 · 预设 · 对比 · 换眼（调整面板 MODEL 就绪 zh） | 同上 |
| `detail-3.jpg` | 2560×1440 JPEG | ③ 播放条 · 进度 · 原声 · 键盘（拖拽态 + 音频中断横幅） | 同上 |
| `detail-4.jpg` | 2560×1440 JPEG | ④ 主库窗 + 放映窗双窗（W1 zh + W2 播放器 zh） | 同上 |
| `detail-5.jpg` | 2560×1440 JPEG | ⑤ 调整 · 设置 · 无障碍（设置 zh + 高对比调整 zh） | 同上 |
| `detail-6.jpg` | 2560×1440 JPEG | ⑥ 中英双语 · 全量键表（W1 Library en + Settings en） | 同上 |
| `detail-7.jpg` | 2560×1440 JPEG | ⑦ MIT 开源 · 本地隐私（许可与合规页 + 设置 zh） | 同上 |
| `eye-mark-L.png` | 1024×1024 PNG | 原创左眼序标记（冷青底 + 白 L + 左向三角），Day9 头显眼序验收 | `tools/make_eye_mark.py` |
| `eye-mark-R.png` | 1024×1024 PNG | 原创右眼序标记（暖琥珀底 + 深墨 R + 右向三角） | 同上 |
| `eye-mark-sbs.png` | 2048×1024 PNG | L/R 并排 SBS 标记片，可直接经 OpenStereo 打开核对眼序与「交换双眼」 | 同上 |
| `screens/real-*.png` | 各帧原始像素 | `:app:recordStoreScreens` 产出的真实 Compose 帧（已提交，供合成与人工核对） | Gradle 截图任务 |

包内 R1001 三层空间图标不在本目录，而在 `app/src/main/res/drawable-nodpi/`
（`icon_3d_layer_0/1/2.png` + `icon_3d_sdf_0/1/2.png`）、
`app/src/main/res/values/drawables_3d.xml` 与
`app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png`，由仓库根的
`tools/make_app_icons.py` 生成并自带 `--check`（内切圆 alpha、卡片预设、
前标四边留白 ≥12%）。它与 `icon-1024.jpg` 是同一套原创青/琥珀双眼品牌语言，
但分层结构严格按 PXRC-Package-R1001 契约。

`vibelab.yaml` 的 `app.icon` / `app.landscape` / `app.detail_images`
与上表一一对应；`tools/vibelab_check.py` 会校验精确尺寸、格式与体积。

## 重新生成

需要 Python 3 与 Pillow（仓库本地虚拟环境已装 Pillow 13）：

```bash
# 1) （可选）重新渲染真实界面帧到 store/screens/（需要 JDK21 + Android SDK，离线）
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --offline :app:recordStoreScreens

# 2) 生成原创图标与 L/R 眼序标记
.venv/bin/python tools/make_icon.py
.venv/bin/python tools/make_eye_mark.py

# 2b) 生成包内 R1001 三层图标 / SDF 掩码 / mipmap 启动器并做几何校验
.venv/bin/python tools/make_app_icons.py
.venv/bin/python tools/make_app_icons.py --check

# 3) 合成海报 / 方海报 / 7 张详情图
.venv/bin/python tools/make_store_assets.py            # 全部
.venv/bin/python tools/make_store_assets.py --only poster
.venv/bin/python tools/make_store_assets.py --only square
.venv/bin/python tools/make_store_assets.py --only details

# 4) 规格校验（FAIL 必须为 0）
python3 -I tools/vibelab_check.py .
```

字体：合成脚本优先使用 macOS 系统字体
`/System/Library/Fonts/STHeiti Medium.ttc`、`Hiragino Sans GB.ttc`、
`PingFang.ttc`；也支持把 OFL 的 Noto Sans SC 可变字体放到
`tools/fonts/NotoSansSC-VF.ttf`（该 17.7 MB 字体文件被 `.gitignore`
忽略、不入库，仅 `tools/fonts/NotoSansSC-OFL.txt` 许可证文本入库）。
在无 macOS 字体的 CI/Linux 上，脚本回退到 Noto CJK / DejaVu；
CI 的 python-gates 作业只运行门禁与规格检查，不重新合成图片
（成品 JPG/PNG 已提交）。

## 文案口径

`tools/make_store_assets.py` 顶部的 `CAPTIONS` 是中英双语字典，
措辞与 `app/src/main/.../i18n/OpenStrings.kt` 键表一致，只陈述代码已实现
的事实：ZipDepth 离线估深、普通片默认原画、SBS/TB 拆眼、视频时域平滑、
无网络权限、MIT 开源；不使用「最强 / 媲美 / 颠覆」等夸大或比较表述，
也不出现任何对标产品名或第三方影视/游戏 IP 词
（由 `scripts/check-ip-gate.sh` 扫描 `store/` 等发布面）。
修改商店文案后必须重跑合成并逐张人工读图核对：无裁切、无半切标签、
无重叠、无黑边、无 CJK 标点行首。

## 眼序标记片用法（Day9）

把 `eye-mark-sbs.png`（或分别把 L/R 两张）推到头显可访问位置，
用 OpenStereo 打开并切到「左右对照」或直接进入放映：
正确眼序下 L 标记进左眼、R 标记进右眼；点击「交换双眼」后两者互换。
该标记片为确定性原创图形，不含任何第三方素材。

## 许可

本目录原创合成图、图标与眼序标记随项目以 MIT License 发布；
`screens/` 内的 Compose 渲染帧是本项目 MIT 代码的截图。
图中出现的 PICO / MiDaS / LiteRT 等名称归各自权利人所有，
仅用于说明兼容性与组件归属，详见 `THIRD_PARTY_NOTICES.md`
与 `ASSET_CREDITS.md`。


AI 预览的详情图 2 使用 `real-w2-ai-video-zh.png`，由真实 Adjust 面板的 Compose 截图测试生成。图中展示视频转换、零视差平面和防闪烁开关。生成时优先使用 `tools/fonts/NotoSansSC-VF.ttf`（本地可选，OFL-1.1）。[素材来源](../ASSET_CREDITS.md)
