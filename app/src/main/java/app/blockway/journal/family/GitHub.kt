package app.blockway.journal.family

import app.blockway.journal.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import org.json.JSONObject

/**
 * Reads and writes the family files in the release repo through GitHub's API.
 * Reads of public files need no token; writes need a fine-grained token with Contents: read and write on that one repo.
 */
class GitHub(
    private val repo: String = BuildConfig.UPDATE_REPO,
    private val api: String = "https://api.github.com",
    private val raw: String = "https://raw.githubusercontent.com",
) {
    class Problem(message: String) : IOException(message)

    private fun open(url: String, token: String?, method: String = "GET", accept: String = "application/vnd.github+json"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 15_000; readTimeout = 30_000; useCaches = false
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "duggus-journal")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer ${token.trim()}")
        }

    private fun fail(c: HttpURLConnection, what: String): Nothing {
        val code = c.responseCode
        throw Problem(when (code) {
            401 -> "GitHub didn't accept the token. Check it, or make a new one."
            403 -> "The GitHub token can't write to $repo. Give it Contents: Read and write on that repo."
            404 -> "GitHub can't find $repo with this token. Check the token's repository access."
            409, 422 -> "Someone else changed $what at the same moment. Try again."
            else -> "GitHub answered $code for $what."
        })
    }

    private fun text(c: HttpURLConnection) = c.inputStream.bufferedReader().use { it.readText() }

    /** A file's text, straight from GitHub (fresh, not cached). Null if it doesn't exist yet. */
    fun read(path: String, token: String? = null): String? {
        val c = open("$api/repos/$repo/contents/$path?ref=main&t=${System.currentTimeMillis()}", token, accept = "application/vnd.github.raw+json")
        return when (c.responseCode) { 200 -> text(c); 404 -> null; else -> fail(c, path) }
    }

    /** A public file through the raw CDN, for when the API's hourly limit for phones without a token runs out. */
    fun readRaw(path: String): String? {
        val c = open("$raw/$repo/main/$path?t=${System.currentTimeMillis()}", null, accept = "*/*")
        return when (c.responseCode) { 200 -> text(c); 404 -> null; else -> fail(c, path) }
    }

    /** Fresh read, falling back to the raw CDN if the API refuses (rate limit) and no token was given. */
    fun readFresh(path: String, token: String? = null): String? = try { read(path, token) } catch (e: Problem) {
        if (token.isNullOrBlank()) readRaw(path) else throw e
    }

    private fun sha(path: String, token: String): String? {
        val c = open("$api/repos/$repo/contents/$path?ref=main&t=${System.currentTimeMillis()}", token)
        return when (c.responseCode) { 200 -> JSONObject(text(c)).optString("sha").ifBlank { null }; 404 -> null; else -> fail(c, path) }
    }

    /** Creates or replaces a file on main as one commit. Retries once if it changed underneath us. */
    fun write(path: String, content: String, token: String, message: String) {
        repeat(2) { attempt ->
            val body = JSONObject().put("message", message).put("branch", "main")
                .put("content", Base64.getEncoder().encodeToString(content.toByteArray()))
            sha(path, token)?.let { body.put("sha", it) }
            val c = open("$api/repos/$repo/contents/$path", token, "PUT")
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            when (c.responseCode) {
                200, 201 -> return
                409, 422 -> if (attempt == 1) fail(c, path)
                else -> fail(c, path)
            }
        }
    }

    /** Checks a token can write here, without changing anything. Returns null if fine, or what's wrong. */
    fun checkToken(token: String): String? = try {
        val c = open("$api/repos/$repo", token)
        if (c.responseCode != 200) fail(c, repo)
        val push = JSONObject(text(c)).optJSONObject("permissions")?.optBoolean("push") ?: false
        if (push) null else "The token can read $repo but not write to it. Give it Contents: Read and write."
    } catch (e: IOException) { e.message ?: "No internet?" }
}
