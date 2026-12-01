package org.documinder.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpiryCountdownTest {
    @Test fun barFillsDuringTheFinalYear() {
        assertEquals(0f, expiryCountdownProgress(365), 0f)
        assertEquals(0f, expiryCountdownProgress(999), 0f)
        assertEquals(0.5f, expiryCountdownProgress(182), 0.002f)
        assertTrue(expiryCountdownProgress(1) > expiryCountdownProgress(30))
        assertEquals(1f, expiryCountdownProgress(0), 0f)
        assertEquals(1f, expiryCountdownProgress(-1), 0f)
    }
}
