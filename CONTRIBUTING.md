# Contributing to OpenStereo

Start with the [player walkthrough and build instructions](README.en.md). Use JDK 21, Android SDK 35 with Build Tools 35.0.0, and Python 3.12. The [CI workflow](.github/workflows/ci.yml) also uses Node.js 22, PyYAML and Pillow.

## Locate the change

Under [the Kotlin source root](app/src/main/kotlin/io/github/boulea7/openstereo/), follow the action from the UI to its owner.

| Area | Entry points | What to check |
| --- | --- | --- |
| Windows and input | `platform/OpenActivity.kt`, `spatial/`, `ui/`, `i18n/OpenStrings.kt` | Focus, hand and controller paths, keyboard shortcuts, both Chinese and English strings |
| Playback and resume | `app/OpenStereoController.kt`, `media/`, `audio/`, `data/`, `core/` | Seek on release, focus loss, expired URI access, restoration after restart |
| Depth and projection | `depth/`, `stereo/` | Identical views at zero strength, eye order, model fallback, map aspect ratio |

Keep local files private. Use built-in samples or redistributable fixtures in reports. For dependency or asset changes, review the [license ledger](tools/license-ledger.tsv), [third-party notices](THIRD_PARTY_NOTICES.md), [asset credits](ASSET_CREDITS.md) and [vendor history](docs/VENDOR_LEDGER.md). Keep model weights out of Git.

## Reproduce the relevant CI checks

From the repository root, run the JVM suite and build both APKs. The model preparation step needs network access on a fresh checkout unless you [stage the weights locally](README.en.md#build-and-install).

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
node tools/spatial-lint/cli.mjs --strict --ignore tools/spatial-lint/test .
python3 -I tools/test_gate_scripts.py
bash scripts/check-ip-gate.sh
bash scripts/zero-leak-audit.sh
mkdir -p app/build/deps
./gradlew :app:dependencies --configuration debugRuntimeClasspath --console=plain > app/build/deps/debugRuntimeClasspath.txt
bash scripts/verify-licenses.sh
python3 -I tools/vibelab_check.py . --apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Inspect the XML reports in `app/build/test-results/testDebugUnitTest/` and Compose frames in `app/build/store-screens/`. Run `./gradlew :app:recordStoreScreens` only to refresh the [tracked screenshots](store/screens/). Review the image changes in both languages and follow the [store guide](store/README.md) for derived artwork.

## Describe the evidence in your PR

Include the sample or file format, reproduction steps, expected and observed behavior, and checks run. For UI changes, include relevant frames. For device-specific changes, record headset and OS, depth mode and backend, and any untested paths. Run `./gradlew :app:connectedDebugAndroidTest` with an authorized headset and follow the [soak checklist](docs/SOAK_CHECKLIST.md) for sustained playback. Keep simulated timings separate from headset measurements. See the [release checklist](docs/RELEASE_CHECKLIST.md) for APK checks.
