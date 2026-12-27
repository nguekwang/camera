# Promus (B2メディア)

Backblaze B2 の非公開バケットにある動画・音楽・写真を、Android で見る・聴くためのネイティブアプリと、その認証用バックエンドです。ファイル管理(容量の内訳、重複・大きいファイルの整理、アップロード、移動、名前の変更、削除、オフライン用ダウンロード)も入っています。

```
Android アプリ ──(アプリのトークン, HTTPS)──> バックエンド(B2 の鍵はここだけ) ──> B2 API
      │                                                │
      └──(期限付きダウンロードトークン, HTTP Range)────> B2 のダウンロード用ホスト
```

- B2 のアプリケーションキーはバックエンドのサーバーにだけ置きます。APK には鍵もトークンも入っていません
- アプリはバックエンドから期限付き(既定1時間)・フォルダ限定のダウンロードトークンを受け取り、B2 から直接 Range 付きで読みます。切れたら自動で取り直します
- アプリのトークンは端末の Android Keystore の鍵で暗号化して保存し、バックアップにも含めません。通信は HTTPS のみです

## 構成

| 場所 | 中身 |
| --- | --- |
| `app/` | Android アプリ(Kotlin、Jetpack Compose、Material 3、Media3、Room、Paging 3、WorkManager、Coil 3、Retrofit/OkHttp) |
| `backend/` | バックエンド(Go、標準ライブラリだけ)。`deploy/` に systemd・Caddy・環境変数の例 |
| `docs/` | 機能一覧、テスト結果、実機確認のチェックリスト、未実装と制限事項 |

| 項目 | 値 |
| --- | --- |
| 最低 Android | 8.0 (API 26) |
| targetSdk / compileSdk | 37 / 37.2 |
| 主なバージョン | AGP 9.5.3、Gradle 9.9.4、Kotlin 2.5.0、Compose BOM 2026.12.00、Media3 1.11.2、Room 2.8.5、Coil 3.7.0、OkHttp 5.5.1、Retrofit 3.0.0 (すべて `app/build.gradle.kts` で固定) |

## 1. B2 の準備

1. Backblaze の管理画面で、バケットは Private のままにします
2. Application Keys で新しい鍵を作ります。対象のバケットだけに限定し、次の権限を付けます
   - 見るだけ: `listFiles`、`readFiles`、`shareFiles`(期限付きダウンロードトークンの発行に必要)
   - アプリからアップロード・移動・名前の変更・削除もする: 上に加えて `writeFiles`、`deleteFiles`
3. 表示された keyID と applicationKey を、次のバックエンドの設定に入れます(applicationKey は一度しか表示されません)

## 2. バックエンドのセットアップ

ビルド(Go 1.24 以上):

```
cd backend
go test ./...
CGO_ENABLED=0 go build -trimpath -o b2media-backend .
```

設定は環境変数です(`backend/deploy/backend.env.example`)。

| 変数 | 意味 |
| --- | --- |
| `B2_KEY_ID` / `B2_APP_KEY` | B2 の鍵 |
| `B2_BUCKET` | バケット名 |
| `B2_PREFIX` | 任意。アプリに見せるフォルダ(例 `media/`)。それ以外の場所は一覧にもダウンロードにも出ません |
| `APP_TOKENS` | アプリのトークン。`read:トークン` または `write:トークン` をカンマ区切り。32文字以上。`openssl rand -base64 33` などで作る |
| `DOWNLOAD_TTL_SECONDS` | ダウンロードトークンの有効期間(60〜86400、既定 3600) |
| `LISTEN_ADDR` | 待ち受け(既定 `127.0.0.1:8787`) |
| `TLS_CERT` / `TLS_KEY` | 任意。自分で HTTPS を受けるとき |

常駐と HTTPS の例(Arch Linux などの systemd):

```
sudo install -m 755 b2media-backend /usr/local/bin/
sudo install -d -m 700 /etc/b2media
sudo install -m 600 deploy/backend.env.example /etc/b2media/backend.env   # 中身を書き換える
sudo install -m 644 deploy/b2media-backend.service /etc/systemd/system/
sudo systemctl enable --now b2media-backend
```

アプリは HTTPS でしかつながりません。前に Caddy を置くと証明書が自動で取れます(`deploy/Caddyfile.example`)。自宅サーバーで公開したくないときは Tailscale の `tailscale serve` や Cloudflare Tunnel でも HTTPS にできます。

API(すべて `Authorization: Bearer <アプリのトークン>`):

| メソッド | パス | 権限 | 内容 |
| --- | --- | --- | --- |
| GET | `/healthz` | なし | 生存確認 |
| GET | `/api/v1/info` | read | バケット名、フォルダ、権限、ダウンロード用ホスト(接続テスト用) |
| GET | `/api/v1/files?prefix=&start=&limit=&delimiter=/` | read | ファイル一覧を1ページずつ(最大1万件/ページ)。`delimiter=/` でフォルダ階層 |
| GET | `/api/v1/file?id=` | read | 1ファイルの情報 |
| POST | `/api/v1/download-token` | read | 期限付きダウンロードトークンとベースURL |
| PUT | `/api/v1/upload?name=` | write | 本体をそのまま B2 に流す(SHA-1 は流しながら計算)。5GB まで |
| POST | `/api/v1/rename` | write | 名前の変更・移動(コピーして元を消す。5GB を超えるものは分割コピー) |
| POST | `/api/v1/delete` | write | 削除 |
| POST | `/api/v1/folder` | write | 空のフォルダを作る(B2 の画面と同じく `.bzEmpty` を置く) |

認証に5回続けて失敗した接続元は、しばらく待たされます。

## 3. アプリの設定

1. APK を入れて開き、右上の歯車(設定)を開く
2. 「APIサーバーのURL」に `https://...`、「アプリのトークン」に `APP_TOKENS` に入れた値を入れて「保存して接続テスト」
3. バケット名と権限が出たら「今すぐ同期」。一覧はこの後、自動同期の間隔(既定6時間)ごとにも更新されます
4. Android 13 以降は通知の許可を求められます。許可すると、通知欄とロック画面で音楽を操作できます

## 4. ビルド

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew testDebugUnitTest lintDebug      # テストと lint
./gradlew assembleDebug                     # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                   # app/build/outputs/apk/release/app-release.apk
```

Release の署名鍵はリポジトリに入れません。`keystore.properties`(git 管理外)か環境変数で渡します。どちらも無いときは未署名の `app-release-unsigned.apk` になります。

```
# keystore.properties
storeFile=/path/to/key.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

環境変数なら `B2MEDIA_STORE_FILE`、`B2MEDIA_STORE_PASSWORD`、`B2MEDIA_KEY_ALIAS`、`B2MEDIA_KEY_PASSWORD`。鍵がある場合は Debug 版も同じ鍵で署名します。Debug 版はアプリIDが `dev.nguekwang.media.debug` なので Release 版と並べて入れられます。

Maven Central が 429 を返す環境では、Gradle の初期化スクリプトで `https://maven-central.storage-download.googleapis.com/maven2/` に向けると通ります。Robolectric のテストは `ROBOLECTRIC_REPO_URL` で同じ場所を指定できます。

## 5. 文書

- [機能一覧](docs/features.md)
- [テスト結果](docs/test-results.md)
- [実機確認のチェックリスト](docs/device-checklist.md)
- [未実装・既知の制限](docs/limitations.md)
