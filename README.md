# camera

Android のカメラアプリ (Kotlin + CameraX)。対応: Android 8.0 以上。

## 機能

- モードは Photo (写真)・Video (動画)・Audio (録音)・Snap (アプリを閉じると消える写真) の4つ。Mode ボタンで順に切り替える
- ズーム: プレビューを2本指でつまむ。下の倍率表示をタップすると 1.0x に戻る
- ピント合わせ: プレビューをタップした場所にピントと明るさを合わせる (5秒後に自動に戻る)
- イベント: Start event で名前を入れると `yyyymmdd_{名前}` のフォルダを作り、写真・動画・録音はそこに入る
- スクショ: Shots でスクショのフォルダを選ぶと、イベント中のスクショをイベントのフォルダへ移し、残ったものは7日で消す
- QR コードとバーコードの読み取り (Photo と Snap のとき)。URL は既定のブラウザで開く
- ロック画面から起動したときは、フォルダ選びなどの操作の前にロック解除を求める
- 録音はアプリが画面に出ている間だけ。ホームに戻る・画面を消すと、そこまでを保存して止める
- ファイル名の付け方は app/src/main/java/dev/nguekwang/camera/FileNaming.kt の1か所で決める

## ビルド

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

Maven Central が 429 を返すときは `--max-workers=1` を付けて再実行する。
署名の鍵はリポジトリに入れない。
