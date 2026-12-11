package org.koitharu.kotatsu.core.util.ext

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UriTest {

    @Test
    fun offlinePageUrlsAreRecognised() {
        assertTrue("file+zip:///storage/emulated/0/manga/ch1.cbz#001.jpg".isOfflinePageUrl())
        assertTrue("file:///storage/emulated/0/manga/001.jpg".isOfflinePageUrl())
        assertTrue("cbz:///storage/ch1.cbz#001.jpg".isOfflinePageUrl())
        assertTrue("zip:///storage/ch1.zip#001.jpg".isOfflinePageUrl())
    }

    @Test
    fun sitePathsAreNot() {
        assertFalse("https://example.org/img/001.jpg".isOfflinePageUrl())
        assertFalse("/img/001.jpg".isOfflinePageUrl())
        assertFalse("filesystem/001.jpg".isOfflinePageUrl())
        assertFalse("".isOfflinePageUrl())
    }
}
