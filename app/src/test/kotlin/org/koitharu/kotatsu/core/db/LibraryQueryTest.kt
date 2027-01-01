package org.koitharu.kotatsu.core.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaState

class LibraryQueryTest {

    @Test
    fun `splits words and exclusions`() {
        val query = LibraryQuery("  ongoing  action -ecchi - ")
        assertEquals(listOf("ongoing", "action", "-"), query.included)
        assertEquals(listOf("ecchi"), query.excluded)
    }

    @Test
    fun `all words must match unless the whole phrase does`() {
        val title = "Spider -Man of action"
        val contains = { term: String -> title.contains(term, ignoreCase = true) }
        assertTrue(LibraryQuery("action spider").matches(contains))
        assertTrue(LibraryQuery("Spider -Man").matches(contains))
        assertFalse(LibraryQuery("spider romance").matches(contains))
        assertFalse(LibraryQuery("spider -action").matches(contains))
    }

    @Test
    fun `recognises status words`() {
        val keywords = LibraryKeywords()
        assertEquals(MangaState.FINISHED, keywords.state("Completed"))
        assertEquals(MangaState.ONGOING, keywords.state("ongoing"))
        assertEquals(null, keywords.state("ong"))
    }
}
