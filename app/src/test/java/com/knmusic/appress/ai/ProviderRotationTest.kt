package com.knmusic.appress.ai

import com.knmusic.appress.core.AiProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRotationTest {
    private class Named(override val name: String) : AiProvider {
        override suspend fun generate(prompt: String): String = name
    }

    private val entries = listOf("A", "B", "C").map { ProviderEntry(ProviderId.values()[0], Named(it)) }

    private fun names(list: List<ProviderEntry>) = list.map { it.provider.name }

    @Test
    fun firstAttemptKeepsPriorityOrder() {
        assertEquals(listOf("A", "B", "C"), names(entries.rotatedFrom(0)))
    }

    @Test
    fun retriesStartFromNextProviderAndWrapAround() {
        assertEquals(listOf("B", "C", "A"), names(entries.rotatedFrom(1)))
        assertEquals(listOf("C", "A", "B"), names(entries.rotatedFrom(2)))
        assertEquals(listOf("A", "B", "C"), names(entries.rotatedFrom(3)))
    }

    @Test
    fun emptyListStaysEmpty() {
        assertTrue(emptyList<ProviderEntry>().rotatedFrom(2).isEmpty())
    }
}
