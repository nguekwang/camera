package dev.nguekwang.vnitas.data

import dev.nguekwang.vnitas.core.ApiException
import dev.nguekwang.vnitas.data.api.B2Credentials
import dev.nguekwang.vnitas.data.api.B2Direct
import dev.nguekwang.vnitas.data.api.FolderReq
import dev.nguekwang.vnitas.data.api.IdReq
import dev.nguekwang.vnitas.data.api.RenameReq
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.security.MessageDigest

/** A small fake of the B2 native API, enough for the client's calls. */
private class FakeB2(val base: () -> String) : Dispatcher() {
    var capabilities = listOf("listFiles", "readFiles", "shareFiles", "writeFiles", "deleteFiles")
    var buckets: String = """[{"id":"bk1","name":"media"}]"""
    var namePrefix: String? = null
    var accountId = "acct"
    val files = sortedMapOf<String, Pair<String, Long>>() // name -> (id, size)
    var nextId = 100
    val ops = mutableListOf<String>()
    var expireOnce = false
    var lastUploadBody: ByteArray? = null
    var lastUploadHeaders: okhttp3.Headers? = null
    var authorizeCount = 0
    /** When set, b2_authorize_account answers with this body as it is. */
    var authorizeBody: String? = null

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()
    private fun file(name: String) = files.getValue(name).let { (id, size) ->
        """{"fileId":"$id","fileName":"$name","contentLength":$size,"contentType":"audio/mpeg","contentSha1":"abc","action":"upload","uploadTimestamp":5,"fileInfo":{}}"""
    }
    private fun byId(id: String) = files.entries.firstOrNull { it.value.first == id }?.key

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        val op = path.substringAfterLast('/')
        ops += op
        if (path.startsWith("/upload")) {
            lastUploadBody = request.body?.toByteArray()
            lastUploadHeaders = request.headers
            val name = java.net.URLDecoder.decode(request.headers["X-Bz-File-Name"]!!, "UTF-8")
            files[name] = "f${nextId++}" to (lastUploadBody!!.size - 40).toLong()
            return json(200, file(name))
        }
        if (op == "b2_authorize_account") {
            authorizeCount++
            authorizeBody?.let { return json(200, it.replace("BASE", base())) }
            val prefix = namePrefix?.let { "\"$it\"" } ?: "null"
            val caps = capabilities.joinToString(",") { "\"$it\"" }
            return json(200, """{"accountId":"$accountId","authorizationToken":"acc$authorizeCount","apiInfo":{"storageApi":{"apiUrl":"${base()}","downloadUrl":"${base()}","allowed":{"buckets":$buckets,"capabilities":[$caps],"namePrefix":$prefix}}}}""")
        }
        if (expireOnce) {
            expireOnce = false
            return json(401, """{"status":401,"code":"expired_auth_token","message":"x"}""")
        }
        val body = request.body?.utf8()?.takeIf { it.isNotEmpty() }?.let { Json.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap())
        fun s(k: String) = body[k]?.jsonPrimitive?.content
        return when (op) {
            "b2_list_file_names" -> {
                val prefix = s("prefix").orEmpty()
                val start = s("startFileName")
                val max = body["maxFileCount"]!!.jsonPrimitive.int
                val names = files.keys.filter { it.startsWith(prefix) && (start == null || it >= start) }
                val page = names.take(max)
                val next = names.getOrNull(max)?.let { "\"$it\"" } ?: "null"
                json(200, """{"files":[${page.joinToString(",") { file(it) }}],"nextFileName":$next}""")
            }
            "b2_get_file_info" -> byId(s("fileId")!!)?.let { json(200, file(it)) } ?: json(404, """{"code":"file_not_present","message":"x"}""")
            "b2_get_download_authorization" -> json(200, """{"authorizationToken":"dl-${s("fileNamePrefix")}"}""")
            "b2_copy_file" -> {
                val src = byId(s("sourceFileId")!!)!!
                files[s("fileName")!!] = "f${nextId++}" to files.getValue(src).second
                json(200, file(s("fileName")!!))
            }
            "b2_delete_file_version" -> {
                files.remove(s("fileName"))
                json(200, "{}")
            }
            "b2_get_upload_url" -> json(200, """{"uploadUrl":"${base()}/upload/1","authorizationToken":"up"}""")
            else -> json(400, """{"code":"bad_request","message":"$op"}""")
        }
    }
}

class B2DirectTest {
    private lateinit var server: MockWebServer
    private lateinit var fake: FakeB2

    @Before fun setUp() {
        server = MockWebServer()
        fake = FakeB2 { server.url("").toString().trimEnd('/') }
        server.dispatcher = fake
        server.start()
    }

    @After fun tearDown() = server.close()

    private fun client(prefix: String = "", keyId: String = "key1") = B2Direct(
        OkHttpClient(),
        credentials = { B2Credentials(keyId, "secret", "media", prefix) },
        authBase = server.url("").toString().trimEnd('/'),
        pause = {},
        requireHttps = false,
    )

    private suspend fun expectError(status: Int, block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            assertEquals(e.message, status, e.status)
            return e
        }
        fail("expected HTTP $status")
        throw AssertionError()
    }

    @Test fun refusesKeysThatAreNotLimitedToTheBucket() = runTest {
        fake.buckets = "null"
        expectError(401) { client().info() }
        fake.buckets = """[{"id":"x","name":"other"}]"""
        expectError(401) { client().info() }
    }

    @Test fun saysWhenTheKeyHasNoStorageAccess() = runTest {
        fake.authorizeBody = """{"accountId":"acct","authorizationToken":"t","apiInfo":{"groupsApi":{}}}"""
        val e = expectError(401) { client().info() }
        assertTrue(e.message, e.message!!.contains("Create a B2 key limited to the bucket media"))
    }

    @Test fun readsAnAnswerWithoutAllowed() = runTest {
        // Limits straight in storageApi, as older answers had them.
        fake.authorizeBody = """{"accountId":"acct","authorizationToken":"t","apiInfo":{"storageApi":{"apiUrl":"BASE","downloadUrl":"BASE",""" +
            """"bucketId":"bk1","bucketName":"media","namePrefix":null,"capabilities":["listFiles","readFiles","shareFiles"]}}}"""
        val info = client().info()
        assertEquals("media", info.bucket)
        assertEquals("read", info.role)
    }

    @Test fun refusesMasterKeyAndAdminCapabilities() = runTest {
        expectError(401) { client(keyId = "acct").info() }
        fake.capabilities = fake.capabilities + "writeKeys"
        expectError(401) { client().info() }
    }

    @Test fun infoShowsBucketAndRole() = runTest {
        val info = client().info()
        assertEquals("media", info.bucket)
        assertEquals("write", info.role)
        fake.capabilities = listOf("listFiles", "readFiles", "shareFiles")
        assertEquals("read", client().info().role)
        fake.capabilities = listOf("listFiles", "readFiles")
        expectError(401) { client().info() }
    }

    @Test fun staysInsideTheKeysFolder() = runTest {
        fake.namePrefix = "media/"
        fake.files["media/a.mp3"] = "f1" to 3L
        fake.files["other/b.mp3"] = "f2" to 3L
        val c = client()
        val list = c.list()
        assertEquals(listOf("a.mp3"), list.files.map { it.name })
        assertEquals("dl-media/", c.downloadToken().token)
        assertTrue(c.downloadToken().baseUrl.endsWith("/file/media/media/"))
        // A file outside the folder is not found by id either.
        expectError(404) { c.file("f2") }
        // A folder setting outside the key's folder is refused.
        expectError(401) { client(prefix = "other").info() }
    }

    @Test fun rejectsBadNames() = runTest {
        val c = client()
        expectError(400) { c.list(prefix = "../x/") }
        expectError(400) { c.upload("a/../b.mp3", "x".toByteArray().toRequestBody()) }
        expectError(400) { c.rename(RenameReq("f1", "/abs.mp3")) }
    }

    @Test fun uploadSendsSha1AtTheEndAndRefusesOverwrite() = runTest {
        val c = client(prefix = "m")
        val data = "hello world".toByteArray()
        val dto = c.upload("a b/曲.mp3", data.toRequestBody())
        assertEquals("a b/曲.mp3", dto.name)
        val sent = fake.lastUploadBody!!
        val sha = MessageDigest.getInstance("SHA-1").digest(data).joinToString("") { "%02x".format(it) }
        assertEquals(String(data) + sha, String(sent))
        assertEquals("hex_digits_at_end", fake.lastUploadHeaders!!["X-Bz-Content-Sha1"])
        assertEquals("m/a%20b/%E6%9B%B2.mp3", fake.lastUploadHeaders!!["X-Bz-File-Name"])
        expectError(409) { c.upload("a b/曲.mp3", data.toRequestBody()) }
    }

    @Test fun renameCopiesThenDeletes() = runTest {
        fake.files["a.mp3"] = "f1" to 3L
        fake.files["b.mp3"] = "f2" to 3L
        val c = client()
        expectError(409) { c.rename(RenameReq("f1", "b.mp3")) }
        val moved = c.rename(RenameReq("f1", "dir/a.mp3"))
        assertEquals("dir/a.mp3", moved.name)
        assertEquals(setOf("b.mp3", "dir/a.mp3"), fake.files.keys)
        c.delete(IdReq("f2"))
        assertEquals(setOf("dir/a.mp3"), fake.files.keys)
        c.folder(FolderReq("new/"))
        assertTrue("new/.bzEmpty" in fake.files.keys)
    }

    @Test fun readOnlyKeyCannotWrite() = runTest {
        fake.capabilities = listOf("listFiles", "readFiles", "shareFiles")
        fake.files["a.mp3"] = "f1" to 3L
        val c = client()
        expectError(403) { c.delete(IdReq("f1")) }
        expectError(403) { c.upload("x.mp3", "x".toByteArray().toRequestBody()) }
        assertFalse(fake.ops.contains("b2_delete_file_version"))
    }

    @Test fun signsInAgainWhenTheTokenExpired() = runTest {
        val c = client()
        c.list()
        assertEquals(1, fake.authorizeCount)
        fake.expireOnce = true
        assertNull(c.list().next)
        assertEquals(2, fake.authorizeCount)
    }

    @Test fun normalizesFolders() {
        assertEquals("", B2Direct.normalizePrefix(" / "))
        assertEquals("a/b/", B2Direct.normalizePrefix("/a/b"))
        assertNull(B2Direct.normalizePrefix("a/../b"))
        assertNull(B2Direct.normalizePrefix("a//b"))
    }
}
