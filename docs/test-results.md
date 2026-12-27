# テスト結果

2026-12-27 にビルド環境(Linux、実機・エミュレータなし)で実行した結果です。実機での確認は [device-checklist.md](device-checklist.md) にまとめ、すべて未確認です。

## ビルドと lint

| 項目 | 結果 |
| --- | --- |
| `./gradlew assembleDebug` | 成功 (`app-debug.apk` 約27MB、署名あり) |
| `./gradlew assembleRelease` | 成功 (`app-release.apk` 約19MB、V2 署名を apksigner で確認) |
| `./gradlew lintDebug` | エラー0件(警告12件: 非推奨 API の書き方の案内など) |
| `go vet ./...` | 指摘なし |

## アプリの単体テスト(30件すべて成功)

`./gradlew testDebugUnitTest`。Android の部品を使うものは Robolectric(Android 15 相当)で動かしています。

| テスト | 確かめたこと |
| --- | --- |
| OutputRulesTest (4) | Android 13 以上の出力先の判定、Android 8〜12 の推定(ペアリングだけでは Bluetooth にしない、A2DP が使われていなければ違う、スピーカー強制、有線と Bluetooth が同時なら分からない扱い、LE Audio、SCO だけは違う)、再生開始と一時停止の決まり(5-4 の表) |
| BluetoothGatePlayerTest (4) | Bluetooth でないとき play と setPlayWhenReady(true) を拒否、Bluetooth なら通す、一時停止は常に通す、有線・不明・その他は拒否、モードをオフにしたときだけ通す |
| RangeCacheTest (2) | Range に答えるサーバーに対し、プレイヤーと同じ読み込み経路(OkHttp + Media3 キャッシュ)で、途中の位置は `bytes=150000-153999` のように必要な部分だけ要求する、同じ部分をもう一度読むとネットワークに行かない、先頭から取り直さない。キャッシュ上限を下げると古いものから消える |
| DownloadAuthTest (3) | ダウンロードトークンを期限の5分前まで使い回す、401 のときは一度だけ取り直して再試行する(同時に何本来ても取り直しは1回)、2回続けて 401 なら諦める、トークンはヘッダーだけで URL に入らない、日本語のファイル名の URL |
| SyncEngineTest (5) | ページごとの同期とフォルダの作成、変わらないファイルの曲名などは残す、消えたファイルは消す、同じ名前で上げ直したら情報を読み直す、10万件を5000件ずつ・DBへ500件ずつで処理する、進まない一覧はエラーにする |
| FileQueryTest (5) | 検索語は SQL に埋め込まず引数で渡す、`%` `_` をエスケープする、複数語は AND、絞り込みと並べ替えの SQL、最近再生の並び |
| MediaTypesTest (4) | 指示書の拡張子がすべて正しい種類になる、パスの扱い、URL のエンコード、時間とサイズの表示 |
| SmokeTest (3) | MainActivity がホームまで描画して落ちない、再生サービスが MediaSession を作って終われる、存在しない動画を開いてもエラー表示で落ちない |

## バックエンドのテスト(10件すべて成功)

`go test ./...`。B2 API の代わりに、同じ形で答える偽のサーバーを使っています。

| テスト | 確かめたこと |
| --- | --- |
| TestAuthRequired | トークン無し・違うトークンは 401、read のトークンで削除は 403 |
| TestBruteForceIsSlowedDown | 5回失敗した接続元は正しいトークンでもしばらく 429 |
| TestListPagingAndPrefix | 1ページ10件で25件を3ページで取れる、`B2_PREFIX` の外は見えない、名前はフォルダからの相対 |
| TestListFoldersWithDelimiter | `delimiter=/` でフォルダとファイルに分かれる |
| TestPathTraversalRejected | `..`、`/` 始まり、空のフォルダ名を拒否 |
| TestDownloadTokenScopedToPrefix | ダウンロードトークンが `B2_PREFIX` に限られ、期限が未来 |
| TestExpiredAccountTokenIsRenewed | B2 のトークンが切れたら取り直して成功する |
| TestUploadRenameDelete | アップロード(SHA-1 を最後に付ける方式が B2 の検証を通る)、同じ名前は 409、名前の変更で元が消える、削除後は 404 |
| TestMakeFolder | `.bzEmpty` でフォルダを作る |
| TestShortTokensRejected | 32文字未満のトークンや知らない権限名で起動しない |

## 実機・本物の B2 で確かめていないこと

本物の B2(Backblaze のサーバー)にはつないでいません(この環境から鍵を使わないため)。API の形は Backblaze の B2 Native API v3 の仕様に合わせています。実機と本物の B2 での確認は [device-checklist.md](device-checklist.md) の手順で行ってください。
