package dev.nguekwang.unitas.data.settings

import android.content.Context

/** Keeps the GitHub token encrypted ([KeystoreText]). The token is never shown again after it is saved. */
class GitHubTokenStore(context: Context) {
    private val box = KeystoreText(context, alias = "fons_github_token", pref = "github_token")

    fun hasStored(): Boolean = box.hasStored()

    fun get(): String? = box.get()

    fun set(token: String) = box.set(token.trim())

    fun forget() = box.forget()
}
