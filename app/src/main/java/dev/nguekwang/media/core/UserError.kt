package dev.nguekwang.media.core

import androidx.media3.common.PlaybackException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** An error the user can understand. [message] is shown as is. */
class UserError(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Thrown when the API server answers with an error body. */
class ApiException(val status: Int, val code: String, message: String) : IOException(message)

/** Thrown when the app has not been set up yet. */
class NotConfiguredException : IOException("APIサーバーのURLとトークンが設定されていません。設定画面で入力してください")

object ErrorText {
    fun of(t: Throwable): String = when (t) {
        is UserError -> t.message ?: "エラーが発生しました"
        is NotConfiguredException -> t.message!!
        is ApiException -> when (t.status) {
            401 -> "認証に失敗しました。設定画面でトークンを確かめてください"
            403 -> "アクセス権限がありません(${t.message})"
            404 -> "ファイルが見つかりません。削除された可能性があります"
            409 -> t.message ?: "同じ名前のファイルがすでにあります"
            413 -> t.message ?: "ファイルが大きすぎます"
            429 -> t.message ?: "要求が多すぎます。しばらく待ってから再試行してください"
            502, 503, 504 -> "B2への接続に失敗しました: ${t.message}"
            507 -> "B2の容量上限に達しています"
            else -> "APIサーバーのエラー(${t.status}): ${t.message}"
        }
        is UnknownHostException -> "サーバーが見つかりません。通信状態とAPIサーバーのURLを確かめてください"
        is ConnectException -> "APIサーバーに接続できません"
        is SocketTimeoutException -> "通信がタイムアウトしました"
        is SSLException -> "安全な接続(HTTPS)を確立できませんでした"
        is StorageFullException -> "端末の空き容量が足りません(${Format.size(t.needed)} 必要)"
        is IOException -> "通信に失敗しました: ${t.message ?: t.javaClass.simpleName}"
        else -> t.message ?: t.javaClass.simpleName
    }

    /** Messages for player errors, so an unsupported codec is not reported as a network error. */
    fun of(e: PlaybackException): String {
        val cause = e.cause
        if (cause is ApiException) return of(cause)
        return when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "通信が切断されました。通信状態を確かめて再試行してください"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                val msg = cause?.message ?: ""
                when {
                    "401" in msg -> "B2の認証が切れました。再試行してください"
                    "404" in msg -> "ファイルが見つかりません。削除された可能性があります"
                    else -> "ファイルの取得に失敗しました($msg)"
                }
            }
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "ファイルが見つかりません"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "この端末では再生できない形式(コーデック)です"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                "ファイルの形式に対応していないか、ファイルが壊れています"
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "音声の出力に失敗しました"
            else -> "再生できませんでした: ${e.errorCodeName}"
        }
    }
}

class StorageFullException(val needed: Long) : IOException("storage full")
