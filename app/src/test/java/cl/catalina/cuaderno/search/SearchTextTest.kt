package cl.catalina.cuaderno.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {

    @Test
    fun normalizeRemovesAccentsCaseAndPunctuation() {
        assertEquals("camion nandu 2", SearchText.normalize("¡Camión, Ñandú! 2"))
    }

    @Test
    fun ftsQueryUsesPrefixesForEveryTerm() {
        assertEquals("ecuacion* dif*", SearchText.ftsQuery("Ecuación  dif"))
        assertNull(SearchText.ftsQuery("  ¿? "))
    }

    @Test
    fun regionMatchesWordPrefixes() {
        val r = IndexRegion("Derivadas parciales", 0f, 0f, 1f, 1f)
        assertTrue(SearchText.regionMatches(r, listOf("parci")))
        assertFalse(SearchText.regionMatches(r, listOf("ciales")))
    }

    @Test
    fun regionsRoundTrip() {
        val list = listOf(IndexRegion("línea uno", 1f, 2f, 3f, 4f), IndexRegion("dos ✓", 5f, 6f, 7f, 8f))
        assertEquals(list, SearchText.decodeRegions(SearchText.encodeRegions(list)))
    }
}
