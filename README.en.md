# OpenStereo for PICO Space Pro

[简体中文](README.md) · [繁體中文](README.zh-TW.md) · English · [日本語](README.ja.md) · [Русский](README.ru.md)

Turn ordinary 2D photos and videos into stereo on the headset, with the original video soundtrack. OpenStereo is free, runs offline and has English and Simplified Chinese controls.

**0.1.0** · PICO OS 6 / Android 16 · arm64-v8a · PICO Spatial SDK 6.3.4 · `io.github.boulea7.openstereo`

## Try a built-in sample

1. Pick **Dead mesquite** in the library for a still image or **Sound & motion** to check audio sync. **Open file** accepts JPEG, PNG (including transparency), H.264 MP4 and VP9 WebM. You can also open or share a file from another app.
2. In **Adjust**, try Comfort (30%), Standard (45%, the default) and Strong (80%). Use **Compare original** to check the effect. At 0% the two views should match the source.
3. **Side-by-side preview** shows both views on a flat panel. If near and far look reversed, try **Swap eyes**. Turn preview off to return to per-eye display.

![Player with the Adjust panel open](store/screens/real-w2-adjust-en.png)

This Compose screenshot uses fixture timings. Headset performance remains unmeasured.

## Choose a depth source

| Mode | How it works |
| --- | --- |
| QUICK | Estimates relative depth without a model. Start here to check playback. |
| MODEL | Runs MiDaS v2.1 Small FP16 through LiteRT. Check the backend and latency in Adjust. If inference fails, the player can fall back to QUICK. |
| MAP | Select a grayscale depth map aligned with the image. Its aspect ratio must match within 2%. |

CPU reprojection uses relative depth to place pixels in each view, resolves overlaps and fills gaps. Disparity is capped at 2% of one eye’s image width. The player packs both views into a half-width side-by-side pair and sends them through `StereoImage(SideBySide)`.

**Use ordinary 2D sources only.** Existing side-by-side or top/bottom stereo would be processed again. Version 0.1 has no panoramic or 360° playback, NAS, streaming, subtitles or native OpenXR layers.

## Controls and privacy

Use gaze and pinch, point and pull the controller trigger, or press Tab and Enter/Space. Drag the timeline and release to seek. Space toggles playback, M mutes and Esc closes panels. Left/right arrows seek 5 seconds (15 with Shift). With the strength slider focused, they adjust strength by 1 percentage point (5 with Shift). Settings includes high contrast and reduced motion.

The app requests no Internet or broad storage permission. It uses Android’s picker and content URIs. If access expires, select the file again. Playback positions and preferences stay in private app storage with backup disabled. See the [privacy policy](PRIVACY.md).

## Build and install

Set `JAVA_HOME` to JDK 21 and `ANDROID_HOME` to an Android SDK with API 35 and Build Tools 35.0.0. Use Python 3.12 and the included Gradle 8.13 wrapper. The first build fetches dependencies and verifies the pinned MiDaS weights by size and SHA-256. Gradle’s `--offline` does not stop the Python downloader. For an offline build, cache Gradle and its dependencies and stage a verified local model first.

```sh
python3 -I tools/prepare_model.py --source /path/to/midas_small_256_fp16.tflite
```

Build both APKs and install the debug build on a connected, authorized Space Pro. The release APK is unsigned.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JVM tests include Compose screenshots and a simulated 45-minute session. Reports appear in `app/build/test-results/testDebugUnitTest/`. Run `./gradlew :app:connectedDebugAndroidTest` on the headset. Eye order, binocular fusion, input paths, model latency and a 30-minute device run still need [headset validation](docs/SOAK_CHECKLIST.md).

[Contributing](CONTRIBUTING.md) · [Release checks](docs/RELEASE_CHECKLIST.md) · [Specification](docs/SPEC.md) · [Demo](docs/ROADSHOW.md) · [Store assets](store/README.md)

The code and original artwork are [MIT licensed](LICENSE) © 2026 Boulea7. The PICO Spatial SDK has its own proprietary terms. See [third-party notices](THIRD_PARTY_NOTICES.md), [asset credits](ASSET_CREDITS.md) and the [vendored kernel ledger](docs/VENDOR_LEDGER.md).
