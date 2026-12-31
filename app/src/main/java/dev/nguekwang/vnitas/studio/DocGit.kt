package dev.nguekwang.vnitas.studio

import android.content.Context
import dev.nguekwang.vnitas.data.api.ApiJson
import dev.nguekwang.vnitas.data.api.GitHub
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/**
 * Where a document lives on GitHub. The phone keeps the working copy (studio/doc/{name}); this
 * says which repository and path it goes to, and [base], the branch that pull requests go into.
 *
 * [known] holds the blob ids of the file that this phone has seen or sent: if GitHub's copy is
 * one of them, nobody else has changed it.
 */
@Serializable
data class DocLink(
    val repo: String,
    val path: String,
    val base: String,
    val known: List<String> = emptyList(),
)

/** The links of every document, kept beside the documents (outside the folder, so it is not listed). */
class DocLinks(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "studio/doc-links.json"))
    private val ser = MapSerializer(String.serializer(), DocLink.serializer())

    @Synchronized
    fun all(): Map<String, DocLink> =
        runCatching { ApiJson.decodeFromString(ser, file.readText()) }.getOrDefault(emptyMap())

    fun get(name: String): DocLink? = all()[name]

    @Synchronized
    fun set(name: String, link: DocLink?) {
        val m = all().toMutableMap()
        if (link == null) m.remove(name) else m[name] = link
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(ApiJson.encodeToString(ser, m))
        tmp.renameTo(file)
    }

    @Synchronized
    fun rename(from: String, to: String) {
        val l = get(from) ?: return
        set(from, null)
        set(to, l)
    }
}

/** What happened when a document was sent. */
sealed interface SendResult {
    /** Sent: [pull] is the pull request from the edits branch. [same] when GitHub already had this text. */
    data class Sent(val pull: Int, val url: String, val same: Boolean = false) : SendResult
    /** GitHub's copy was changed elsewhere since this phone last saw it. */
    data class Changed(val theirs: String) : SendResult
}

/**
 * Sending documents to GitHub (the owner's way, 2026-12-31). Nothing is written to the default
 * branch directly. Every send is a commit on one branch, [EDITS], which first takes in the latest
 * default branch; then there is one pull request from [EDITS] into the default branch, opened if
 * none is open. The repository's checks and preview run on it, and the owner merges it on GitHub.
 */
class DocGit(private val gh: GitHub, private val links: DocLinks) {

    /**
     * Sends [text] of the document [name]. When GitHub's copy changed elsewhere, returns
     * [SendResult.Changed] and sends nothing, unless [overwrite].
     */
    suspend fun send(name: String, text: String, overwrite: Boolean = false): SendResult {
        val link = links.get(name) ?: error("not linked")
        val mine = GitHub.blobSha(text)
        prepare(link)
        val theirs = gh.file(link.repo, link.path, EDITS)
        if (theirs != null && theirs.sha == mine) {
            remember(name, link, mine)
            val pr = pull(link)
            return SendResult.Sent(pr.number, pr.url, same = true)
        }
        if (theirs != null && theirs.sha !in link.known && !overwrite) return SendResult.Changed(theirs.text)
        val verb = if (theirs == null) "Add" else "Update"
        val sha = gh.put(link.repo, link.path, text, "$verb ${link.path}", EDITS, theirs?.sha)
        remember(name, link, theirs?.sha, sha)
        val pr = pull(link)
        return SendResult.Sent(pr.number, pr.url)
    }

    /** Makes sure [EDITS] exists and has everything of the default branch in it. */
    private suspend fun prepare(link: DocLink) {
        if (gh.ref(link.repo, EDITS) == null) {
            gh.createBranch(link.repo, EDITS, gh.head(link.repo, link.base))
        } else {
            gh.merge(link.repo, base = EDITS, head = link.base)
        }
    }

    /** The open pull request from [EDITS] into the default branch, opened when there is none. */
    private suspend fun pull(link: DocLink) =
        gh.openPull(link.repo, EDITS, link.base)
            ?: gh.createPull(link.repo, EDITS, link.base, "Edits from VNITAS-mobile", "Documents written in VNITAS-mobile. Each save is a commit on the edits branch.")

    private fun remember(name: String, link: DocLink, vararg shas: String?) {
        links.set(name, link.copy(known = (link.known + shas.filterNotNull()).distinct().takeLast(KEEP)))
    }

    /**
     * GitHub's newer copy of [name], when this phone's copy is unchanged since it was last sent or
     * read and GitHub has a text this phone has not seen (on [EDITS], or else the default branch).
     * Null otherwise, also on any network trouble.
     */
    suspend fun newer(name: String, local: String): String? = runCatching {
        val link = links.get(name) ?: return null
        if (GitHub.blobSha(local) !in link.known) return null
        val candidates = listOfNotNull(gh.file(link.repo, link.path, EDITS), gh.file(link.repo, link.path, link.base))
        val theirs = candidates.firstOrNull { it.sha !in link.known } ?: return null
        remember(name, link, theirs.sha)
        theirs.text
    }.getOrNull()

    /** Remembers [text] as seen (after GitHub's copy was taken into the phone). */
    fun markSeen(name: String, text: String) {
        val link = links.get(name) ?: return
        remember(name, link, GitHub.blobSha(text))
    }

    companion object {
        private const val KEEP = 30
        /** The one branch every document is committed to; pull requests go from here into the default branch. */
        const val EDITS = "edits"
    }
}
