package com.vabxsen.caden.data.update

import java.net.URI
import java.net.URISyntaxException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A published version of Caden: its number, and where its APK is, how big it is and its SHA-256 (lower-case hex). */
data class Release(val version: String, val url: String, val sizeBytes: Long, val sha256: String)

@Serializable
private class GitHubRelease(@SerialName("tag_name") val tag: String, val assets: List<GitHubAsset> = emptyList())

@Serializable
private class GitHubAsset(
    val name: String,
    val size: Long,
    val digest: String? = null,
    @SerialName("browser_download_url") val url: String,
)

private val json = Json { ignoreUnknownKeys = true }
private val versionPattern = Regex("""\d{1,6}(\.\d{1,6}){0,3}""")
private val sha256Pattern = Regex("""[0-9a-f]{64}""")
private const val DIGEST_PREFIX = "sha256:"

/** No Caden APK is anywhere near this big (the target is under 10 MB), so a larger one isn't downloaded. */
internal const val MAX_APK_BYTES = 100L * 1024 * 1024

/**
 * Reads GitHub's answer about the newest release. Null if it isn't one Caden can install: no version number, no APK,
 * no SHA-256 to check the download against, or an address outside GitHub.
 */
internal fun parseRelease(text: String): Release? {
    val release = try {
        json.decodeFromString<GitHubRelease>(text)
    } catch (_: SerializationException) {
        return null
    }
    val version = release.tag.removePrefix("v").takeIf(versionPattern::matches) ?: return null
    val apk = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: return null
    val sha256 = apk.digest?.lowercase()?.takeIf { it.startsWith(DIGEST_PREFIX) }?.removePrefix(DIGEST_PREFIX)
        ?.takeIf(sha256Pattern::matches) ?: return null
    if (apk.size !in 1..MAX_APK_BYTES || !isGitHubAddress(apk.url)) return null
    return Release(version, apk.url, apk.size, sha256)
}

/** Whether [version] is newer than [installed], number by number ("1.0.10" is newer than "1.0.9"). */
internal fun isNewer(version: String, installed: String): Boolean {
    val new = version.split('.').map { it.toIntOrNull() ?: 0 }
    val old = installed.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(new.size, old.size)) {
        val difference = new.getOrElse(i) { 0 }.compareTo(old.getOrElse(i) { 0 })
        if (difference != 0) return difference > 0
    }
    return false
}

/** The only places the updater may connect to, redirects included: GitHub, over HTTPS. */
internal fun isGitHubAddress(address: String): Boolean {
    val uri = try {
        URI(address)
    } catch (_: URISyntaxException) {
        return false
    }
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null && uri.port == -1 &&
        (host == "github.com" || host == "api.github.com" || host.endsWith(".githubusercontent.com"))
}
