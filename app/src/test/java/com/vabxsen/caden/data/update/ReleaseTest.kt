package com.vabxsen.caden.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private val hash = "6baaf23de7b3cc588a958cbf51beb0ee92e3c6c29759b6185209521480a87058"
    private val url = "https://github.com/vabxsen/caden/releases/download/v1.0.3/caden-1.0.3.apk"

    private fun answer(
        tag: String = "v1.0.3",
        name: String = "caden-1.0.3.apk",
        size: Long = 3684063,
        digest: String? = "sha256:$hash",
        address: String = url,
    ) = """{"tag_name":"$tag","draft":false,"assets":[{"name":"notes.txt","size":1,"browser_download_url":"x"},""" +
        """{"name":"$name","size":$size,"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$address"}]}"""

    @Test
    fun readsTheReleaseAndItsApk() {
        assertEquals(Release("1.0.3", url, hash), parseRelease(answer()))
    }

    @Test
    fun refusesAReleaseItCannotCheckOrInstall() {
        assertNull(parseRelease(answer(digest = null)))
        assertNull(parseRelease(answer(digest = "md5:123")))
        assertNull(parseRelease(answer(name = "caden.zip")))
        assertNull(parseRelease(answer(tag = "nightly/../x")))
        assertNull(parseRelease(answer(size = 0)))
        assertNull(parseRelease(answer(size = MAX_APK_BYTES + 1)))
        assertNull(parseRelease(answer(address = "https://example.com/caden.apk")))
        assertNull(parseRelease("""{"message":"Not Found"}"""))
        assertNull(parseRelease("<html>"))
    }

    @Test
    fun findsTheVersionWithoutTheApi() {
        val page = "https://github.com/vabxsen/caden/releases"
        assertEquals("1.0.4", versionFromPage("$page/tag/v1.0.4"))
        assertNull(versionFromPage(page))
        assertNull(versionFromPage("$page/tag/v1.0.4/../../x"))
        assertNull(versionFromPage("https://github.com/someone/else/releases/tag/v9.0"))
        assertEquals(Release("1.0.3", url, null), releaseByName("1.0.3"))
    }

    @Test
    fun comparesVersionsNumberByNumber() {
        assertTrue(isNewer("1.0.4", "1.0.3"))
        assertTrue(isNewer("1.0.10", "1.0.9"))
        assertTrue(isNewer("1.1", "1.0.9"))
        assertTrue(isNewer("2.0.0", "1.9.9"))
        assertFalse(isNewer("1.0.3", "1.0.3"))
        assertFalse(isNewer("1.0", "1.0.0"))
        assertFalse(isNewer("1.0.2", "1.0.3"))
    }

    @Test
    fun onlyGitHubOverHttpsIsAllowed() {
        assertTrue(isGitHubAddress(url))
        assertTrue(isGitHubAddress("https://api.github.com/repos"))
        assertTrue(isGitHubAddress("https://release-assets.githubusercontent.com/a?b=c"))
        assertFalse(isGitHubAddress("http://github.com/a"))
        assertFalse(isGitHubAddress("https://github.com.example.com/a"))
        assertFalse(isGitHubAddress("https://github.com@example.com/a"))
        assertFalse(isGitHubAddress("https://evilgithubusercontent.com/a"))
        assertFalse(isGitHubAddress("file:///data/a"))
        assertFalse(isGitHubAddress("not an address"))
    }
}
