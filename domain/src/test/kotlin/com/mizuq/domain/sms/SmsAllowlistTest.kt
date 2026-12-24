package com.mizuq.domain.sms

import com.mizuq.domain.parser.RuleLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

class SmsAllowlistTest {
    private val bundle = RuleLoader.loadFromDirectory(Path.of("..", "rules"))

    @Test
    fun matchesBundledBankHeadersIncludingSlice() {
        assertTrue(SmsAllowlist.isAllowed("AD-HDFCBK-S", bundle))
        assertTrue(SmsAllowlist.isAllowed("vm-sliceb-s", bundle))
        assertTrue(SmsAllowlist.isAllowed("JD-NESFBK", bundle))
        assertTrue(SmsAllowlist.isAllowed("AX-KOTAKB", bundle))
    }

    @Test
    fun rejectsPersonalNumbersAndUnknownSenders() {
        assertFalse(SmsAllowlist.isAllowed("+919876543210", bundle))
        assertFalse(SmsAllowlist.isAllowed("9876543210", bundle))
        assertFalse(SmsAllowlist.isAllowed("AD-RANDOM", bundle))
        assertFalse(SmsAllowlist.isAllowed("", bundle))
        assertFalse(SmsAllowlist.isAllowed(null, bundle))
    }

    @Test
    fun supportsCustomAlphanumericHeadersWithoutAllowingPhoneNumbers() {
        assertNull(SmsAllowlist.normalizeCustomSender("9876543210"))
        assertNull(SmsAllowlist.normalizeCustomSender("ab"))
        assertEquals("PAYTM", SmsAllowlist.normalizeCustomSender(" paytm "))

        val extras = SmsAllowlist.parseStoredExtras("paytm, 9876543210, MY-BANK")
        assertEquals(setOf("PAYTM", "MY-BANK"), extras)
        assertTrue(SmsAllowlist.isAllowed("AD-PAYTM-S", bundle, extras))
        assertTrue(SmsAllowlist.isAllowed("MY-BANK", bundle, extras))
        assertFalse(SmsAllowlist.isAllowed("+919876543210", bundle, extras))
    }
}
