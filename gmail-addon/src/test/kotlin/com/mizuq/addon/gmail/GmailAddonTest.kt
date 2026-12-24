package com.mizuq.addon.gmail

import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.model.Source
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Base64

class GmailAddonTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val rulesDir = File("../rules")

    private fun loadRealBundle() =
        RuleLoader.load(
            rejectToml = File(rulesDir, "_reject.toml").readText(),
            bankTomls =
                rulesDir
                    .listFiles()
                    .orEmpty()
                    .filter { it.extension == "toml" && it.name != "_reject.toml" && it.name != "merchants.toml" }
                    .associate { it.name to it.readText() },
        )

    @Test
    fun htmlToTextStripsScriptsStylesTagsAndDecodesRupee() {
        val html = File("../testdata/emails/hdfc_sample.html").readText()
        val text = EmailHtmlToText.convert(html)
        assertTrue(text.contains("₹ 1,245.50 has been debited from your HDFC Bank account XX1234"))
        assertFalse(text.contains("track("))
        assertFalse(text.contains(".muted"))
        assertFalse(text.contains("<p>"))
    }

    @Test
    fun queryBuilderIncludesAllowlistOneDayOverlapAndExcludesSpamTrash() {
        val query = GmailQueryBuilder.buildQuery(listOf("alerts@a.example", "b@c.example"), 1_000_000L)
        assertEquals("from:(alerts@a.example OR b@c.example) after:913600 -in:spam -in:trash", query)
    }

    @Test
    fun authHeaderCheckerRejectsSpoofFailuresAndAllowsPassOrMissing() {
        assertTrue(GmailAuthHeaderChecker.isAcceptable(emptyList()))
        assertTrue(GmailAuthHeaderChecker.isAcceptable(listOf("mx.google.com; spf=pass; dkim=pass")))
        assertFalse(GmailAuthHeaderChecker.isAcceptable(listOf("mx.google.com; spf=fail (bad sender)")))
        assertFalse(GmailAuthHeaderChecker.isAcceptable(listOf("mx.google.com; dkim=softfail")))
    }

    @Test
    fun httpsTransportRejectsNonAllowlistedHostAndCleartext() {
        val transport = HttpsGmailTransport()
        assertThrows(GmailApiError.DisallowedHost::class.java) {
            transport.get("https://evil.example/steal", "tok")
        }
        assertThrows(GmailApiError.DisallowedHost::class.java) {
            transport.get("http://gmail.googleapis.com/gmail/v1/users/me/messages", "tok")
        }
    }

    @Test
    fun syncRunnerParsesHtmlAndPlainRejectsSpoofAndHandlesApiErrors() {
        val bundle = loadRealBundle()
        val htmlBytes = File("../testdata/emails/hdfc_sample.html").readBytes()
        val htmlB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(htmlBytes)
        val plainBytes = File("../testdata/emails/slice_sample.txt").readBytes()
        val plainB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(plainBytes)
        val nowMs = Instant.parse("2026-12-20T10:00:00Z").toEpochMilli()

        val responses =
            mapOf(
                "messages?q=" to """{"messages":[{"id":"m1"},{"id":"m2"},{"id":"m3"},{"id":"m4"}]}""",
                "/m1?" to messageJson("m1", "alerts@hdfcbank.example", "text/html", htmlB64, "spf=pass", nowMs),
                "/m2?" to messageJson("m2", "alerts@slice.bank.example", "text/plain", plainB64, "dkim=pass", nowMs),
                "/m3?" to messageJson("m3", "fake@attacker.example", "text/html", htmlB64, "spf=pass", nowMs),
                "/m4?" to messageJson("m4", "alerts@hdfcbank.example", "text/html", htmlB64, "spf=fail", nowMs),
            )
        val fakeTransport =
            object : GmailHttpTransport {
                override fun get(
                    url: String,
                    bearerToken: String,
                ): Pair<Int, String> {
                    val match = responses.entries.firstOrNull { url.contains(it.key) }
                    return if (match != null) 200 to match.value else 404 to "{}"
                }
            }
        val ingested = mutableListOf<ParsedTxn>()
        val runner =
            GmailSyncRunner(GmailApiClient(fakeTransport), bundle, MessageParser(bundle)) { txn, _ ->
                ingested += txn
                "pending"
            }
        val report = runner.sync("fake-token", null, zone)
        assertEquals(4, report.scanned)
        assertEquals(2, report.queuedOrInserted)
        assertEquals(2, report.rejectedSpoof)
        assertEquals(124_550L, ingested[0].amountPaise)
        assertEquals(Direction.DEBIT, ingested[0].direction)
        assertEquals(Source.EMAIL, ingested[0].source)
        assertEquals(34_900L, ingested[1].amountPaise)
        assertEquals("400900000002", ingested[1].reference)

        for ((code, expected) in listOf(
            401 to GmailApiError.Unauthorized::class.java,
            403 to GmailApiError.Forbidden::class.java,
            429 to GmailApiError.RateLimited::class.java,
            503 to GmailApiError.ServerError::class.java,
        )) {
            val errClient =
                GmailApiClient(
                    object : GmailHttpTransport {
                        override fun get(
                            url: String,
                            bearerToken: String,
                        ): Pair<Int, String> = code to ""
                    },
                )
            assertThrows(expected) { errClient.listMessageIds("t", "from:(a@b.example)") }
        }
    }

    @Test
    fun bankInEmailsParseTransactionsRouteCreditCardAndSkipOtpPromo() {
        val bundle = loadRealBundle()
        assertTrue(GmailQueryBuilder.collectAllowlistedSenders(bundle).contains("bank.in"))
        val nowMs = Instant.parse("2026-12-20T10:00:00Z").toEpochMilli()
        val ccBody =
            b64(
                "Rs. 100.00 spent on your credit card XX1234 at Tonique on 20-Dec-26 " +
                    "(UPI Ref: 400900000101). Not you? - slice",
            )
        val bankBody =
            b64(
                "Rs. 1,245.50 has been debited from your HDFC Bank account XX4321 " +
                    "to Cafe on 20-Dec-26 Ref 400900000102",
            )
        val unknownBankBody =
            b64(
                "Rs. 250.00 spent on your credit card XX9876 at Metro on 20-Dec-26 " +
                    "(UPI Ref: 400900000103).",
            )
        val otpBody = b64("Your OTP is 482913 for transaction of Rs. 500. Do not share.")
        val promoBody = b64("Special offer! Apply now for a pre-approved personal loan.")
        val stmtBody = b64("Your monthly statement for credit card XX1234 is ready.")
        val responses =
            mapOf(
                "messages?q=" to
                    listOf("c1", "b1", "u1", "o1", "p1", "s1", "x1")
                        .joinToString(prefix = """{"messages":[""", postfix = "]}") { """{"id":"$it"}""" },
                "/c1?" to messageJson("c1", "alerts@slice.bank.in", "text/plain", ccBody, "spf=pass", nowMs),
                "/b1?" to messageJson("b1", "alerts@hdfcbank.bank.in", "text/plain", bankBody, "dkim=pass", nowMs),
                "/u1?" to messageJson("u1", "alerts@federal.bank.in", "text/plain", unknownBankBody, "spf=pass", nowMs),
                "/o1?" to messageJson("o1", "alerts@hdfcbank.bank.in", "text/plain", otpBody, "spf=pass", nowMs),
                "/p1?" to messageJson("p1", "offers@hdfcbank.bank.in", "text/plain", promoBody, "spf=pass", nowMs),
                "/s1?" to messageJson("s1", "alerts@hdfcbank.bank.in", "text/plain", stmtBody, "spf=pass", nowMs),
                "/x1?" to messageJson("x1", "alerts@hdfcbank.bank.in", "text/plain", bankBody, "spf=fail", nowMs),
            )
        val fakeTransport =
            object : GmailHttpTransport {
                override fun get(
                    url: String,
                    bearerToken: String,
                ): Pair<Int, String> {
                    val match = responses.entries.firstOrNull { url.contains(it.key) }
                    return if (match != null) 200 to match.value else 404 to "{}"
                }
            }
        val ingested = mutableListOf<Pair<ParsedTxn, Boolean>>()
        val runner =
            GmailSyncRunner(GmailApiClient(fakeTransport), bundle, MessageParser(bundle)) { txn, verified ->
                ingested += txn to verified
                "inserted"
            }
        val report = runner.sync("fake-token", null, zone)
        assertEquals(7, report.scanned)
        assertEquals(3, report.queuedOrInserted)
        assertEquals(3, report.skipped)
        assertEquals(1, report.rejectedSpoof)
        assertEquals("slice", ingested[0].first.bank)
        assertTrue(ingested[0].first.isCreditCard)
        assertTrue(ingested[0].second)
        assertEquals("hdfc", ingested[1].first.bank)
        assertFalse(ingested[1].first.isCreditCard)
        assertEquals("federal", ingested[2].first.bank)
        assertTrue(ingested[2].first.isCreditCard)
    }

    private fun b64(text: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun messageJson(
        id: String,
        from: String,
        mime: String,
        base64Url: String,
        authResult: String,
        internalDate: Long,
    ): String =
        """
        {
          "id": "$id",
          "labelIds": ["INBOX"],
          "internalDate": "$internalDate",
          "payload": {
            "mimeType": "$mime",
            "headers": [
              {"name": "From", "value": "$from"},
              {"name": "Authentication-Results", "value": "mx.google.com; $authResult"}
            ],
            "body": {"data": "$base64Url"}
          }
        }
        """.trimIndent()
}
