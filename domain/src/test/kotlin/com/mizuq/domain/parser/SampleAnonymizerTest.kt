package com.mizuq.domain.parser

import com.mizuq.domain.model.ParseChannel
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SampleAnonymizerTest {
    @Test
    fun redactsAmountsAccountsRefsDatesTimesPhonesEmailsAndUpiHandles() {
        val sample =
            SampleAnonymizer.anonymize(
                sender = "AD-HDFCBK-S",
                body =
                    "Sent Rs. 4,567.89 from HDFC A/c XX9876 to john.doe@okicici on 21-12-26 14:35. " +
                        "UPI Ref 512345678901. Call +919876543210 or mail user@example.org. OTP is 654321.",
                channel = ParseChannel.SMS,
            )
        assertTrue(sample.contains("sender: AD-HDFCBK-S"))
        assertTrue(sample.contains("Rs. 100.00"))
        assertTrue(sample.contains("XX1234"))
        assertTrue(sample.contains("merchant@upi"))
        assertTrue(sample.contains("01-01-26"))
        assertTrue(sample.contains("10:00"))
        assertTrue(sample.contains("400000000001"))
        assertTrue(sample.contains("redacted@example.org"))
        assertFalse(sample.contains("4,567.89"))
        assertFalse(sample.contains("9876"))
        assertFalse(sample.contains("john.doe"))
        assertFalse(sample.contains("512345678901"))
        assertFalse(sample.contains("9876543210"))
        assertFalse(sample.contains("654321"))
    }

    @Test
    fun hidesPhoneNumberSmsSenderAndPreservesEmailDomain() {
        val smsPhone = SampleAnonymizer.anonymize("+91 9876543210", "Paid ₹250 on 05-Dec-26", ParseChannel.SMS)
        assertTrue(smsPhone.contains("sender: REDACTED_SENDER"))
        assertTrue(smsPhone.contains("₹100.00"))
        assertTrue(smsPhone.contains("01-Jan-26"))
        assertFalse(smsPhone.contains("9876543210"))

        val email = SampleAnonymizer.anonymize("support@mybank.example", "INR 999 debited", ParseChannel.EMAIL)
        assertTrue(email.contains("sender: alerts@mybank.example"))
        assertFalse(email.contains("support@"))
        assertTrue(email.contains("INR 100.00"))
    }
}
