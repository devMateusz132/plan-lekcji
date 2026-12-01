package pl.planlekcji.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseTest {

    private fun release(tag: String = "v0.5.0", draft: Boolean = false, pre: Boolean = false, url: String = "https://github.com/o/r/releases/download/v0.5.0/plan-lekcji-0.5.0.apk") = """
        {"tag_name":"$tag","name":"Plan Lekcji $tag","draft":$draft,"prerelease":$pre,
         "html_url":"https://github.com/o/r/releases/tag/$tag","body":"- poprawki\n",
         "assets":[{"name":"notes.txt","browser_download_url":"https://github.com/o/r/notes.txt","size":10},
                   {"name":"plan-lekcji-0.5.0.apk","browser_download_url":"$url","size":12345}]}
    """.trimIndent()

    @Test
    fun `latest release with apk is parsed`() {
        val parsed = GitHubReleases.parseLatest(release())!!
        assertEquals("0.5.0", parsed.version)
        assertEquals("- poprawki", parsed.notes)
        assertEquals(12345L, parsed.apkSize)
        assertTrue(parsed.apkUrl.endsWith(".apk"))
    }

    @Test
    fun `drafts, prereleases, missing apk and foreign hosts are ignored`() {
        assertNull(GitHubReleases.parseLatest(release(draft = true)))
        assertNull(GitHubReleases.parseLatest(release(pre = true)))
        assertNull(GitHubReleases.parseLatest(release(url = "https://evil.example.com/x.apk")))
        assertNull(GitHubReleases.parseLatest(release(url = "http://github.com/o/r/x.apk")))
        assertNull(GitHubReleases.parseLatest("""{"tag_name":"v1.0.0","assets":[]}"""))
    }

    @Test
    fun `trusted hosts`() {
        assertTrue(GitHubReleases.isTrustedUrl("https://objects.githubusercontent.com/github-production-release-asset/1?x=1"))
        assertFalse(GitHubReleases.isTrustedUrl("https://github.com.evil.com/x.apk"))
    }

    @Test
    fun `version comparison is numeric`() {
        assertTrue(AppVersion.isNewer("0.10.0", "0.9.9"))
        assertTrue(AppVersion.isNewer("v1.0.0", "0.4.0-debug"))
        assertTrue(AppVersion.isNewer("0.4.1", "0.4"))
        assertFalse(AppVersion.isNewer("0.4.0", "0.4.0"))
        assertFalse(AppVersion.isNewer("0.3.9", "0.4.0"))
        assertEquals("1.2.3", AppVersion.normalize("v1.2.3-rc1"))
    }
}
