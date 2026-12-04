# Asset Credits / 素材台账

OpenStereo v0.1 随仓 / 随 APK 分发的素材逐条登记。所有素材均为**原创 MIT**
（本项目或同源 `pico-space-pro-kit` 自有示例）或**美国联邦政府公共领域**作品；
不包含任何第三方影视 / 游戏 / 商业应用的图标、截图、文案或美术。

复制日期：2026-12-04（源锁定 commit `9e9a46cba8776debb04727265efb6d02314850a3`）。
哈希为 `shasum -a 256`。

## 1. 内置媒体（`app/src/main/res/raw/`，随 APK 打包）

| 新路径 | 源路径（pico-space-pro-kit/examples/stereo-viewer） | 大小（字节） | SHA-256 | 许可 / 来源 |
| --- | --- | ---: | --- | --- |
| `app/src/main/res/raw/sample_photo.webp` | `app/src/main/res/raw/sample_photo.webp` | 41,556 | `b358420f29ba9bc809ee92850f425980514158edf354366912301160afed35a8` | **Public Domain**（美国 NPS NPGallery，Asset `F44FF828-155D-4519-3E8CDA6F43338416`，照片名 *Dead Mesquite*，1024×768）。<https://npgallery.nps.gov/AssetDetail/F44FF828-155D-4519-3E8CDA6F43338416> |
| `app/src/main/res/raw/sample_motion.webm` | `app/src/main/res/raw/sample_motion.webm` | 80,641 | `efc767e44b3c6b387b4386e46829c1cb64d86e8a41c0552a890c8dec76d470a2` | 原创 4 s、480×270@24fps、96 帧无声运动样片（青玉球越过陶土球）；**MIT**，生成器 `tools/render_motion.py`（源 `art/render_motion.py`，需 NumPy + FFmpeg VP9） |
| `app/src/main/res/raw/sample_sync.mp4` | `app/src/main/res/raw/sample_sync.mp4` | 94,559 | `27f0bf043ac458502552c7e66d1fb0b5504129be96ebbf295f153be91bd8f895` | 原创 4 s 音画同步样片：H.264 480×270@24 + mono 48 kHz AAC-LC，三灯三音符（G4/B4/D5，0.75/2.00/3.25 s）；**MIT**，生成器 `tools/render_sync_sample.py`（源 `art/render_sync_sample.py`，需 FFmpeg libx264/AAC） |

样片标记表与再生成命令见源示例 `art/README.md`；生成脚本已复制到本仓
`tools/render_motion.py`、`tools/render_sync_sample.py`（带 OPENSTEREO-VENDOR 头）。

## 2. R1001 三层空间图标与启动图标（WP1 临时品牌壳）

以下 7 个文件复制自 stereo-viewer 的 PXRC-Package-R1001 图标管线产物，
**MIT License, Copyright (c) 2026 Boulea7**。截至 WP10，应用内 R1001 三层
图标与启动器仍使用该脚手架品牌壳（`tools/spatial-lint` 的 SP-PXRC-R1001
检查对六张 PNG 保持通过）；WP10 已用原创品牌源产出商店图标
`store/icon-1024.jpg`（见 §5，生成器 `tools/make_icon.py`），但**应用内
R1001 图层的重渲染替换属于 Day9/B1 真机轮任务**，替换后再更新本表哈希。

| 新路径 | 尺寸 | 大小（字节） | SHA-256 |
| --- | --- | ---: | --- |
| `app/src/main/res/drawable-nodpi/icon_3d_layer_0.png` | 1024×1024 RGBA（内切圆 alpha=255 基底） | 108,813 | `6cc55938dbbc3653cdd25c50b35a97471aefaf0e0e89a3d7e767f5714f0446d3` |
| `app/src/main/res/drawable-nodpi/icon_3d_layer_1.png` | 1024×1024 RGBA | 37,404 | `010b85809b2728528fe78cf224b05c1183d22bb5a7e580cb79455b288e924a95` |
| `app/src/main/res/drawable-nodpi/icon_3d_layer_2.png` | 1024×1024 RGBA | 33,738 | `a728314cc921fac3f08199b7f44d3a0baff02fc28c97df3ac2197e2b5ab6e45c` |
| `app/src/main/res/drawable-nodpi/icon_3d_sdf_0.png` | 1024×1024 RGB（SDF 掩码） | 25,160 | `451f9416dd84e1b794549d052a63c4ba293cefff0b3fbfd91ca699ecf5ae9e9d` |
| `app/src/main/res/drawable-nodpi/icon_3d_sdf_1.png` | 1024×1024 RGB | 33,870 | `6634857c56cc015a3e2e14ebb00b698b75b546ff428f2ffe4a2c7501afa5cbad` |
| `app/src/main/res/drawable-nodpi/icon_3d_sdf_2.png` | 1024×1024 RGB | 27,319 | `7600f80729db88ae60cc6a78eb73b7c8cf7ecd1a1f9a522ee8b859ea68c6eaf7` |
| `app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.webp` | WebP（启动器扁平图标） | 53,478 | `b6cef75e87dcf765967e0326f13e69c99b79b181d22c38c4063fe4c9438e48d0` |

数组顺序（`app/src/main/res/values/drawables_3d.xml`）：`icon_3d_list` 与
`icon_sdf_list` 均为 `[layer_2, layer_1, layer_0]`，与 Manifest 的
`icon.3d.list` / `icon.sdf.list` meta 对应；`tools/spatial-lint --strict`
的 SP-PXRC-R1001 检查对六张 PNG 全部通过。

## 3. 模型许可文本（`app/src/main/assets/model-licenses/`，随 APK）

| 文件 | 来源 | SHA-256 | 许可 |
| --- | --- | --- | --- |
| `ATTRIBUTION.txt` | stereo-viewer `app/src/main/assets/model-licenses/ATTRIBUTION.txt` | `50bdf753c30b0b542d3611ee14a2662de6349335f8417c2721dd24de747cb8bf` | 归属汇总（MIT/Apache-2.0 声明） |
| `MiDaS-MIT.txt` | 同上 | `99ec0b9f9bcc9234b649787b8f03b07dbece95764b7879e1e72fb76cb0f96876` | MIT, Copyright (c) 2019 Intel ISL |
| `EfficientNet-Apache-2.0.txt` | 同上 | `d7c9068d896188264b60827b8cd1e25fdb9f5b5cad0b1589e90b96c87729c404` | Apache License 2.0 |
| `LiteRT-NOTICES.txt` | 同上（LiteRT Maven 构件声明复现） | `71c6915d04265772a0339bed47276942c678b45cc01534210ebe6984fd1aec65` | Apache License 2.0 / 第三方声明 |

模型权重 `midas_small_256_fp16.tflite` 本身**不入库**（33,507,904 B，
SHA-256 `bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`，
litert-community 转换 MIT / MiDaS MIT / EfficientNet Apache-2.0）；
由 `tools/prepare_model.py` 固定修订 `60029dd423757afaed8f7a38fb4042b105ca1f6e`
拉取并校验，staging 到 `app/build/generated/depth-assets/`（gitignored）。

## 4. 工具

| 路径 | 来源 | 许可 |
| --- | --- | --- |
| `tools/spatial-lint/`（整目录） | `pico-space-pro-kit-claude/tools/spatial-lint`（commit 工作树 2026-12-04） | MIT, Copyright (c) 2026 Boulea7 |
| `tools/prepare_model.py` / `tools/check_model.py` | stereo-viewer `scripts/` | MIT（OPENSTEREO-VENDOR 头） |
| `tools/render_motion.py` / `tools/render_sync_sample.py` | stereo-viewer `art/` | MIT（原创样片生成器） |
| `tools/make_icon.py` / `tools/make_store_assets.py` / `tools/make_eye_mark.py` | OpenStereo WP10 本仓原创 | MIT（仓根 LICENSE）；仅开发期依赖 Pillow，不进 APK |
| `scripts/check-ip-gate.sh` / `scripts/zero-leak-audit.sh` / `scripts/verify-licenses.sh` | OpenStereo WP10 本仓原创 | MIT |
| `tools/test_gate_scripts.py` | OpenStereo WP10 本仓原创（三门禁临时夹具自测，仅标准库） | MIT |
| `tools/license-ledger.tsv` | OpenStereo WP10 依赖许可证台账数据 | 项目 MIT |
| `tools/vibelab_check.py` / `tools/vibelab_rules.json` | 自个人项目 `vibelab-starter/tools/` 原样复制（2026-12-04，源仓根 LICENSE 为 MIT, Copyright (c) 2026 Boulea7）；检查器仅用 Python 标准库 | MIT |
| `tools/fonts/NotoSansSC-OFL.txt` | Google Noto Sans SC 字体的 SIL Open Font License 1.1 文本 | OFL-1.1（字体本体 Noto Sans SC 为 OFL；17.7 MB 可变 TTF 仅本机可选、被 `.gitignore` 忽略，不入库） |

## 5. 商店与品牌物料（WP10 已产出，原创）

以下成品均由本仓原创 Python 管线生成：图形部分为原创矢量/像素绘制
（白玻璃底、冷青 `#4CC9F0` / 暖琥珀 `#FFB454` 双眼 SBS 品牌符号、
L/R 眼序标记、玻璃卡片与 glyph），详情图中的界面帧来自
`store/screens/real-*.png`——即本项目 MIT 代码经 Roborazzi/Robolectric
在 JVM 上渲染的真实 Compose 树（由 `:app:recordStoreScreens` 产出，
共 20 张，已随仓提交）。**不含任何第三方 IP 素材、外部图片或字体二进制**
（合成时使用 macOS 系统字体或可选的 OFL Noto Sans SC）。

| 文件 | 尺寸 / 格式 | 字节 | SHA-256（前 16 位） | 生成器 / 用途 |
| --- | --- | ---: | --- | --- |
| `store/icon-1024.jpg` | 1024×1024 JPEG | 122,769 | `656de2f835ddcc91` | `tools/make_icon.py`；`vibelab.yaml` 的 `app.icon` |
| `store/poster-2560x1440.jpg` | 2560×1440 JPEG | 321,713 | `04599cb96da201eb` | `tools/make_store_assets.py`；`app.landscape` 宽海报 |
| `store/square-poster-1024.jpg` | 1024×1024 JPEG | 101,296 | `3771a7d2016421a8` | 同上 `--only square`；赛事方方海报（嵌入 icon） |
| `store/detail-1.jpg` | 2560×1440 JPEG | 378,269 | `a3896f174a96e18d` | ① 选片·估深·SBS 分眼 |
| `store/detail-2.jpg` | 2560×1440 JPEG | 298,536 | `ef6dac5a4f7db7da` | ② 强度·预设·对比·换眼 |
| `store/detail-3.jpg` | 2560×1440 JPEG | 371,471 | `5dcc13ab422cc832` | ③ 播放条·进度·原声·键盘 |
| `store/detail-4.jpg` | 2560×1440 JPEG | 342,629 | `f61f019cdb256aed` | ④ 主库窗 + 放映窗双窗 |
| `store/detail-5.jpg` | 2560×1440 JPEG | 311,396 | `1cc05ac8fba6f6d2` | ⑤ 调整·设置·无障碍 |
| `store/detail-6.jpg` | 2560×1440 JPEG | 343,113 | `69460221c85bf190` | ⑥ 中英双语·全量键表 |
| `store/detail-7.jpg` | 2560×1440 JPEG | 340,276 | `a1d3c32593168f84` | ⑦ MIT 开源·本地隐私 |
| `store/eye-mark-L.png` | 1024×1024 PNG | 5,641 | `9b8a85ed5c2466ec` | `tools/make_eye_mark.py`；Day9 左眼序标记 |
| `store/eye-mark-R.png` | 1024×1024 PNG | 11,434 | `10e200ea277df2ba` | 同上；右眼序标记 |
| `store/eye-mark-sbs.png` | 2048×1024 PNG | 16,530 | `3c8c6c16e853b9f8` | 同上；L/R 并排 SBS 标记片 |

完整 SHA-256 可用 `shasum -a 256 store/<file>` 复核；物料映射与再生成步骤见
[store/README.md](store/README.md)，规格由 `tools/vibelab_check.py` 校验
（精确尺寸、格式、≤5 MiB；icon ≤4 MiB）。文案字典
`CAPTIONS` 与 `OpenStrings.kt` 口径一致，并经 `scripts/check-ip-gate.sh`
扫描，无对标产品名或第三方影视 / 游戏 IP 词。

**仍待产出（作者侧 / Day9-B1）**：`store/openstereo-demo.mp4`
（<3 分钟真实实录，SPEC §10.3）与应用内 R1001 原创品牌图层重渲染；
这两项不阻塞 v0.1 提交，完成后在本表追加哈希行。


## 离线 AI 模型与商店详情图

ZipDepth Base 的原始检查点来自 Fabio Tosi 发布的 MIT 仓库。OpenStereo 独立导出 LiteRT 图，原始及导出权重的校验值均随应用登记。[模型清单](app/src/main/assets/model-manifest.json) · [上游许可](app/src/main/assets/model-licenses/ZipDepth-MIT.txt)

AI 详情图复用本项目的真实 Compose 面板。样片继续使用上表的美国国家公园管理局公有领域照片 *Dead Mesquite*。新详情图的字体来自本地素材目录的 Noto Sans SC，SIL Open Font License 1.1。商店图片仅包含字形栅格。[字体许可](tools/fonts/NotoSansSC-OFL.txt)
