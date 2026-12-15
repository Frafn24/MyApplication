package dk.expensesharing.app.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitsTest {
    @Test
    fun `equal split always adds up to the amount`() {
        // Same rule as the server: leftover øre go to the first people.
        assertEquals(mapOf("a" to 3334L, "b" to 3333L, "c" to 3333L), equalSplit(10000, listOf("a", "b", "c")))
        assertEquals(10000L, equalSplit(10000, listOf("a", "b", "c")).values.sum())
    }

    @Test
    fun `equal split ignores duplicates and handles nobody`() {
        assertEquals(mapOf("a" to 50L, "b" to 50L), equalSplit(100, listOf("a", "b", "a")))
        assertTrue(equalSplit(100, emptyList()).isEmpty())
    }

    @Test
    fun `splits survive encoding`() {
        val splits = mapOf("user-1" to 3334L, "user-2" to 3333L)
        assertEquals(splits, decodeSplits(encodeSplits(splits)))
    }

    @Test
    fun `broken stored splits are skipped`() {
        assertEquals(mapOf("a" to 5L), decodeSplits("a:5|b:x||c"))
        assertTrue(decodeSplits("").isEmpty())
    }
}
