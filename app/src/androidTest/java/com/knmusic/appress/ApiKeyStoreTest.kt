package com.knmusic.appress

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.knmusic.appress.settings.ApiKeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Chạy trên emulator: kiểm tra key được mã hóa rồi giải mã đúng qua Android Keystore. */
@RunWith(AndroidJUnit4::class)
class ApiKeyStoreTest {
    @Test
    fun savedKeyRoundTripsAndCanBeCleared() {
        val store = ApiKeyStore(InstrumentationRegistry.getInstrumentation().targetContext)

        store.save("  test-key-123  ", "gemini-test")
        assertEquals("test-key-123", store.apiKey)
        assertEquals("gemini-test", store.model)

        store.clearKey()
        assertNull(store.apiKey)
    }
}
