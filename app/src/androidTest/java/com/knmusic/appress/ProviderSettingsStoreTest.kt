package com.knmusic.appress

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.knmusic.appress.ai.ProviderId
import com.knmusic.appress.settings.ProviderSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Chạy trên emulator: key được mã hóa rồi giải mã đúng qua Android Keystore; thứ tự được lưu. */
@RunWith(AndroidJUnit4::class)
class ProviderSettingsStoreTest {
    private val store = ProviderSettingsStore(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun keyRoundTripsAndClearingDisablesProvider() {
        store.saveKey(ProviderId.GROQ, "  gsk-test-1234  ")
        assertEquals("gsk-test-1234", store.apiKey(ProviderId.GROQ))
        assertTrue(store.enabled(ProviderId.GROQ))

        store.clearKey(ProviderId.GROQ)
        assertNull(store.apiKey(ProviderId.GROQ))
        assertFalse(store.enabled(ProviderId.GROQ))
    }

    @Test
    fun savedOrderComesFirstAndAllProvidersStayListed() {
        store.setOrder(listOf(ProviderId.MISTRAL, ProviderId.GROQ))
        val order = store.order()

        assertEquals(ProviderId.MISTRAL, order[0])
        assertEquals(ProviderId.GROQ, order[1])
        assertEquals(ProviderId.entries.size, order.toSet().size)
    }
}
