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
**MIT License, Copyright (c) 2026 Boulea7**，仅作 WP1 脚手架品牌壳；
WP9（真机第一轮）将用 OpenStereo 原创品牌源（双眼半幅 + 深度层，冷青/暖琥珀）
经 `tools/make_icon.py` 同类管线重渲染替换，替换后更新本台账。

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

## 5. 待补物料（后续工作包，当前不存在）

`store/icon-1024.jpg`、`store/poster-2560x1440.jpg`、`store/square-poster-1024.jpg`、
`store/detail-*.jpg`、`store/openstereo-demo.mp4` 等商店物料在 WP10 / B1
由真实 Compose 截图与原创品牌管线产出后登记到本表；WP1 的 `vibelab.yaml`
不引用尚不存在的物料路径。
