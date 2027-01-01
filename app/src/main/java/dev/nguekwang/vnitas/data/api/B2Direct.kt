package dev.nguekwang.vnitas.data.api

import dev.nguekwang.vnitas.core.ApiException
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.NoConnectionException
import dev.nguekwang.vnitas.core.NotConfiguredException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.HashingSink
import okio.blackholeSink
import okio.buffer
import okio.sink
import java.io.IOException
import java.net.URLEncoder

/** What the user enters in temperatio. [appKey] is kept encrypted by SecretStore. */
data class B2Credentials(val keyId: String, val appKey: String, val bucket: String, val prefix: String = "")

/**
 * Talks to the B2 native API (v3) straight from the phone, with one
 * application key. There is no server in between.
 *
 * Safety rules, checked at every sign-in:
 * - the key must be limited to one bucket (the bucket entered in temperatio);
 *   the account's master key and keys that can manage keys or delete
 *   buckets are refused,
 * - when the key is limited to a folder (name prefix), the app stays inside it,
 * - every URL B2 hands back must be https,
 * - players and image loading never see the key: they get a download token
 *   that is limited to the folder and lasts [downloadTtlSeconds].
 * Names from the app are checked like the old server did (no "..", no empty
 * parts, no leading "/"), and nothing is overwritten by an upload or rename.
 */
class B2Direct(
    private val http: OkHttpClient,
    private val credentials: () -> B2Credentials?,
    private val authBase: String = "https://api.backblazeb2.com",
    private val downloadTtlSeconds: Int = 3600,
    private val now: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    /** Only the tests turn this off, to talk to a local fake B2. */
    private val requireHttps: Boolean = true,
) : ApiService {

    private class Auth(
        val token: String,
        val apiUrl: String,
        val downloadUrl: String,
        val bucketId: String,
        val bucket: String,
        val prefix: String,
        val canWrite: Boolean,
        val obtainedAt: Long,
    )

    private class B2Error(val status: Int, val code: String, message: String) : IOException("b2 $status $code: $message")

    private val mutex = Mutex()
    @Volatile private var auth: Auth? = null

    /** Drops the sign-in, so the next call signs in again with the current key and bucket. */
    fun reset() {
        auth = null
    }

    private suspend fun authorize(force: Boolean): Auth = mutex.withLock {
        val a = auth
        // Account tokens last 24 hours; renew well before that.
        if (!force && a != null && now() - a.obtainedAt < 20 * 3600_000L) return a
        val cred = credentials() ?: throw NotConfiguredException()
        if (cred.keyId.isBlank() || cred.appKey.isBlank() || cred.bucket.isBlank()) throw NotConfiguredException()
        val req = Request.Builder()
            .url("$authBase/b2api/v3/b2_authorize_account")
            .header("Authorization", Credentials.basic(cred.keyId.trim(), cred.appKey.trim()))
            .get().build()
        val body = try {
            connect(req)
        } catch (e: B2Error) {
            throw signInError(e)
        }
        val fresh = parseAuth(body, cred)
        auth = fresh
        fresh
    }

    private fun parseAuth(text: String, cred: B2Credentials): Auth {
        val root = ApiJson.parseToJsonElement(text).jsonObject
        // B2 leaves storageApi out when the key has no access to B2 storage (the official SDK says the same).
        val storage = (root["apiInfo"] as? JsonObject)?.get("storageApi") as? JsonObject
            ?: throw unfitKey(cred.bucket.trim())
        // v3 puts the key's limits under "allowed"; older answers put them straight in storageApi.
        val allowed = storage["allowed"] as? JsonObject ?: legacyAllowed(storage)
        val caps = (allowed["capabilities"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet().orEmpty()
        val accountId = root.str("accountId")
        if (accountId != null && accountId == cred.keyId.trim()) {
            throw unfitKey(cred.bucket.trim())
        }
        val dangerous = caps intersect DANGEROUS_CAPS
        if (dangerous.isNotEmpty()) {
            throw unfitKey(cred.bucket.trim())
        }
        val buckets = (allowed["buckets"] as? JsonArray)?.map { it.jsonObject }.orEmpty()
        if (buckets.isEmpty()) {
            throw unfitKey(cred.bucket.trim())
        }
        val bucketName = cred.bucket.trim()
        val bucket = buckets.firstOrNull { it.str("name") == bucketName }
            ?: throw badKey("The B2 key is for another bucket, not $bucketName")
        val bucketId = bucket.str("id") ?: throw problem("no bucket ID")
        val keyPrefix = allowed.str("namePrefix").orEmpty()
        val userPrefix = normalizePrefix(cred.prefix) ?: throw ApiException(400, "bad_prefix", "Invalid folder")
        val prefix = when {
            userPrefix.isEmpty() -> keyPrefix
            userPrefix.startsWith(keyPrefix) -> userPrefix
            else -> throw badKey("The key is limited to the folder $keyPrefix")
        }
        if (prefix.isNotEmpty() && !prefix.endsWith("/")) {
            // A key prefix like "media" (no slash) would also allow "media2/": stay inside "media/" only.
            throw unfitKey(bucketName)
        }
        if (!caps.containsAll(READ_CAPS)) {
            throw unfitKey(bucketName)
        }
        val apiUrl = storage.str("apiUrl").orEmpty()
        val downloadUrl = storage.str("downloadUrl").orEmpty()
        if (requireHttps && (!apiUrl.startsWith("https://") || !downloadUrl.startsWith("https://"))) throw problem("not https")
        return Auth(
            token = root.str("authorizationToken") ?: throw problem("no sign-in token"),
            apiUrl = apiUrl.trimEnd('/'),
            downloadUrl = downloadUrl.trimEnd('/'),
            bucketId = bucketId,
            bucket = bucketName,
            prefix = prefix,
            canWrite = caps.containsAll(WRITE_CAPS),
            obtainedAt = now(),
        )
    }

    /** The key's limits from an answer that has no "allowed": capabilities, bucketId, bucketName and namePrefix in storageApi. */
    private fun legacyAllowed(storage: JsonObject): JsonObject {
        val id = storage.str("bucketId")
        val name = storage.str("bucketName")
        return buildJsonObject {
            storage["capabilities"]?.let { put("capabilities", it) }
            storage["namePrefix"]?.let { put("namePrefix", it) }
            if (id != null) put("buckets", JsonArray(listOf(buildJsonObject { put("id", id); put("name", name) })))
        }
    }

    private fun badKey(msg: String) = ApiException(401, "bad_key", msg)

    /** A key that works but that the app refuses. Whatever is wrong with it, the way out is one: a new key. */
    private fun unfitKey(bucket: String) = badKey("Create a B2 key limited to the bucket $bucket, with read access")

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    // --- HTTP ---

    private suspend fun execute(req: Request): String = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { resp -> readOrThrow(resp) }
    }

    /** [execute] for everything but uploads: a connection that broke is named, not shown as it came. */
    private suspend fun connect(req: Request): String = try {
        execute(req)
    } catch (e: B2Error) {
        throw e
    } catch (e: IOException) {
        throw NoConnectionException("B2", e)
    }

    private fun readOrThrow(resp: Response): String {
        val text = resp.body.string()
        if (resp.isSuccessful) return text
        val obj = runCatching { ApiJson.parseToJsonElement(text).jsonObject }.getOrNull()
        val code = obj?.str("code") ?: "http_error"
        val msg = obj?.str("message") ?: text.take(200)
        throw B2Error(resp.code, code, msg)
    }

    /**
     * Runs one API operation: signs in again once when the token expired, and
     * waits and retries on 429/503 as B2 asks clients to do.
     */
    private suspend fun call(op: String, body: (Auth) -> JsonObject): JsonObject {
        var force = false
        var backoff = 500L
        var attempt = 0
        while (true) {
            val a = authorize(force)
            try {
                val req = Request.Builder()
                    .url("${a.apiUrl}/b2api/v3/$op")
                    .header("Authorization", a.token)
                    .post(body(a).toString().toRequestBody(JSON))
                    .build()
                val text = connect(req)
                return if (text.isBlank()) JsonObject(emptyMap()) else ApiJson.parseToJsonElement(text).jsonObject
            } catch (e: B2Error) {
                if (attempt++ >= 4) throw mapError(e)
                when {
                    e.status == 401 && (e.code == "expired_auth_token" || e.code == "bad_auth_token") && !force -> force = true
                    e.status == 429 || e.status == 503 -> {
                        pause(backoff)
                        backoff *= 2
                        force = false
                    }
                    else -> throw mapError(e)
                }
            }
        }
    }

    /** A refused sign-in. Any 401 here means the key itself: "unauthorized" is B2's answer to a wrong one. */
    private fun signInError(e: B2Error): ApiException = when (e.status) {
        401 -> keyInvalid()
        429, 503 -> busy(e.code)
        else -> failed(e)
    }

    private fun keyInvalid() = ApiException(401, "b2_auth", "The B2 key is not valid. Check it in temperatio")
    private fun busy(code: String) = ApiException(503, "b2_busy", ErrorText.problem("B2", code))
    private fun failed(e: B2Error) = problem(e.code)
    private fun problem(code: String) = ApiException(502, "b2_error", ErrorText.problem("B2", code))

    /** Turns a B2 failure into a message the app can explain. */
    private fun mapError(e: B2Error): ApiException = when {
        e.status == 404 || e.code == "file_not_present" || e.code == "no_such_file" -> ApiException(404, "not_found", "File not found (it may have been deleted)")
        e.status == 401 && e.code == "unauthorized" -> ApiException(403, "b2_forbidden", "The B2 key lacks a permission for this")
        e.status == 401 || e.status == 403 -> keyInvalid()
        e.code == "too_large" -> ApiException(413, "too_large", "Files over 5 GB cannot be uploaded")
        e.code == "cap_exceeded" || e.code == "storage_cap_exceeded" -> ApiException(507, "cap_exceeded", "The B2 storage cap has been reached")
        e.status == 429 || e.status == 503 -> busy(e.code)
        else -> failed(e)
    }

    // --- names ---

    /** Checks a name from the app (relative to the folder) and returns the full B2 name. */
    private fun cleanName(a: Auth, name: String, allowEmpty: Boolean): String? {
        if (name.isEmpty()) return if (allowEmpty) a.prefix else null
        if (name.startsWith("/") || name.contains('\\') || name.contains('\u0000') || name.length > 1000) return null
        val segs = name.removeSuffix("/").split("/")
        if (segs.any { it.isEmpty() || it == "." || it == ".." }) return null
        return a.prefix + name
    }

    private fun toDto(a: Auth, f: JsonObject): FileDto {
        val name = f.str("fileName").orEmpty()
        val sha = f.str("contentSha1")?.takeIf { it.isNotEmpty() && it != "none" }?.removePrefix("unverified:")
        val info = f["fileInfo"] as? JsonObject
        val srcModified = info?.let { (it["src_last_modified_millis"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() }
        return FileDto(
            id = f.str("fileId").orEmpty(),
            name = name.removePrefix(a.prefix),
            size = (f["contentLength"] as? JsonPrimitive)?.longOrNull ?: 0,
            contentType = f.str("contentType").orEmpty(),
            uploaded = srcModified ?: (f["uploadTimestamp"] as? JsonPrimitive)?.longOrNull ?: 0,
            sha1 = sha,
            isFolder = f.str("action") == "folder",
        )
    }

    private suspend fun listRaw(prefix: String, delimiter: String?, start: String?, max: Int): Pair<List<JsonObject>, String?> {
        val out = call("b2_list_file_names") { a ->
            buildJsonObject {
                put("bucketId", a.bucketId)
                put("maxFileCount", max)
                if (prefix.isNotEmpty()) put("prefix", prefix)
                if (!delimiter.isNullOrEmpty()) put("delimiter", delimiter)
                if (!start.isNullOrEmpty()) put("startFileName", start)
            }
        }
        val files = (out["files"] as? JsonArray)?.map { it.jsonObject }.orEmpty()
        return files to out.str("nextFileName")
    }

    private suspend fun exists(fullName: String): Boolean {
        val (files, _) = listRaw(fullName, null, fullName, 1)
        return files.firstOrNull()?.str("fileName") == fullName
    }

    private suspend fun fileById(id: String): JsonObject {
        if (id.isEmpty()) throw ApiException(400, "bad_id", "File ID is missing")
        val a = authorize(false)
        val f = call("b2_get_file_info") { buildJsonObject { put("fileId", id) } }
        if (!f.str("fileName").orEmpty().startsWith(a.prefix) || f.str("action") == "hide") {
            throw ApiException(404, "not_found", "File not found")
        }
        return f
    }

    // --- ApiService ---

    override suspend fun info(): InfoDto {
        val a = authorize(true)
        // Proves the key can issue download tokens (shareFiles), which playback needs.
        downloadAuthorization(a, 60)
        return InfoDto(
            bucket = a.bucket,
            prefix = a.prefix,
            role = if (a.canWrite) "write" else "read",
            downloadHost = a.downloadUrl.substringAfter("://"),
        )
    }

    override suspend fun list(prefix: String?, start: String?, limit: Int, delimiter: String?): FileListDto {
        val a = authorize(false)
        val full = cleanName(a, prefix.orEmpty(), allowEmpty = true) ?: throw ApiException(400, "bad_prefix", "Invalid folder")
        val startFull = if (start.isNullOrEmpty()) null else cleanName(a, start, false) ?: throw ApiException(400, "bad_start", "Invalid start position")
        val max = limit.coerceIn(1, 10000)
        val (files, next) = listRaw(full, if (delimiter == "/") "/" else null, startFull, max)
        val out = files.filter { it.str("fileName").orEmpty().startsWith(a.prefix) }.map { toDto(a, it) }
        val nextRel = next?.takeIf { it.startsWith(a.prefix) }?.removePrefix(a.prefix)
        return FileListDto(out, nextRel)
    }

    override suspend fun file(id: String): FileDto = toDto(authorize(false), fileById(id))

    private suspend fun downloadAuthorization(a: Auth, seconds: Int): String {
        val out = try {
            call("b2_get_download_authorization") { cur ->
                buildJsonObject {
                    put("bucketId", cur.bucketId)
                    put("fileNamePrefix", a.prefix)
                    put("validDurationInSeconds", seconds)
                }
            }
        } catch (e: ApiException) {
            // No file is asked for here, so "file not found" would be wrong; a missing permission needs a new key.
            throw when (e.status) {
                403 -> unfitKey(a.bucket)
                404 -> problem(e.code)
                else -> e
            }
        }
        return out.str("authorizationToken") ?: throw problem("no download token")
    }

    override suspend fun downloadToken(): DownloadTokenDto {
        val a = authorize(false)
        val token = downloadAuthorization(a, downloadTtlSeconds)
        return DownloadTokenDto(
            token = token,
            baseUrl = a.downloadUrl + "/file/" + encodeB2Name(a.bucket) + "/" + encodeB2Name(a.prefix),
            expiresAt = now() + downloadTtlSeconds * 1000L,
        )
    }

    private fun requireWrite(a: Auth) {
        if (!a.canWrite) throw ApiException(403, "forbidden", "This key has no write permission")
    }

    override suspend fun rename(req: RenameReq): FileDto {
        val a = authorize(false)
        requireWrite(a)
        val full = cleanName(a, req.newName, false)
        if (full == null || req.newName.endsWith("/")) throw ApiException(400, "bad_name", "Invalid new name")
        val src = fileById(req.id)
        if (src.str("fileName") == full) return toDto(a, src)
        // Refuse to overwrite: B2 would keep both as versions and hide the old one.
        if (exists(full)) throw ApiException(409, "exists", "A file with the same name already exists")
        val copied = copy(src, full)
        try {
            delete(src)
        } catch (e: ApiException) {
            throw ApiException(502, "partial", "Copied, but could not delete the original file")
        }
        return toDto(a, copied)
    }

    private suspend fun copy(src: JsonObject, newName: String): JsonObject {
        val id = src.str("fileId").orEmpty()
        val size = (src["contentLength"] as? JsonPrimitive)?.longOrNull ?: 0
        if (size <= MAX_SINGLE) {
            return call("b2_copy_file") {
                buildJsonObject { put("sourceFileId", id); put("fileName", newName); put("metadataDirective", "COPY") }
            }
        }
        val started = call("b2_start_large_file") { a ->
            buildJsonObject {
                put("bucketId", a.bucketId)
                put("fileName", newName)
                put("contentType", src.str("contentType")?.ifEmpty { null } ?: "b2/x-auto")
                put("fileInfo", src["fileInfo"] as? JsonObject ?: JsonObject(emptyMap()))
            }
        }
        val largeId = started.str("fileId").orEmpty()
        val sha1s = ArrayList<JsonElement>()
        try {
            var off = 0L
            var part = 1
            while (off < size) {
                val end = minOf(off + PART - 1, size - 1)
                val p = call("b2_copy_part") {
                    buildJsonObject {
                        put("sourceFileId", id); put("largeFileId", largeId); put("partNumber", part); put("range", "bytes=$off-$end")
                    }
                }
                sha1s += JsonPrimitive(p.str("contentSha1").orEmpty())
                off += PART
                part++
            }
        } catch (e: Exception) {
            runCatching { call("b2_cancel_large_file") { buildJsonObject { put("fileId", largeId) } } }
            throw e
        }
        return call("b2_finish_large_file") {
            buildJsonObject { put("fileId", largeId); put("partSha1Array", JsonArray(sha1s)) }
        }
    }

    private suspend fun delete(f: JsonObject) {
        call("b2_delete_file_version") {
            buildJsonObject { put("fileName", f.str("fileName").orEmpty()); put("fileId", f.str("fileId").orEmpty()) }
        }
    }

    override suspend fun delete(req: IdReq) {
        requireWrite(authorize(false))
        delete(fileById(req.id))
    }

    /** Makes an empty folder the way the B2 web console does: an empty ".bzEmpty" inside it. */
    override suspend fun folder(req: FolderReq): FileDto {
        val a = authorize(false)
        requireWrite(a)
        val p = req.path.removeSuffix("/")
        val full = cleanName(a, "$p/.bzEmpty", false)
        if (full == null || p.isEmpty()) throw ApiException(400, "bad_name", "Invalid folder name")
        return toDto(a, uploadRaw(full, ByteArray(0).toRequestBody(OCTET)))
    }

    override suspend fun upload(name: String, body: RequestBody): FileDto {
        val a = authorize(false)
        requireWrite(a)
        val full = cleanName(a, name, false)
        if (full == null || name.endsWith("/") || name.substringAfterLast('/') == ".bzEmpty") {
            throw ApiException(400, "bad_name", "Invalid file name")
        }
        if (body.contentLength() < 0) throw ApiException(411, "length_required", "File size is unknown")
        if (body.contentLength() > MAX_UPLOAD) throw ApiException(413, "too_large", "Files over 10 GB cannot be uploaded")
        if (exists(full)) throw ApiException(409, "exists", "A file with the same name already exists")
        // Over 5 GB, B2 takes the file in parts (one file in the bucket all the same).
        return toDto(a, if (body.contentLength() > MAX_SINGLE) uploadLarge(full, body) else uploadRaw(full, body))
    }

    /**
     * Uploads with a fresh upload URL; on the failures B2 documents for
     * uploads (401 expired, 408, 429, 503, broken connection) it gets a new
     * URL and tries again, as B2 asks.
     */
    private suspend fun uploadRaw(fullName: String, body: RequestBody): JsonObject =
        withFreshUploadUrl({ a -> buildJsonObject { put("bucketId", a.bucketId) } }, "b2_get_upload_url") { up ->
            Request.Builder()
                .url(up.url)
                .header("Authorization", up.token)
                .header("X-Bz-File-Name", encodeB2Name(fullName))
                .header("X-Bz-Content-Sha1", "hex_digits_at_end")
                .post(Sha1AtEndBody(body))
                .build()
        }

    /**
     * Uploads a file over 5 GB as a B2 large file: each part (UPLOAD_PART bytes) is written to a
     * temporary file in the app's cache, sent with its SHA-1, and deleted, so at most one part is
     * on the phone at a time.
     */
    private suspend fun uploadLarge(fullName: String, body: RequestBody): JsonObject {
        val started = call("b2_start_large_file") { a ->
            buildJsonObject {
                put("bucketId", a.bucketId)
                put("fileName", fullName)
                put("contentType", body.contentType()?.toString() ?: "b2/x-auto")
            }
        }
        val largeId = started.str("fileId").orEmpty()
        val sha1s = ArrayList<JsonElement>()
        try {
            withContext(Dispatchers.IO) {
                val parts = PartSink { file, sha1 ->
                    kotlinx.coroutines.runBlocking { uploadPart(largeId, sha1s.size + 1, file, sha1) }
                    sha1s += JsonPrimitive(sha1)
                }
                val out = parts.buffer()
                body.writeTo(out)
                out.close()
                if (parts.total != body.contentLength()) throw IOException("upload body was ${parts.total} bytes, expected ${body.contentLength()}")
            }
        } catch (e: Exception) {
            runCatching { call("b2_cancel_large_file") { buildJsonObject { put("fileId", largeId) } } }
            throw e
        }
        return call("b2_finish_large_file") {
            buildJsonObject { put("fileId", largeId); put("partSha1Array", JsonArray(sha1s)) }
        }
    }

    /** Sends one part, with a fresh part URL on the failures B2 documents (as for [uploadRaw]). */
    private suspend fun uploadPart(largeId: String, number: Int, file: java.io.File, sha1: String) {
        withFreshUploadUrl({ buildJsonObject { put("fileId", largeId) } }, "b2_get_upload_part_url") { up ->
            Request.Builder()
                .url(up.url)
                .header("Authorization", up.token)
                .header("X-Bz-Part-Number", number.toString())
                .header("X-Bz-Content-Sha1", sha1)
                .post(file.asRequestBody(OCTET))
                .build()
        }
    }

    private class UploadUrl(val url: String, val token: String)

    /**
     * The one retry loop for uploads and parts: gets a fresh upload URL from [urlCall], sends
     * [request], and on the failures B2 documents for uploads (401 expired, 408, 429, 503, broken
     * connection) gets a new URL and tries again with a growing pause, as B2 asks.
     */
    private suspend fun withFreshUploadUrl(
        urlBody: (Auth) -> JsonObject,
        urlCall: String,
        request: (UploadUrl) -> Request,
    ): JsonObject {
        var lastError: Exception? = null
        var backoff = 1000L
        repeat(UPLOAD_TRIES) {
            val up = call(urlCall, urlBody)
            val url = up.str("uploadUrl").orEmpty()
            if (requireHttps && !url.startsWith("https://")) throw problem("not https")
            try {
                val text = execute(request(UploadUrl(url, up.str("authorizationToken").orEmpty())))
                return if (text.isBlank()) JsonObject(emptyMap()) else ApiJson.parseToJsonElement(text).jsonObject
            } catch (e: B2Error) {
                if (e.status != 401 && e.status != 408 && e.status != 429 && e.status != 503) throw mapError(e)
                lastError = mapError(e)
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                lastError = e
            }
            pause(backoff)
            backoff *= 2
        }
        throw lastError ?: busy("busy")
    }

    /** Cuts what is written into files of UPLOAD_PART bytes and hands each, with its SHA-1, to [onPart]. */
    private class PartSink(private val onPart: (java.io.File, String) -> Unit) : okio.Sink {
        var total = 0L
            private set
        private var file: java.io.File? = null
        private var hashing: HashingSink? = null
        private var out: BufferedSink? = null
        private var inPart = 0L

        override fun write(source: Buffer, byteCount: Long) {
            var left = byteCount
            while (left > 0) {
                if (out == null) {
                    val f = java.io.File.createTempFile("b2part", ".bin")
                    val h = HashingSink.sha1(f.sink())
                    file = f; hashing = h; out = h.buffer(); inPart = 0
                }
                val n = minOf(left, UPLOAD_PART - inPart)
                out!!.write(source, n)
                inPart += n; total += n; left -= n
                if (inPart == UPLOAD_PART) finishPart()
            }
        }

        private fun finishPart() {
            val f = file ?: return
            out!!.close()
            val sha1 = hashing!!.hash.hex()
            out = null; hashing = null; file = null
            try { onPart(f, sha1) } finally { f.delete() }
        }

        override fun flush() {}
        override fun timeout() = okio.Timeout.NONE
        override fun close() { if (inPart > 0) finishPart() }
    }

    companion object {
        /** 5 GB: the limit of b2_copy_file and of single uploads. */
        const val MAX_SINGLE = 5_000_000_000L
        /** 10 GB: the largest file the app uploads (the owner's limit, 2026-12-31). Over 5 GB goes in parts. */
        const val MAX_UPLOAD = 10_000_000_000L
        /** 200 MB parts: within B2's 5 MB to 5 GB, and small enough to keep one in the cache. */
        private const val UPLOAD_PART = 200_000_000L
        private const val PART = 1_000_000_000L
        private const val UPLOAD_TRIES = 3
        private val JSON: MediaType = "application/json".toMediaType()
        private val OCTET: MediaType = "application/octet-stream".toMediaType()

        val READ_CAPS = setOf("listFiles", "readFiles", "shareFiles")
        val WRITE_CAPS = setOf("writeFiles", "deleteFiles")

        /**
         * Capabilities that manage keys or delete buckets; the app refuses such keys. A key made
         * on the Application Keys page for one bucket with Read and Write also gets writeBuckets
         * and bypassGovernance (owner's screen, 2027-01-01); limited to that one bucket they are
         * accepted, since the page offers no key without them.
         */
        val DANGEROUS_CAPS = setOf(
            "writeKeys", "deleteKeys", "listKeys",
            "deleteBuckets",
        )

        /** Normalizes the folder from temperatio to "" or "a/b/". Returns null when it is not a valid folder. */
        fun normalizePrefix(raw: String): String? {
            val p = raw.trim().trim('/')
            if (p.isEmpty()) return ""
            if (p.contains('\\') || p.contains('\u0000')) return null
            if (p.split("/").any { it.isEmpty() || it == "." || it == ".." }) return null
            return "$p/"
        }

        /** Percent-encodes a file name for B2 headers and URLs, keeping "/". */
        fun encodeB2Name(name: String): String =
            name.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    }
}

/**
 * Sends [inner] and then its SHA-1 as 40 hex digits, so the whole file is
 * never held in memory and B2 still checks the content.
 */
private class Sha1AtEndBody(private val inner: RequestBody) : RequestBody() {
    override fun contentType(): MediaType? = inner.contentType() ?: "b2/x-auto".toMediaType()
    override fun contentLength(): Long = inner.contentLength() + 40

    override fun writeTo(sink: BufferedSink) {
        val expected = inner.contentLength()
        var written = 0L
        val hashing = HashingSink.sha1(blackholeSink())
        val tee = object : ForwardingSink(hashing) {
            override fun write(source: Buffer, byteCount: Long) {
                val copy = Buffer()
                source.copyTo(copy, 0, byteCount)
                sink.write(copy, byteCount)
                written += byteCount
                super.write(source, byteCount)
            }
        }.buffer()
        inner.writeTo(tee)
        tee.flush()
        if (written != expected) throw IOException("upload body was $written bytes, expected $expected")
        sink.writeUtf8(hashing.hash.hex())
    }
}
