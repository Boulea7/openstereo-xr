# Vendoring Ledger — OpenStereo WP2 内核快照

本台账记录 OpenStereo 从自有 MIT 示例 `pico-space-pro-kit/examples/stereo-viewer`
（本机检出 `~/Developer/Personal/pico-space-pro-kit`，公开仓
`https://github.com/Boulea7/pico-space-pro-kit`）冻结复制的内核文件。

- **源 commit（锁定）**：`9e9a46cba8776debb04727265efb6d02314850a3`
  （任务规划时记录的 kit HEAD；实现时 `git -C ~/Developer/Personal/pico-space-pro-kit rev-parse HEAD`
  复核一致）。
- **许可**：MIT, Copyright (c) 2026 Boulea7（源仓根 `LICENSE`）。
- **变换规则**：仅 ① 加 `OPENSTEREO-VENDOR` 文件头（含源 commit）；
  ② `package dev.spacepro.stereoviewer` → `package io.github.boulea7.openstereo.<子包>`；
  ③ 分包后补必要 import。**逻辑零改动**；迁移测试方法名与断言不变。
- 哈希算法：`shasum -a 256`。「源 SHA」为锁定 commit 中文件的哈希；
  「新 SHA」为本仓提交文件（含文件头 / 包名 / import 变换）的哈希。
- 复核命令：`shasum -a 256 <file>`；源文件可在上述 commit 用
  `git -C ~/Developer/Personal/pico-space-pro-kit show 9e9a46c:examples/stereo-viewer/<源路径> | shasum -a 256` 复核。

## 1. Kotlin 内核（10 个文件）

| 新路径（本仓） | 源路径（examples/stereo-viewer/ 下） | 源 SHA-256 | 新 SHA-256 | 逻辑改动 |
| --- | --- | --- | --- | --- |
| `app/src/main/kotlin/io/github/boulea7/openstereo/stereo/StereoConverter.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/StereoConverter.kt` | `c8f3ee0ce88406dbe86c8c24469fc7aa39fd71c8d72c3bd0e1f55c4203269a95` | `77fba5200e87e104873eb1c5493427656dadcc9e4a81704ee4a1b638ad2bcf90` | 无（仅头 + package） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/stereo/StereoSurface.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/StereoSurface.kt` | `e3f457d061218bea648336304dadf3636971c82c520e9c998913eab2173593d1` | `3f8d288c51d112d4eb1cc4991e10464aa33d2736a7a755db8c385230432c9737` | 无（锁定源已含 width 偶数 / `isRecycled` 守卫） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/depth/MonocularDepth.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/MonocularDepth.kt` | `3a76d5e50bc4b248dd07df1454a6a1a51716753acf15c775a286d97fc6756f7c` | `a5ce75a72dca935de41d0232ccaa48470da7258f48fb350aabfee5149b2116d2` | 无（仅头 + package） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/depth/FrameDepth.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/FrameDepth.kt` | `ff2fc6efa13ae8f1a18c64cf6cdf8febf1287a73f434310461ce8599b341ad8b` | `15500afbd3695d2307443dd591d7c776ba110e06dc99d418b505a7f0001bfd08` | 无（仅头 + package；同包引用 MonocularDepth） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/media/PlaybackSize.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/PlaybackSize.kt` | `105d1c22d31de2e8aadcc8da6e80095fb9e43f3c27c3f423cadf2c34bc9da503` | `836997737a9b400e42d491905086f6ec6392ec87d7ad10d1a66de5cfafbed71a` | 无（仅头 + package） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/media/MediaInput.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/MediaInput.kt` | `bb279841bba545c080134e72e0ae094e80d1fb680af29ee23fcc5de9cd979253` | `f0b96f2d0859d02cebcc3ca65793b7405a87a6f64bf48c41a68480f1df969e75` | 无（仅头 + package） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/media/StreamingVideo.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/StreamingVideo.kt` | `3daf3c6538ea2e3e6c8d88e8f71879854dfde5f60b54cd989df8910ecdd2c749` | `d7b829fc84de98d614e60dc40b703da699e434009412c410073e2b7c4b7a808e` | 无（仅头 + package；同包引用 FrameSize） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/audio/MovieAudio.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/MovieAudio.kt` | `df73be5f634ee9c459f6e015849e761d107d09454ca727984ff95a3a609fae98` | `81f2b016af183a3224375ad4f5a1121506e40d633a6930d9bf8096118c65f306` | 无逻辑改动；仅头 + package + 补 2 条跨包 import（`media.containsAudioTrack`、`media.supportsAudioTrack`） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/data/ResumeStore.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/ResumeStore.kt` | `2a106ef72b98c2920f9127723c9cbe36af8b6af33a3595504c3de5a056b94794` | `937edd5bdad5caca2162c717f28d0699d103c234f58278bd040ccab1b2cda457` | 无逻辑改动；仅头 + package + 补 1 条 import（`depth.DepthMode`） |
| `app/src/main/kotlin/io/github/boulea7/openstereo/platform/OpenMediaLaunch.kt` | `app/src/main/kotlin/dev/spacepro/stereoviewer/ViewerLaunch.kt` | `e98e84da9a8fea9771d23d824cf8fc35ebb59f269d53208deff8b40d4ee19596` | `5cb87fe09115a6e892be55dbf58455ad60e6a7351455edfcf47ff1543997a716` | 无（文件改名 ViewerLaunch→OpenMediaLaunch；仅头 + package；全部函数与 MediaLaunch 原样） |

**新增配套文件（非复制）**：`app/src/main/kotlin/io/github/boulea7/openstereo/depth/DepthMode.kt`
定义 `enum class DepthMode { QUICK, MODEL, MAP }`，逐字取自未复制的
`ViewerController.kt:18`，供冻结的 `ResumeStore` 编译与 WP3 控制器使用。

## 2. JVM 测试迁移（5 个类，24 个 @Test，方法名/断言不变）

| 新路径（本仓） | 源路径 | 源 SHA-256 | 新 SHA-256 | 用例数 |
| --- | --- | --- | --- | ---: |
| `app/src/test/kotlin/io/github/boulea7/openstereo/stereo/StereoConverterTest.kt` | `app/src/test/kotlin/dev/spacepro/stereoviewer/StereoConverterTest.kt` | `72fe7120aafd74f37380ada7eb0cb412a9e43ad8aae939af2631a4352a41d539` | `c778fbc3845a09d20d6979031dc60a116e51501bff782a9ae07aa3c6120c39f6` | 6 |
| `app/src/test/kotlin/io/github/boulea7/openstereo/media/PlaybackSizeTest.kt` | `app/src/test/kotlin/dev/spacepro/stereoviewer/PlaybackSizeTest.kt` | `104da430afe802367c338d8715e22cfd4d415ddd4b2453971eb8e2bf8905e63b` | `b9aff79e1d09484a302af8031bcf3756c2eab8cae020ea6dc66df237d571d51d` | 7 |
| `app/src/test/kotlin/io/github/boulea7/openstereo/depth/MonocularDepthTest.kt` | `app/src/test/kotlin/dev/spacepro/stereoviewer/MonocularDepthTest.kt` | `ce2318b62dc3403c5ad8899949e55d5f9e5a53f93fe3e0085b090d7f98180546` | `78d01c345c3c70d65a5adcf2721876e11873d1f2183e3408aa6c0c3110f7c09f` | 3 |
| `app/src/test/kotlin/io/github/boulea7/openstereo/media/MediaInputTest.kt` | `app/src/test/kotlin/dev/spacepro/stereoviewer/MediaInputTest.kt` | `fe4bae47c8865695c8eea80327deac4f80f7aa602f495db0fb56f71501522d0a` | `7d370c090fbd09b4023d78edac6219119915e3f6758afe50381724408de9e781` | 3 |
| `app/src/test/kotlin/io/github/boulea7/openstereo/platform/OpenMediaLaunchTest.kt` | `app/src/test/kotlin/dev/spacepro/stereoviewer/ViewerLaunchTest.kt` | `810abbcb5f2335e45631361e294e75882e46de2326f02e1643b5ecb74e3c0415` | `7d72b93b65d09d2761ad9a5dcc2bcd1543c88db322ad0012676ad497bbbaa14f` | 5 |

测试变换：package 重定位 + 迁移头；`ViewerLaunchTest` 类名改为
`OpenMediaLaunchTest`（文件名同步），5 个测试方法名与全部断言原样保留。
新增 `app/src/test/kotlin/io/github/boulea7/openstereo/VendorHeaderTest.kt`
（4 例）锁定本台账的文件头 / 旧包名清理 / NOTICES 登记契约；
WP1 的 `OpenScaffoldTest`（4 例）保持不变。

## 3. Python 脚本（4 个）

| 新路径 | 源路径 | 源 SHA-256 | 新 SHA-256 | 逻辑改动 |
| --- | --- | --- | --- | --- |
| `tools/prepare_model.py` | `scripts/prepare_model.py` | `305fd608a62869f2a310599f6f311442ede74e1d379e90c688cafd5c96a28388` | `aa6957adcd02d649bc0ad0b8ae916e43cd9d5446711104ec0a0902628ca37a73` | 无（shebang 后加 vendor 头；SIZE=33507904 / SHA / REVISION / URL / `--source` / `--out-dir` / 原子替换不变；`DEFAULT_DIR` 经 `parents[1]` 仍解析为仓根 `app/build/generated/depth-assets`） |
| `tools/check_model.py` | `scripts/check_model.py` | `ee1864bf5b44b8eb8473f110550cf53ae1784a8c080e72d14f4701160e407654` | `d3cb8048d2e832057fb0a816b716c9b6bb8551aa6c93d95509a7b1cb7292ae6d` | 无（仅加 vendor 头） |
| `tools/render_motion.py` | `art/render_motion.py` | `d50f350e852268d971aa2f5476a0c273b6949e6e1645764c3c9bbd9fca68cae8` | `1163f9150d8fa9c72e69824a38fc0b4203a08848583c62e3ded169ecd4739ac3` | 无（仅加 vendor 头；样片再生成器） |
| `tools/render_sync_sample.py` | `art/render_sync_sample.py` | `90a37b177b72d544c2b8cc39462bb3662f4ca7dc0b8d7278fe048045a2ef0eb0` | `45124a01f7a4206b15337da8c36ca15ad0498a5975bea621483207b0fdf1bc2c` | 无（仅加 vendor 头；样片再生成器） |

## 4. 资产（字节级复制，哈希见 ASSET_CREDITS.md）

- `app/src/main/assets/model-licenses/` 四文本（ATTRIBUTION / MiDaS-MIT /
  EfficientNet-Apache-2.0 / LiteRT-NOTICES）：逐字节复制，源/新哈希一致，
  见 [ASSET_CREDITS.md](../ASSET_CREDITS.md) §3。
- `app/src/main/res/raw/` 三素材（sample_photo.webp 41,556 B、
  sample_motion.webm 80,641 B、sample_sync.mp4 94,559 B）：逐字节复制，
  哈希见 ASSET_CREDITS §1；已由 `unzip -l` 确认进入 Debug APK。
- R1001 图标七文件为 WP1 复制的临时品牌壳，台账见 ASSET_CREDITS §2。

## 5. 验证记录（WP2）

- `python3 -I tools/prepare_model.py --source ~/Developer/Personal/pico-space-pro-kit/examples/stereo-viewer/app/build/generated/depth-assets/midas_small_256_fp16.tflite`
  输出 `MiDaS asset verified  midas_small_256_fp16.tflite  bec9bce7…890ca`，
  退出 0；staging 文件 SHA-256 与固定值一致（位于 gitignored 的
  `app/build/generated/`，不入库）。
- `./gradlew --offline testDebugUnitTest assembleDebug`（JDK 21 Temurin +
  Android SDK 35）BUILD SUCCESSFUL；测试合计 32 例 0 失败
  （迁移 24 + VendorHeader 4 + OpenScaffold 4）。
- `node tools/spatial-lint/cli.mjs --strict .` 退出 0（0 error / 0 warning）。
- `grep -R dev.spacepro.stereoviewer app/src` 无命中（VendorHeaderTest 中的
  旧包名字面量以字符串拼接构造，避免门禁误报，守卫逻辑不变）。
- 未复制 `ViewerController.kt` / `ViewerScreen.kt` / `ViewerActivity.kt`；
  未迁移 androidTest（WP4）；未接 Gradle 模型任务（WP7）。


## 离线 AI 后续适配

上表哈希记录最初引入时的快照。此后 `StereoConverter.kt` 添加独立零视差平面，`StereoSurface.kt` 校正半宽或半高片源的显示比例，`MonocularDepth.kt` 按打包清单校验模型、输入和输出，并按设备选择可用后端。`tools/prepare_model.py` 在离线构建中只读取预先暂存的权重。原始版权声明与来源修订保留。ZipDepth 的官方检查点和独立导出文件分别固定 SHA-256。[模型清单](../app/src/main/assets/model-manifest.json)
