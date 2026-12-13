# camera

Android のカメラアプリ (Kotlin + CameraX)。写真・動画の撮影、QR コードとバーコードの読み取り。

- 保存先フォルダはアプリ内で選び、再起動後も保持する
- ファイル名の付け方は app/src/main/java/dev/nguekwang/camera/FileNaming.kt の1か所で決める
- 対応: Android 8.0 以上

## ビルド

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

Maven Central が 429 を返すときは `--max-workers=1` を付けて再実行する。
署名の鍵はリポジトリに入れない。
