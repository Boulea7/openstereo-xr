# OpenStereo Release Checklist / 发布包校验记录

- 应用：OpenStereo 开源 2D 转立体（`io.github.boulea7.openstereo`）
- 版本：`0.1.0`（versionCode 1）
- 记录日期：2026-12-04
- 构建基线：JDK 21（Temurin）、Gradle 8.13（wrapper）、AGP 8.13.2、
  Kotlin 2.1.20、compileSdk/targetSdk/minSdk = 35、PICO Spatial BOM 6.3.4、
  LiteRT 1.4.2、仅 `arm64-v8a`
- 产物路径（本机，gitignored，**不提交 APK**）：
  `app/build/outputs/apk/release/app-release-unsigned.apk`

> 本文件记录 WP10 发布工程的本机校验证据。Release 产物为**未签名 APK**；
> 商店签名、上传与真机验收由作者在发布流程执行（见 §8）。PRIVACY.md 已定稿。
> Agent 未运行 adb、未 push、未添加任何 remote/tag。

## 1. 构建命令与结果

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --offline testDebugUnitTest assembleDebug assembleRelease --stacktrace
```

结果：**BUILD SUCCESSFUL**（2026-12-04 20:24 本地；95 tasks，
51 executed / 44 up-to-date）。`preBuild` 依赖的 `prepareDepthModel`
对已 staged 且校验通过的模型为快速 no-op；`lintVitalRelease` 通过
（无 fatal lint）。

## 2. APK 身份与体积

| 项 | 值 |
| --- | --- |
| 路径 | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| 大小 | 66,170,146 字节（63.11 MiB） |
| SHA-256 | `42eb5b51eca1a5fdafc4768bdfbe83525dbbfb3c9e765d17fb96c2414a3c5a0c` |
| 包名 / 版本 | `io.github.boulea7.openstereo` / `0.1.0`（versionCode 1） |
| min/target SDK | 35 / 35（aapt badging：`sdkVersion:'35' targetSdkVersion:'35'`） |
| 原生 ABI | `native-code: 'arm64-v8a'`（APK 内仅 `lib/arm64-v8a/`） |
| 任务体积门禁 | ≤ 80 MiB：**PASS**（63.11 MiB） |
| vibelab_check 体积线 | 硬上限 100 MiB PASS；50 MiB 警告线 WARN（模型 32 MiB 未压缩 + LiteRT/PICO 原生库所致，发布签名/商店分包阶段可再评估） |

复核：

```sh
shasum -a 256 app/build/outputs/apk/release/app-release-unsigned.apk
stat -f '%z' app/build/outputs/apk/release/app-release-unsigned.apk
```

## 3. zipalign 与 16 KB ELF 对齐

使用 `$ANDROID_HOME/build-tools/35.0.0/zipalign`：

```sh
zipalign -c -P 16 -v 4 app/build/outputs/apk/release/app-release-unsigned.apk
# 末尾：Verification succesful；退出码 0
```

APK 内 3 个原生库均为 ELF64，全部 `PT_LOAD` 段 `p_align = 0x4000`（16 KiB）：

| 原生库 | PT_LOAD p_align（最小值） |
| --- | --- |
| `lib/arm64-v8a/libandroidx.graphics.path.so` | `0x4000` |
| `lib/arm64-v8a/libtensorflowlite_gpu_jni.so` | `0x4000` |
| `lib/arm64-v8a/libtensorflowlite_jni.so` | `0x4000` |

`tools/vibelab_check.py --apk ...` 的 `apk_zipalign` 与
`apk_native_alignment` 两项均 **PASS**（其内置纯 Python ELF 解析结论一致）。

## 4. ABI 过滤

- `app/build.gradle.kts`：`ndk { abiFilters.add("arm64-v8a") }`；
  `packaging.jniLibs.useLegacyPackaging = false`（原生库不压缩、页对齐）。
- `unzip -l` 显示唯一 ABI 目录为 `lib/arm64-v8a/`；aapt badging
  `native-code: 'arm64-v8a'`；vibelab_check `abi` 检查 PASS。

## 5. Manifest 权限（无 INTERNET）

源清单 `app/src/main/AndroidManifest.xml` 声明 **0 个 `<uses-permission>`**，
无 `android.permission.INTERNET`；仅有可选
`<uses-feature android:name="android.hardware.vr.headtracking" android:required="false"/>`
与 `<uses-native-library android:name="libOpenCL.so" android:required="false"/>`。

合并后的 Release 清单
（`app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`）
中：

- **没有** `android.permission.INTERNET`，也没有存储 / 位置 / 麦克风 / 相机 /
  眼动 / 手部追踪等任何危险或运行时权限；
- 唯一的 `<uses-permission>` 是
  `io.github.boulea7.openstereo.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`，
  并伴随同名 `<permission android:protectionLevel="signature"/>`——这是
  AGP/AndroidX 为动态接收器自动生成的**本包专属签名级权限**，仅本应用签名可
  持有、无需用户授予、不提供网络或数据访问。`aapt dump permissions` 输出与
  此一致。

结论：**merged Manifest no INTERNET：PASS**。隐私口径见 [PRIVACY.md](../PRIVACY.md)
第 1–2 节（已补充该自动权限说明）。

## 6. 模型条目长度与哈希

APK 内模型条目：

```
33507904  assets/midas_small_256_fp16.tflite
```

从 APK 抽取并计算 SHA-256：

```sh
unzip -p app/build/outputs/apk/release/app-release-unsigned.apk \
  assets/midas_small_256_fp16.tflite | shasum -a 256
# bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca
```

与 `tools/prepare_model.py` 固定的长度（33,507,904）和 SHA-256
`bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`
完全一致；模型以 `noCompress tflite` 原样打包。

## 7. 测试与门禁证据（2026-12-04）

- `testDebugUnitTest` 结果 XML（32 个测试类）合计：
  **tests=199，failures=0，errors=0**（含
  `OpenSoakSimulationTest` 45 分钟种子 soak 与 8 个 Roborazzi 截图测试类）。
- `node tools/spatial-lint/cli.mjs --strict --ignore tools/spatial-lint/test .`：
  0 error / 0 warning（WP8 起保持）。
- `bash scripts/check-ip-gate.sh`：**PASS**，扫描 140 个文本文件，
  24 个字面红线词 + 2 个边界词均未命中
  （vendored `tools/vibelab_rules.json` 的上游标签枚举按脚本注释例外排除）。
- `bash scripts/zero-leak-audit.sh`：**PASS**，审计 155 个文本文件，
  无 `/Users/<name>` 绝对路径 / 局域网或 Tailscale IP / 密钥特征 / 真实邮箱。
- `bash scripts/verify-licenses.sh`：**PASS**，
  `source=app/build/deps/debugRuntimeClasspath.txt`，
  runtime coordinates=119，ledger rows=15；运行时无
  GPL/AGPL/LGPL/CDDL/EPL，JUnit EPL-1.0 仅测试作用域，PICO SDK 专有 EULA 已登记。
- `python3 -I tools/test_gate_scripts.py`：**Ran 12 tests … OK**。
- `python3 -I tools/vibelab_check.py . --apk app/build/outputs/apk/release/app-release-unsigned.apk`：
  **PASS 26 · WARN 2 · FAIL 0**，结论 PASS。两条 WARN 为：
  1. 根目录 `local.properties` 为本机 SDK 路径但未被 git 跟踪且 `.gitignore` 已忽略（设计如此）；
  2. APK 63.11 MiB 超过检查器 50 MiB 建议警告线（硬上限 100 MiB；本任务门禁 80 MiB 通过）。
- 权威 starter 检查器
  `python3 -I ~/Developer/Personal/vibelab-starter/tools/vibelab_check.py .`
  同样 **FAIL 0**（PASS 26 · WARN 2；该 starter 为只读参考，不在本仓内）。

## 8. 作者侧发布前剩余动作（Agent 不代执行）

1. [PRIVACY.md](../PRIVACY.md) 已为中英双语定稿：发行主体 Boulea7、联系渠道
   GitHub Issues 与 `145515129+Boulea7@users.noreply.github.com`、政策 URL
   `https://github.com/Boulea7/openstereo-xr/blob/main/PRIVACY.md`；
   提交商店隐私问卷 / Vibe Lab 表单时照抄同一口径即可。若作者改用专用邮箱或
   自建政策页，需同步修改 PRIVACY.md 与 `vibelab.yaml` 并重跑
   `scripts/zero-leak-audit.sh`。
2. 用发布 keystore 对 `app-release-unsigned.apk` 签名（或走 Vibe Lab / 云构建
   签名流程）；签名后再次 `zipalign -c -P 16` 与安装验证。
3. 在 PICO Space Pro 按 [SOAK_CHECKLIST.md](SOAK_CHECKLIST.md) 完成真机
   30 分钟六轮 soak、眼融合 / 眼序标记片、MiDaS 时延与 PSS/句柄/温控采集，
   回填报告与 `docs/soak-openstereo-<date>.json`。
4. 商店提交：`vibelab.yaml` 物料（icon / landscape / detail-1..7）已就绪且
   规格全 PASS；按当期 Vibe Lab / Space Program 表单提交，必要时补
   <3 分钟演示视频。包内 R1001 三层图标已由 `tools/make_app_icons.py` 按
   几何契约原创重绘并 `--check` PASS（2026-12-04）；若 PICO 提交工具链
   要求官方 SDF 导出，用该脚本产出的层图在 PICO 图标工具中再生成 SDF。
5. 推送与开 PR / 发布由作者明确授权后执行；本工作流未执行任何 git push、
   未添加 remote 或 tag、未运行 adb。

## 9. 一键复现本记录

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --offline testDebugUnitTest assembleDebug assembleRelease
APK=app/build/outputs/apk/release/app-release-unsigned.apk
shasum -a 256 "$APK"
"$ANDROID_HOME/build-tools/35.0.0/zipalign" -c -P 16 -v 4 "$APK" | tail -2
$ANDROID_HOME/build-tools/35.0.0/aapt dump badging "$APK" | grep -E '^package|native-code'
unzip -p "$APK" assets/midas_small_256_fp16.tflite | shasum -a 256
python3 -I tools/vibelab_check.py . --apk "$APK"
bash scripts/check-ip-gate.sh && bash scripts/zero-leak-audit.sh && bash scripts/verify-licenses.sh
python3 -I tools/test_gate_scripts.py
```
