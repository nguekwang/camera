package dev.nguekwang.vnitas.data.api

import java.util.Base64
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.NoConnectionException
import dev.nguekwang.vnitas.core.UserError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException

/** A repository the token can reach. */
data class GhRepo(val fullName: String, val defaultBranch: String, val private: Boolean, val canPush: Boolean, val bytes: Long = 0)

/** One entry of a folder in a repository. */
data class GhEntry(val name: String, val path: String, val dir: Boolean, val sha: String)

/** A file's text and its Git blob id. */
data class GhFile(val text: String, val sha: String)

/** A pull request: its number, page and whether it is still open. */
data class GhPull(val number: Int, val url: String, val open: Boolean)

/**
 * The GitHub REST API, for documents (pictures, movies and sound go to B2). The token comes from
 * [token] on every call, so a new token in temperatio takes effect at once. [base] is replaced in tests.
 */
class GitHub(
    private val http: OkHttpClient,
    private val token: () -> String?,
    private val base: String = "https://api.github.com",
) {
    class NoTokenException : UserError("Enter the GitHub token in temperatio")

    /** The login of the token's owner: a cheap check that the token works. */
    suspend fun login(): String = try {
        obj(get(url("user")))!!["login"]!!.jsonPrimitive.content
    } catch (e: GitHubException) {
        // A refused token says what to do; any other answer here is GitHub's trouble, its 403 for too many calls too.
        if (e.status == 401 || e.status == 403 && !e.detail.contains("rate limit", ignoreCase = true)) throw e
        throw UserError(ErrorText.problem("GitHub", "${e.status}"), e)
    }

    /** Repositories the token can write to, most recently pushed first. */
    suspend fun repos(): List<GhRepo> {
        val out = mutableListOf<GhRepo>()
        for (page in 1..5) {
            val u = url("user/repos").newBuilder()
                .addQueryParameter("per_page", "100").addQueryParameter("page", "$page")
                .addQueryParameter("sort", "pushed").build()
            val arr = ApiJson.parseToJsonElement(get(u)!!) as JsonArray
            arr.map { it.jsonObject }.forEach { r ->
                out += GhRepo(
                    fullName = r.s("full_name")!!,
                    defaultBranch = r.s("default_branch") ?: "main",
                    private = r["private"]?.jsonPrimitive?.booleanOrNull ?: false,
                    canPush = r["permissions"]?.jsonObject?.get("push")?.jsonPrimitive?.booleanOrNull ?: false,
                    // In KB, and counted by GitHub now and then only.
                    bytes = (r["size"]?.jsonPrimitive?.longOrNull ?: 0) * 1024,
                )
            }
            if (arr.size < 100) break
        }
        return out.filter { it.canPush }
    }

    /** The folders and files directly in [path] ("" is the top), folders first. Null when there is no such folder. */
    suspend fun list(repo: String, path: String, ref: String? = null): List<GhEntry>? {
        val text = get(contents(repo, path, ref), allow404 = true) ?: return null
        val arr = ApiJson.parseToJsonElement(text) as? JsonArray ?: return null
        return arr.map { it.jsonObject }
            .filter { it.s("type") == "dir" || it.s("type") == "file" }
            .map { GhEntry(it.s("name")!!, it.s("path")!!, it.s("type") == "dir", it.s("sha")!!) }
            .sortedWith(compareBy({ !it.dir }, { it.name.lowercase() }))
    }

    /** The file at [path], or null when there is none. */
    suspend fun file(repo: String, path: String, ref: String? = null): GhFile? {
        val text = get(contents(repo, path, ref), allow404 = true) ?: return null
        val o = ApiJson.parseToJsonElement(text) as? JsonObject ?: return null
        if (o.s("type") != "file") return null
        val sha = o.s("sha")!!
        // Files over 1 MB come without content; read the blob instead.
        val b64 = o.s("content")?.takeIf { it.isNotEmpty() }
            ?: obj(get(url("repos/$repo/git/blobs/$sha")))!!.s("content").orEmpty()
        return GhFile(String(Base64.getMimeDecoder().decode(b64), Charsets.UTF_8), sha)
    }

    /** Saves the file at [path] (any kind, up to GitHub's 100 MB) as [to]. False when there is none. */
    suspend fun download(repo: String, path: String, to: File, ref: String? = null): Boolean = withContext(Dispatchers.IO) {
        val req = request(contents(repo, path, ref)).header("Accept", "application/vnd.github.raw+json").get().build()
        to.parentFile?.mkdirs()
        // Under another name until it is whole: two readers, or a broken connection, never leave half a file.
        val tmp = File.createTempFile("get", null, to.parentFile)
        try {
            http.newCall(req).execute().use { r ->
                if (r.code == 404) return@withContext false
                if (!r.isSuccessful) throw refused(r.code, r.body.string())
                tmp.outputStream().use { r.body.byteStream().copyTo(it) }
            }
            tmp.renameTo(to)
        } catch (e: IOException) {
            throw NoConnectionException("GitHub", e)
        } finally {
            tmp.delete()
        }
    }

    /** Writes [text] to [path] on [branch] as one commit. [sha] is the file's current blob, null for a new file. Returns the new blob id. */
    suspend fun put(repo: String, path: String, text: String, message: String, branch: String, sha: String?): String {
        val body = buildJsonObject {
            put("message", message)
            put("content", Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)))
            put("branch", branch)
            if (sha != null) put("sha", sha)
        }
        val o = obj(send("PUT", contents(repo, path, null), body))!!
        return o["content"]!!.jsonObject.s("sha")!!
    }

    /** The commit at the tip of [branch], or null when there is no such branch. */
    suspend fun ref(repo: String, branch: String): String? =
        obj(get(url("repos/$repo/git/ref/heads/" + branch.split('/').joinToString("/") { enc(it) }), allow404 = true))
            ?.get("object")?.jsonObject?.s("sha")

    /**
     * Merges [head] into [base] on GitHub (a merge commit, or nothing when [base] already has it).
     * A conflict is refused with 409.
     */
    suspend fun merge(repo: String, base: String, head: String) {
        try {
            send("POST", url("repos/$repo/merges"), buildJsonObject {
                put("base", base); put("head", head); put("commit_message", "Merge $head into $base")
            })
        } catch (e: GitHubException) {
            if (e.status == 409) throw UserError("$head and $base change the same lines. Merge them on GitHub first")
            throw e
        }
    }

    /** The open pull request from [head] (a branch of this repository) into [base], if there is one. */
    suspend fun openPull(repo: String, head: String, base: String): GhPull? {
        val u = url("repos/$repo/pulls").newBuilder()
            .addQueryParameter("state", "open")
            .addQueryParameter("head", repo.substringBefore('/') + ":" + head)
            .addQueryParameter("base", base).build()
        return (ApiJson.parseToJsonElement(get(u)!!) as JsonArray).firstOrNull()?.jsonObject?.pull()
    }

    /** The commit at the tip of [branch]. */
    suspend fun head(repo: String, branch: String): String =
        obj(get(url("repos/$repo/git/ref/heads/" + branch.split('/').joinToString("/") { enc(it) })))!!["object"]!!.jsonObject.s("sha")!!

    suspend fun createBranch(repo: String, branch: String, from: String) {
        send("POST", url("repos/$repo/git/refs"), buildJsonObject { put("ref", "refs/heads/$branch"); put("sha", from) })
    }

    suspend fun createPull(repo: String, head: String, base: String, title: String, body: String): GhPull {
        val o = obj(send("POST", url("repos/$repo/pulls"), buildJsonObject {
            put("title", title); put("head", head); put("base", base); put("body", body)
        }))!!
        return o.pull()
    }

    suspend fun pull(repo: String, number: Int): GhPull? = obj(get(url("repos/$repo/pulls/$number"), allow404 = true))?.pull()

    private fun JsonObject.pull() = GhPull(
        number = this["number"]!!.jsonPrimitive.intOrNull!!,
        url = s("html_url").orEmpty(),
        open = s("state") == "open",
    )

    // ---- plumbing ----

    private fun url(path: String): HttpUrl = "$base/$path".toHttpUrl()

    private fun contents(repo: String, path: String, ref: String?): HttpUrl {
        val b = url("repos/$repo/contents").newBuilder()
        path.split('/').filter { it.isNotEmpty() }.forEach { b.addPathSegment(it) }
        if (ref != null) b.addQueryParameter("ref", ref)
        return b.build()
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun request(u: HttpUrl): Request.Builder {
        val t = token()?.takeIf { it.isNotBlank() } ?: throw NoTokenException()
        val b = Request.Builder().url(u)
        try {
            b.header("Authorization", "Bearer $t")
        } catch (e: IllegalArgumentException) {
            // A character no token has, e.g. from a wrong paste: the same as a token GitHub refuses.
            throw GitHubException(401, "")
        }
        return b
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "VNITAS")
    }

    private suspend fun get(u: HttpUrl, allow404: Boolean = false): String? = exec(request(u).get().build(), allow404)

    private suspend fun send(method: String, u: HttpUrl, body: JsonObject): String? =
        exec(request(u).method(method, body.toString().toRequestBody(JSON)).build(), false)

    private suspend fun exec(req: Request, allow404: Boolean): String? = withContext(Dispatchers.IO) {
        val (code, text) = try {
            http.newCall(req).execute().use { it.code to it.body.string() }
        } catch (e: IOException) {
            throw NoConnectionException("GitHub", e)
        }
        if (code == 404 && allow404) return@withContext null
        if (code !in 200..299) throw refused(code, text)
        text
    }

    private fun refused(code: Int, text: String): GitHubException {
        val msg = runCatching { ApiJson.parseToJsonElement(text).jsonObject.s("message") }.getOrNull()
        return GitHubException(code, msg ?: "HTTP $code")
    }

    private fun obj(text: String?): JsonObject? = text?.let { ApiJson.parseToJsonElement(it).jsonObject }

    private fun JsonObject.s(k: String): String? = this[k]?.jsonPrimitive?.contentOrNull

    companion object {
        private val JSON = "application/json".toMediaType()

        /** Git's id of a file's content (the blob sha), to tell whether two copies are the same. */
        fun blobSha(text: String): String {
            val bytes = text.toByteArray(Charsets.UTF_8)
            return dev.nguekwang.vnitas.core.Hash.sha1Hex("blob ${bytes.size}\u0000".toByteArray(Charsets.US_ASCII), bytes)
        }
    }
}

/** A refused GitHub call. The text is GitHub's own, with what to do for the usual cases. */
class GitHubException(val status: Int, val detail: String) : UserError(
    when (status) {
        401 -> "The GitHub token is not valid. Check it in temperatio"
        403 -> "The GitHub token lacks a permission ($detail)"
        409 -> "The file changed on GitHub ($detail)"
        422 -> "GitHub refused the change ($detail)"
        else -> "GitHub error ($status): $detail"
    },
)
