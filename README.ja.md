# OpenStereo で写真や動画を立体視する

[简体中文](README.md) · [繁體中文](README.zh-TW.md) · [English](README.en.md) · 日本語 · [Русский](README.ru.md)

OpenStereo は PICO Space Pro 向けの無料プレーヤーです。通常の 2D 写真や動画から左右の目に映す画像をヘッドセット内で生成し、動画は元の音声で再生します。オフラインで動作し、表示言語は英語と簡体字中国語に対応しています。

**0.1.0** · PICO OS 6 / Android 16 · arm64-v8a · PICO Spatial SDK 6.3.4 · `io.github.boulea7.openstereo`

## サンプルで試す

1. ライブラリで静止画の **Dead mesquite** を選びます。映像と音声の同期を確認するには **Sound & motion** を再生します。**Open file** から JPEG、透過 PNG を含む PNG、H.264 の MP4、VP9 の WebM を選べます。他のアプリからファイルを開いたり共有したりすることもできます。
2. **Adjust** で Comfort（30%）、Standard（初期値 45%）、Strong（80%）を切り替え、**Compare original** で元の画像と見比べます。強度を 0% にすると左右とも元の画像と一致します。
3. **Side-by-side preview** をオンにすると左右の画像が平面に並びます。遠近が逆に見えるときは **Swap eyes** を試してください。確認後はプレビューをオフにして立体表示に戻します。

![再生画面と調整パネル](store/screens/real-w2-adjust-en.png)

画像は JVM 上で描画したものです。画面内のフレームレートや処理時間にはテスト用の値を使用しています。実機での性能は未測定です。

## 奥行きの指定方法

| モード | 使い方 |
| --- | --- |
| QUICK | モデルを使わずに相対的な奥行きを推定します。最初の再生確認に適しています。 |
| MODEL | LiteRT で MiDaS v2.1 Small FP16 を実行します。処理に使ったバックエンドと遅延は Adjust で確認できます。推論に失敗すると QUICK に切り替わる場合があります。 |
| MAP | 元の画像と位置を合わせたグレースケールの深度マップを選びます。縦横比の誤差は 2% 以内に収めてください。 |

CPU で奥行きに応じて画素を再投影し、重なりを処理して隙間を埋めます。視差の上限は片目の画像幅の 2% です。左右の画像をそれぞれ半分の幅に縮めて横に並べ（SBS）、`StereoImage(SideBySide)` で各目に表示します。

**入力には通常の 2D 素材を使ってください。** 左右分割や上下分割の立体映像を開くと再度変換されます。バージョン 0.1 はパノラマ、360° 映像、NAS、ストリーミング、字幕、OpenXR のネイティブレイヤーには対応していません。

## 操作とプライバシー

視線を合わせてピンチするか、コントローラーで指してトリガーを引きます。キーボードでは Tab で移動し、Enter またはスペースで決定します。再生バーはドラッグして離した位置に移動します。スペースで再生と一時停止、M で消音、Esc でパネルを閉じます。左右キーで 5 秒、Shift と併用すると 15 秒移動します。強度スライダーにフォーカスがあるときはそれぞれ 1 ポイント、5 ポイントずつ調整できます。設定ではコントラストを上げたり、アニメーションを減らしたりできます。

ネットワーク権限やストレージ全体へのアクセス権限は要求しません。システムのファイル選択画面やコンテンツ URI を通じて読み取ります。アクセス権が切れた場合はファイルを選び直してください。再生位置と設定はアプリ専用領域に保存され、バックアップは無効です。[プライバシーポリシー](PRIVACY.md)もご覧ください。

## ビルドとインストール

`JAVA_HOME` に JDK 21、`ANDROID_HOME` に API 35 と Build Tools 35.0.0 を導入した Android SDK のパスを設定します。Python 3.12 と同梱の Gradle 8.13 ラッパーを使います。初回ビルドでは依存関係と指定版の MiDaS の重みをダウンロードし、モデルのサイズと SHA-256 を照合します。Gradle の `--offline` は Python の通信には適用されません。オフラインでのビルドには Gradle と依存関係をキャッシュし、次のコマンドで手元のモデルを事前に配置してください。

```sh
python3 -I tools/prepare_model.py --source /path/to/midas_small_256_fp16.tflite
```

Space Pro を接続してデバッグを許可してから、両方の APK をビルドし、デバッグ版をインストールします。リリース版は未署名です。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JVM テストには Compose のスクリーンショットと 45 分間の動作シミュレーションが含まれます。結果は `app/build/test-results/testDebugUnitTest/` に出力されます。実機テストには `./gradlew :app:connectedDebugAndroidTest` を使います。左右の割り当て、両眼での像の融合、各入力方法、推論の遅延、30 分間の連続再生は[実機での確認](docs/SOAK_CHECKLIST.md)が残っています。

[貢献ガイド](CONTRIBUTING.md) · [リリース前の確認](docs/RELEASE_CHECKLIST.md) · [仕様](docs/SPEC.md) · [デモ](docs/ROADSHOW.md) · [ストア用素材](store/README.md)

コードとオリジナル素材は [MIT ライセンス](LICENSE) © 2026 Boulea7 で公開しています。PICO Spatial SDK には独自の利用規約が適用されます。[第三者のライセンス](THIRD_PARTY_NOTICES.md)、[素材の出典](ASSET_CREDITS.md)、[取り込んだ処理系の履歴](docs/VENDOR_LEDGER.md)をご確認ください。
