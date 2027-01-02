package dev.nguekwang.vnitas.studio

import dev.nguekwang.vnitas.data.api.GitHub
import dev.nguekwang.vnitas.data.api.GitHubException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Base64

/** A small fake of GitHub's contents, refs and pulls API: one repository, files per branch. */
private class FakeGitHub : Dispatcher() {
    val branches = mutableMapOf("main" to mutableMapOf<String, String>()) // branch -> path -> text
    val pulls = mutableMapOf<Int, Pair<String, String>>() // number -> head branch to state
    val calls = mutableListOf<String>()
    var merges = 0
    /** Files changed on edits by the app; a merge from main leaves them. */
    val edited = mutableSetOf<String>()
    val conflictFiles = mutableSetOf<String>()
    var auth: String? = null

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()
    private fun b64(s: String) = Base64.getMimeEncoder().encodeToString(s.toByteArray())

    override fun dispatch(request: RecordedRequest): MockResponse {
        auth = request.headers["Authorization"]
        val url = request.url
        val path = url.encodedPath
        calls += "${request.method} $path"
        val prefix = "/repos/me/notes/"
        if (path == "/user") return json(200, """{"login":"me"}""")
        if (path == "/user/repos") return json(200, """[{"full_name":"me/notes","default_branch":"main","private":false,"permissions":{"push":true}},{"full_name":"x/ro","default_branch":"main","permissions":{"push":false}}]""")
        if (!path.startsWith(prefix)) return json(404, """{"message":"Not Found"}""")
        val rest = path.removePrefix(prefix)
        if (rest.startsWith("contents")) {
            val file = url.pathSegments.drop(4).joinToString("/")
            val body = request.body?.utf8()?.let { Json.parseToJsonElement(it).jsonObject }
            val ref = url.queryParameter("ref") ?: body?.get("branch")?.jsonPrimitive?.content ?: "main"
            val files = branches[ref] ?: return json(404, """{"message":"No ref"}""")
            when (request.method) {
                "GET" -> {
                    if (request.headers["Accept"] == "application/vnd.github.raw+json") return files[file]?.let { json(200, it) } ?: json(404, """{"message":"Not Found"}""")
                    files[file]?.let { return json(200, """{"type":"file","name":"${file.substringAfterLast('/')}","path":"$file","sha":"${GitHub.blobSha(it)}","content":"${b64(it).replace("\r\n", "\\n")}"}""") }
                    val children = files.keys.filter { file.isEmpty() || it.startsWith("$file/") }
                        .map { it.removePrefix(if (file.isEmpty()) "" else "$file/") }
                    if (children.isEmpty()) return json(404, """{"message":"Not Found"}""")
                    val entries = children.map { it.substringBefore('/') to ('/' in it) }.distinct().joinToString(",") { (n, dir) ->
                        val p = if (file.isEmpty()) n else "$file/$n"
                        """{"type":"${if (dir) "dir" else "file"}","name":"$n","path":"$p","sha":"${if (dir) "d" else GitHub.blobSha(files[p]!!)}"}"""
                    }
                    return json(200, "[$entries]")
                }
                "PUT" -> {
                    val current = files[file]?.let { GitHub.blobSha(it) }
                    val given = body!!["sha"]?.jsonPrimitive?.content
                    if (current != given) return json(409, """{"message":"sha mismatch"}""")
                    val text = String(Base64.getDecoder().decode(body["content"]!!.jsonPrimitive.content))
                    files[file] = text
                    if (ref == "edits") edited += file
                    return json(200, """{"content":{"sha":"${GitHub.blobSha(text)}"}}""")
                }
            }
        }
        if (rest.startsWith("git/ref/heads/")) {
            val b = rest.removePrefix("git/ref/heads/")
            if (b !in branches) return json(404, """{"message":"Not Found"}""")
            return json(200, """{"object":{"sha":"c-$b"}}""")
        }
        if (rest == "git/refs") {
            val ref = Json.parseToJsonElement(request.body!!.utf8()).jsonObject["ref"]!!.jsonPrimitive.content.removePrefix("refs/heads/")
            branches[ref] = branches["main"]!!.toMutableMap()
            return json(201, "{}")
        }
        if (rest == "merges") {
            val o = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
            val base = branches[o["base"]!!.jsonPrimitive.content]!!
            val head = branches[o["head"]!!.jsonPrimitive.content]!!
            merges++
            // A file both sides changed differently is a conflict; otherwise the head's files come in.
            for ((k, v) in head) {
                if (k in conflictFiles && base[k] != v) return json(409, """{"message":"Merge conflict"}""")
                if (k !in edited) base[k] = v
            }
            return json(201, "{}")
        }
        if (rest == "pulls" && request.method == "GET") {
            val open = pulls.filter { it.value.second == "open" && "me:" + it.value.first == url.queryParameter("head") }
            return json(200, "[" + open.keys.joinToString(",") { """{"number":$it,"html_url":"u$it","state":"open"}""" } + "]")
        }
        if (rest == "pulls") {
            val head = Json.parseToJsonElement(request.body!!.utf8()).jsonObject["head"]!!.jsonPrimitive.content
            val n = pulls.size + 1
            pulls[n] = head to "open"
            return json(201, """{"number":$n,"html_url":"https://github.com/me/notes/pull/$n","state":"open"}""")
        }
        return json(404, """{"message":"Not Found"}""")
    }

    /** Merges pull [n] into main. */
    fun merge(n: Int) {
        val head = pulls[n]!!.first
        branches["main"]!!.putAll(branches[head]!!)
        edited.clear()
        pulls[n] = head to "closed"
    }
}

class DocGitTest {
    private lateinit var server: MockWebServer
    private val fake = FakeGitHub()
    private lateinit var gh: GitHub
    private lateinit var links: DocLinks
    private var token: String? = "t0k"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = fake
        server.start()
        gh = GitHub(OkHttpClient(), token = { token }, base = server.url("").toString().trimEnd('/'))
        links = DocLinks(java.io.File.createTempFile("links", ".json").apply { delete() })
    }

    @After fun tearDown() = server.close()

    @Test fun blobShaMatchesGit() {
        // `printf 'hello\n' | git hash-object --stdin`
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitHub.blobSha("hello\n"))
    }

    @Test fun reposAndFolders() = runTest {
        assertEquals("me", gh.login())
        assertEquals("Bearer t0k", fake.auth)
        assertEquals(listOf("me/notes"), gh.repos().map { it.fullName })
        fake.branches["main"]!!["blog/articles/web/a.md"] = "A"
        fake.branches["main"]!!["blog/articles/b.md"] = "B"
        val top = gh.list("me/notes", "blog/articles", "main")!!
        assertEquals(listOf("web" to true, "b.md" to false), top.map { it.name to it.dir })
        assertEquals("A", gh.file("me/notes", "blog/articles/web/a.md", "main")!!.text)
        assertNull(gh.file("me/notes", "nothing.md", "main"))
    }

    @Test fun downloadsAFileWhole() = runTest {
        fake.branches["main"]!!["img/a.png"] = "bytes"
        val dir = java.io.File.createTempFile("git", null).apply { delete() }
        val to = java.io.File(dir, "a.png")
        assertEquals(true, gh.download("me/notes", "img/a.png", to))
        assertEquals("bytes", to.readText())
        assertEquals(false, gh.download("me/notes", "img/none.png", java.io.File(dir, "b.png")))
        // Nothing else is left beside it.
        assertEquals(listOf("a.png"), dir.list()!!.toList())
    }

    @Test fun noToken() = runTest {
        token = null
        try { gh.login(); fail() } catch (e: GitHub.NoTokenException) {}
    }

    @Test fun everySendIsACommitOnEditsWithOnePullRequest() = runTest {
        val git = DocGit(gh, links)
        fake.branches["main"]!!["blog/articles/web/old.md"] = "old"
        links.set("note.md", DocLink("me/notes", "blog/articles/web/note.md", "main"))
        val first = git.send("note.md", "# One") as SendResult.Sent
        assertEquals(1, first.pull)
        // Nothing went to main directly; edits was made from main.
        assertNull(fake.branches["main"]!!["blog/articles/web/note.md"])
        assertEquals("# One", fake.branches["edits"]!!["blog/articles/web/note.md"])
        assertEquals("old", fake.branches["edits"]!!["blog/articles/web/old.md"])
        assertEquals("edits", fake.pulls[1]!!.first)

        // Someone changes main: the next send first takes main into edits, and reuses the open pull request.
        fake.branches["main"]!!["blog/articles/web/other.md"] = "other"
        links.set("b.md", DocLink("me/notes", "blog/articles/b.md", "main"))
        val second = git.send("b.md", "B") as SendResult.Sent
        assertEquals(1, second.pull)
        assertEquals(1, fake.pulls.size)
        assertEquals("other", fake.branches["edits"]!!["blog/articles/web/other.md"])
        assertEquals("# One", fake.branches["edits"]!!["blog/articles/web/note.md"])
        assertEquals(1, fake.merges)

        // The same note again is a new commit on edits.
        git.send("note.md", "# Two")
        assertEquals("# Two", fake.branches["edits"]!!["blog/articles/web/note.md"])

        // After the merge, a new send opens a new pull request from edits and is not taken for someone else's change.
        fake.merge(1)
        val third = git.send("note.md", "# Three") as SendResult.Sent
        assertEquals(2, third.pull)
        assertEquals("edits", fake.pulls[2]!!.first)
    }

    @Test fun sameTextSendsNothing() = runTest {
        val git = DocGit(gh, links)
        links.set("a.md", DocLink("me/notes", "a.md", "main"))
        git.send("a.md", "x")
        val again = git.send("a.md", "x") as SendResult.Sent
        assertTrue(again.same)
    }

    @Test fun conflictBetweenMainAndEditsIsExplained() = runTest {
        val git = DocGit(gh, links)
        links.set("a.md", DocLink("me/notes", "a.md", "main"))
        git.send("a.md", "mine")
        fake.branches["main"]!!["a.md"] = "someone else's"
        fake.conflictFiles += "a.md"
        try {
            git.send("a.md", "mine 2")
            fail()
        } catch (e: dev.nguekwang.vnitas.core.UserError) {
            assertTrue(e.message!!.contains("Merge them on GitHub"))
        }
    }

    @Test fun changedElsewhereAsksFirst() = runTest {
        val git = DocGit(gh, links)
        fake.branches["main"]!!["a.md"] = "theirs"
        links.set("a.md", DocLink("me/notes", "a.md", "main", known = listOf(GitHub.blobSha("old"))))
        val r = git.send("a.md", "mine")
        assertEquals(SendResult.Changed("theirs"), r)
        assertTrue(fake.pulls.isEmpty())
        val forced = git.send("a.md", "mine", overwrite = true) as SendResult.Sent
        assertEquals(1, forced.pull)
        assertEquals("mine", fake.branches["edits"]!!["a.md"])
    }

    @Test fun newerCopyIsTakenOnlyWhenThePhoneHasNotChanged() = runTest {
        val git = DocGit(gh, links)
        fake.branches["main"]!!["a.md"] = "v2"
        links.set("a.md", DocLink("me/notes", "a.md", "main", known = listOf(GitHub.blobSha("v1"))))
        assertNull(git.newer("a.md", "edited on the phone"))
        assertEquals("v2", git.newer("a.md", "v1"))
        // Seen now: no second time.
        assertNull(git.newer("a.md", "v2"))
    }

    @Test fun refusedCallsSayWhy() = runTest {
        fake.branches["main"]!!["a.md"] = "x"
        try {
            gh.put("me/notes", "a.md", "y", "m", "main", sha = "wrong")
            fail()
        } catch (e: GitHubException) {
            assertEquals(409, e.status)
        }
    }
}
