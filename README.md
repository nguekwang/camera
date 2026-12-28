# fons

Android のカメラアプリ (Kotlin + CameraX)。対応: Android 8.0 以上。

## 機能

- モードは Photo (写真)・Snap (アプリを閉じると消える写真)・Video (動画)・Audio (録音) の4つ。シャッターの上のアイコンの帯を横にスワイプするか、アイコンをタップして切り替える (録画中・録音中は切り替えない)
- ズーム: プレビューを2本指でつまむ。下の倍率表示をタップすると 1.0x に戻る
- ピント合わせ: プレビューをタップした場所にピントと明るさを合わせる (5秒後に自動に戻る)
- イベント: Start event で名前を入れると `yyyymmdd_{名前}` のフォルダを作り、写真・動画・録音はそこに入る
- スクショ: クイック設定に Screenshot ボタンを足すと、押した時の画面を PNG で保存する。イベント中はイベントのフォルダ、それ以外は Shots で選んだフォルダ (未設定なら Folder のフォルダ) に入る。Android 14 以降は毎回、画面を記録する許可を聞かれる
- スクショのフォルダ: 未設定の間だけトグルの右に出る Shots のボタンで選ぶ。選んだ後は Folder のボタンの長押しで選び直す。本体のスクショ (電源+音量下) もイベント中のものはイベントのフォルダへ移し、残ったものは7日で消す
- スナップの一覧: トグルの左のボタンで開く。スナップが1枚以上ある時だけ出る
- 電源ボタン2回押し: 端末がカメラ起動に使う STILL_IMAGE_CAMERA と STILL_IMAGE_CAMERA_SECURE を受けるので、既定のカメラにできる
- QR コードとバーコードの読み取り (Photo と Snap のとき)。URL は既定のブラウザで開く
- ロック画面から起動したときは、フォルダ選びなどの操作の前にロック解除を求める
- Audio の画面: カメラのプレビューの代わりに、日時と波形の枠を最初から出す (待機中も同じ形)。録音の開始・停止は動画と同じシャッターで行う。経過時間 (0.1秒単位) は動画と録音で同じ場所・同じ形で出す。右上のごみ箱で録音中のファイルを消す。一時停止と文字起こしは無い
- 色: 黒・#666666・#F3F3F3 の3色だけ。#F3F3F3 は文字と記号にだけ使い、ボタン・丸・波形などの塗りは黒と #666666
- 録音はアプリが画面に出ている間だけ。ホームに戻る・画面を消すと、そこまでを保存して止める
- ファイル名の付け方は app/src/main/java/dev/nguekwang/camera/FileNaming.kt の1か所で決める

## ビルド

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

テストは `./gradlew testDebugUnitTest` (Robolectric)。

Maven Central が 429 を返すときは `--max-workers=1` を付けて再実行する。
署名の鍵はリポジトリに入れない。

## リリース

app/build.gradle.kts の versionName と同じタグ `v{versionName}` を push すると、GitHub Actions (.github/workflows/release.yml) が署名した APK `camera-{versionName}.apk` をリリースに出す。メジャー版が 0 のときはプレリリースにする。

署名の鍵はリポジトリの Secrets に置く: `RELEASE_KEYSTORE_BASE64` (keystore を base64 にしたもの)、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`。これまでの APK と同じ鍵なので、入っているアプリをそのまま上書きできる。

端末では Obtainium にこのリポジトリの URL を登録すると、新しいリリースが出るたびに自動で更新する。
