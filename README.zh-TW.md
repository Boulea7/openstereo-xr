# OpenStereo 立體相片與影片播放器

[简体中文](README.md) · 繁體中文 · [English](README.en.md) · [日本語](README.ja.md) · [Русский](README.ru.md)

OpenStereo 可在 PICO Space Pro 上將一般 2D 相片與影片轉成立體畫面，並保留影片原音。所有運算都在頭戴裝置上完成，免費且可離線使用。介面支援簡體中文和英文。

**0.1.0** · PICO OS 6 / Android 16 · arm64-v8a · PICO Spatial SDK 6.3.4 · `io.github.boulea7.openstereo`

## 先試試內建範例

1. 在媒體庫選「荒漠枯树」體驗立體相片，或播放「声画同步」檢查影音同步。點「打开文件」可選 JPEG、PNG（含透明背景）、H.264 MP4 或 VP9 WebM，也能從其他應用程式開啟或分享檔案。
2. 在「调整」面板試試舒適（30%）、標準（預設 45%）和強（80%）三種設定。點「对比原图」查看差異。強度設為 0% 時，左右眼畫面應與原圖相同。
3. 開啟「左右对照」可在平面上並排查看兩眼畫面。若遠近顛倒，可試試「交换双眼」。檢查後關閉對照，恢復分眼顯示。

![播放視窗與調整面板](store/screens/real-w2-adjust-zh.png)

截圖由 JVM 繪製，畫面中的幀率與耗時為測試資料，裝置效能仍待實測。

## 選擇深度來源

| 模式 | 使用方式 |
| --- | --- |
| QUICK | 無須模型即可估算相對深度，適合先確認能否正常播放。 |
| MODEL | 透過 LiteRT 執行 MiDaS v2.1 Small FP16。面板會顯示運算後端與延遲，推論失敗時可退回 QUICK。 |
| MAP | 選取已與原圖對齊的灰階深度圖，長寬比誤差須在 2% 以內。 |

CPU 依相對深度重新投影像素，處理遮擋並填補空隙。視差上限為單眼畫面寬度的 2%。播放器將兩張影像各縮至半寬後左右並排（SBS），透過 `StereoImage(SideBySide)` 分送至雙眼。

**請使用一般 2D 來源。** 現成的左右或上下立體影片會被重複轉換。0.1 版尚未支援全景、360°、NAS、線上串流、字幕或 OpenXR 原生圖層。

## 操作與隱私

可用視線搭配捏合手勢、控制器射線搭配扳機，或用 Tab 選取後按 Enter 或空白鍵。拖曳進度條後放開即可跳轉。空白鍵可播放或暫停，M 靜音，Esc 關閉面板。左右方向鍵每次跳轉 5 秒，按住 Shift 則為 15 秒。焦點在強度滑桿時，每次改變 1 個百分點，按住 Shift 則為 5 個百分點。設定中可開啟高對比或減少動態效果。

應用程式無須網路或整體儲存空間權限，只透過系統檔案選擇器或內容 URI 讀取媒體。授權失效時請重新選取檔案。播放位置與偏好設定存於應用程式的私人空間，已停用備份。詳見[隱私權政策](PRIVACY.md)。

## 建置與安裝

將 `JAVA_HOME` 指向 JDK 21，`ANDROID_HOME` 指向已安裝 API 35 與 Build Tools 35.0.0 的 Android SDK。使用 Python 3.12 和專案隨附的 Gradle 8.13。首次建置會下載相依套件與指定版本的 MiDaS 權重，並核對模型大小與 SHA-256。Gradle 的 `--offline` 無法阻止 Python 下載模型。離線建置前請先快取 Gradle 和相依套件，再用本機檔案準備模型。

```sh
python3 -I tools/prepare_model.py --source /path/to/midas_small_256_fp16.tflite
```

連接 Space Pro 並授權偵錯後，建置兩種 APK 並安裝偵錯版。發行版尚未簽署。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JVM 測試涵蓋 Compose 截圖與 45 分鐘模擬播放，報告位於 `app/build/test-results/testDebugUnitTest/`。連接裝置後可執行 `./gradlew :app:connectedDebugAndroidTest`。眼序、雙眼融合、三種輸入方式、模型延遲與 30 分鐘連續播放仍待[實機驗證](docs/SOAK_CHECKLIST.md)。

[貢獻指南](CONTRIBUTING.md) · [發行檢查](docs/RELEASE_CHECKLIST.md) · [技術規格](docs/SPEC.md) · [展示流程](docs/ROADSHOW.md) · [商店素材](store/README.md)

程式碼與原創素材採用 [MIT 授權](LICENSE) © 2026 Boulea7。PICO Spatial SDK 另有專有授權條款。詳見[第三方聲明](THIRD_PARTY_NOTICES.md)、[素材來源](ASSET_CREDITS.md)與[引入核心的來源紀錄](docs/VENDOR_LEDGER.md)。
