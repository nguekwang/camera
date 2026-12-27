package dev.nguekwang.media.data.api

import dev.nguekwang.media.core.ApiException
import dev.nguekwang.media.core.NotConfiguredException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

@Serializable
data class FileDto(
    val id: String = "",
    val name: String,
    val size: Long = 0,
    val contentType: String = "",
    val uploaded: Long = 0,
    val sha1: String? = null,
    val isFolder: Boolean = false,
)

@Serializable
data class FileListDto(val files: List<FileDto> = emptyList(), val next: String? = null)

@Serializable
data class InfoDto(val bucket: String, val prefix: String = "", val role: String, val downloadHost: String = "")

@Serializable
data class DownloadTokenDto(val token: String, val baseUrl: String, val expiresAt: Long)

@Serializable
data class RenameReq(val id: String, val newName: String)

@Serializable
data class IdReq(val id: String)

@Serializable
data class FolderReq(val path: String)

@Serializable
data class ErrorDto(val code: String = "", val message: String = "")

interface ApiService {
    @GET("api/v1/info")
    suspend fun info(): InfoDto

    @GET("api/v1/files")
    suspend fun list(
        @Query("prefix") prefix: String? = null,
        @Query("start") start: String? = null,
        @Query("limit") limit: Int = 1000,
        @Query("delimiter") delimiter: String? = null,
    ): FileListDto

    @GET("api/v1/file")
    suspend fun file(@Query("id") id: String): FileDto

    @POST("api/v1/download-token")
    suspend fun downloadToken(): DownloadTokenDto

    @POST("api/v1/rename")
    suspend fun rename(@Body req: RenameReq): FileDto

    @POST("api/v1/delete")
    suspend fun delete(@Body req: IdReq): retrofit2.Response<Unit>

    @POST("api/v1/folder")
    suspend fun folder(@Body req: FolderReq): FileDto

    @PUT("api/v1/upload")
    suspend fun upload(@Query("name") name: String, @Body body: RequestBody): FileDto
}

val ApiJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** Turns non-2xx answers of the API server into [ApiException] with its Japanese message. */
class ApiErrorInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val resp = chain.proceed(chain.request())
        if (resp.isSuccessful) return resp
        val body: ResponseBody? = resp.body
        val text = runCatching { body?.string() }.getOrNull().orEmpty()
        resp.close()
        val err = runCatching { ApiJson.decodeFromString(ErrorDto.serializer(), text) }.getOrNull()
        throw ApiException(resp.code, err?.code ?: "http_${resp.code}", err?.message?.ifBlank { null } ?: "HTTP ${resp.code}")
    }
}

/** Adds the app token to every API request. */
class BearerInterceptor(private val token: () -> String?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val t = token() ?: throw NotConfiguredException()
        return chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $t").build())
    }
}

object ApiFactory {
    fun create(baseUrl: String, base: OkHttpClient, token: () -> String?): ApiService {
        if (baseUrl.isBlank()) throw NotConfiguredException()
        val client = base.newBuilder()
            .addInterceptor(BearerInterceptor(token))
            .addInterceptor(ApiErrorInterceptor())
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(ApiJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ApiService::class.java)
    }
}
