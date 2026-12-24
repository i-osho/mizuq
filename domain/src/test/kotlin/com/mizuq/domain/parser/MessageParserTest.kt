package com.mizuq.domain.parser

import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.model.ParseResult
import com.mizuq.domain.model.Source
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class MessageParserTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val parser: MessageParser =
        MessageParser(
            RuleLoader.loadFromDirectory(Path.of(requireNotNull(System.getProperty("mizuq.rulesDir")))),
        )

    @Test
    fun `reject layer returns Ignored before template matching`() {
        val res =
            parser.parse(
                sender = "AD-HDFCBK",
                body = "123456 is your OTP for Rs. 500.00 transaction. Do not share.",
                receivedAtEpochMillis = Instant.parse("2026-12-15T05:00:00Z").toEpochMilli(),
                channel = ParseChannel.SMS,
                zone = ist,
            )
        val ignored = assertInstanceOf(ParseResult.Ignored::class.java, res)
        assertEquals("otp", ignored.reason)
    }

    @Test
    fun `same-day date preserves received time while prior day uses start of day in zone`() {
        val sameDayReceived =
            LocalDateTime
                .of(2026, 12, 15, 14, 35, 12)
                .atZone(ist)
                .toInstant()
                .toEpochMilli()
        val sameDay =
            parser.parse(
                sender = "AD-HDFCBK",
                body =
                    """
                    Sent Rs.100.00
                    From HDFC Bank A/C *1234
                    To DEMO CAFE
                    On 15/12/26
                    Ref 400100000100
                    """.trimIndent(),
                receivedAtEpochMillis = sameDayReceived,
                channel = ParseChannel.SMS,
                zone = ist,
            )
        val parsedSameDay = assertInstanceOf(ParseResult.Parsed::class.java, sameDay).transaction
        assertEquals(sameDayReceived, parsedSameDay.occurredAt)

        val delayedReceived =
            LocalDateTime
                .of(2026, 12, 16, 8, 10, 0)
                .atZone(ist)
                .toInstant()
                .toEpochMilli()
        val priorDay =
            parser.parse(
                sender = "AD-HDFCBK",
                body =
                    """
                    Sent Rs.100.00
                    From HDFC Bank A/C *1234
                    To DEMO CAFE
                    On 15/12/26
                    Ref 400100000101
                    """.trimIndent(),
                receivedAtEpochMillis = delayedReceived,
                channel = ParseChannel.SMS,
                zone = ist,
            )
        val parsedPriorDay = assertInstanceOf(ParseResult.Parsed::class.java, priorDay).transaction
        assertEquals(
            LocalDate
                .of(2026, 12, 15)
                .atStartOfDay(ist)
                .toInstant()
                .toEpochMilli(),
            parsedPriorDay.occurredAt,
        )
    }

    @Test
    fun `email sender allowlist matches exact address or domain and rejects spoofed subdomains`() {
        val customBundle =
            RuleLoader.load(
                rejectToml =
                    """
                    [[rules]]
                    name = "otp"
                    reason = "otp"
                    pattern = '''(?i)\byour otp\b'''
                    """.trimIndent(),
                bankTomls =
                    mapOf(
                        "ex.toml" to
                            """
                            id = "ex"
                            sender_patterns = ["^[A-Z]{2}-EXMPBK$"]
                            email_senders = ["alerts@exbank.example", "notify.example"]

                            [[templates]]
                            name = "email_debit"
                            channel = "email"
                            direction = "debit"
                            pattern = '''Paid Rs\.(?P<amount>[\d,]+\.?\d*) to (?P<merchant>.+?) Ref (?P<ref>\d+)'''
                            """.trimIndent(),
                    ),
            )
        val emailParser = MessageParser(customBundle)
        val now = Instant.parse("2026-12-15T10:00:00Z").toEpochMilli()

        val okHeader =
            emailParser.parse(
                sender = "Example Bank <Alerts@ExBank.example>",
                body = "Paid Rs.550.00 to DEMO SHOP Ref 900100000001",
                receivedAtEpochMillis = now,
                channel = ParseChannel.EMAIL,
                zone = ist,
            )
        val parsed = assertInstanceOf(ParseResult.Parsed::class.java, okHeader).transaction
        assertEquals(Source.EMAIL, parsed.source)
        assertEquals(Direction.DEBIT, parsed.direction)
        assertEquals(55000L, parsed.amountPaise)

        assertTrue(emailParser.isAllowlistedSender("noreply@notify.example", ParseChannel.EMAIL))
        assertFalse(emailParser.isAllowlistedSender("alerts@evil-exbank.example", ParseChannel.EMAIL))
        assertFalse(emailParser.isAllowlistedSender("alerts@sub.notify.example", ParseChannel.EMAIL))
        assertEquals(
            ParseResult.Unrecognized,
            emailParser.parse(
                sender = "alerts@evil-exbank.example",
                body = "Paid Rs.550.00 to DEMO SHOP Ref 900100000001",
                receivedAtEpochMillis = now,
                channel = ParseChannel.EMAIL,
                zone = ist,
            ),
        )
    }

    @Test
    fun `rawTextHash is identical across sender routes and line ending styles`() {
        val now = Instant.parse("2026-12-15T10:00:00Z").toEpochMilli()
        val canonical =
            """
            Sent Rs.200.00
            From HDFC Bank A/C *1234
            To DEMO CAFE
            On 15/12/26
            Ref 400100000200
            """.trimIndent()
        val r1 =
            parser.parse(
                sender = "AD-HDFCBK",
                body = canonical.replace("\n", "\r\n"),
                receivedAtEpochMillis = now,
                channel = ParseChannel.SMS,
                zone = ist,
            )
        val r2 =
            parser.parse(
                sender = "VM-HDFCBK-S",
                body = canonical,
                receivedAtEpochMillis = now,
                channel = ParseChannel.SMS,
                zone = ist,
            )
        val p1 = assertInstanceOf(ParseResult.Parsed::class.java, r1).transaction
        val p2 = assertInstanceOf(ParseResult.Parsed::class.java, r2).transaction
        assertEquals(p1.rawTextHash, p2.rawTextHash)
    }

    @Test
    fun `blank sender or blank body returns Unrecognized`() {
        assertEquals(ParseResult.Unrecognized, parser.parse("", "Sent Rs.1", 0L, ParseChannel.SMS, ist))
        assertEquals(ParseResult.Unrecognized, parser.parse("AD-HDFCBK", "   \n ", 0L, ParseChannel.SMS, ist))
    }

    @Test
    fun `dateTime format captures exact local time in given zone`() {
        val r =
            parser.parse(
                sender = "VM-HDFCBK",
                body = "Spent Rs.1,299.00 On HDFC Bank Card 4321 At ALPHA BOOKSTORE On 2026-12-14:20:14:55.",
                receivedAtEpochMillis = 0L,
                channel = ParseChannel.SMS,
                zone = ist,
            )
        val parsed = assertInstanceOf(ParseResult.Parsed::class.java, r).transaction
        assertEquals(
            LocalDateTime
                .of(2026, 12, 14, 20, 14, 55)
                .atZone(ist)
                .toInstant()
                .toEpochMilli(),
            parsed.occurredAt,
        )
    }
}
