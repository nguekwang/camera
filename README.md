# camera

Android のカメラアプリ (Kotlin + CameraX)。対応: Android 8.0 以上。

## 機能

- モードは Photo (写真)・Snap (アプリを閉じると消える写真)・Video (動画)・Audio (録音) の4つ。シャッターの上のアイコンの帯を横にスワイプするか、アイコンをタップして切り替える (録画中・録音中は切り替えない)
- ズーム: プレビューを2本指でつまむ。下の倍率表示をタップすると 1.0x に戻る
- ピント合わせ: プレビューをタップした場所にピントと明るさを合わせる (5秒後に自動に戻る)
- イベント: Start event で名前を入れると `yyyymmdd_{名前}` のフォルダを作り、写真・動画・録音はそこに入る
- スクショ: クイック設定に Screenshot ボタンを足すと、押した時の画面を PNG で保存する。イベント中はイベントのフォルダ、それ以外は Shots で選んだフォルダ (未設定なら Folder のフォルダ) に入る。Android 14 以降は毎回、画面を記録する許可を聞かれる
- スクショのフォルダ: Shots で選ぶ。本体のスクショ (電源+音量下) もイベント中のものはイベントのフォルダへ移し、残ったものは7日で消す
- 電源ボタン2回押し: 端末がカメラ起動に使う STILL_IMAGE_CAMERA と STILL_IMAGE_CAMERA_SECURE を受けるので、既定のカメラにできる
- QR コードとバーコードの読み取り (Photo と Snap のとき)。URL は既定のブラウザで開く
- ロック画面から起動したときは、フォルダ選びなどの操作の前にロック解除を求める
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
