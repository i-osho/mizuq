package com.mizuq.domain.parser

import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParseChannel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Path

class RuleLoaderTest {
    private val minimalRejectToml =
        """
        [[rules]]
        name = "otp"
        reason = "otp"
        pattern = '''(?i)\byour otp\b'''
        """.trimIndent()

    @Test
    fun `loads bundled rules directory cleanly`() {
        val rulesDir = Path.of(requireNotNull(System.getProperty("mizuq.rulesDir")))
        val bundle = RuleLoader.loadFromDirectory(rulesDir)
        assertTrue(bundle.rejectRules.isNotEmpty())
        assertTrue(bundle.banks.size >= 6)
        assertTrue(bundle.banks.any { it.id == "hdfc" })
        assertTrue(bundle.banks.any { it.id == "sbi" })
        assertTrue(bundle.banks.any { it.id == "icici" })
        assertTrue(bundle.banks.any { it.id == "axis" })
        assertTrue(bundle.banks.any { it.id == "kotak" })
        assertTrue(bundle.banks.any { it.id == "pnb" })
    }

    @Test
    fun `parses valid bank rule and captures metadata`() {
        val bankToml =
            """
            id = "EXMP"
            sender_patterns = ["^[A-Z]{2}-EXMPBK$"]
            email_senders = ["Alerts@Example.com"]

            [[templates]]
            name = "debit_basic"
            direction = "debit"
            pattern = '''Rs\.(?P<amount>[\d,]+\.?\d*)\s+from\s+(?P<account>\d{4})'''
            date_formats = ["dd-MM-yy"]
            """.trimIndent()

        val bundle = RuleLoader.load(minimalRejectToml, mapOf("exmp.toml" to bankToml))
        assertEquals(1, bundle.banks.size)
        val bank = bundle.banks.single()
        assertEquals("exmp", bank.id)
        assertEquals(setOf("alerts@example.com"), bank.emailSenders)
        val template = bank.templates.single()
        assertEquals(ParseChannel.SMS, template.channel)
        assertEquals(Direction.DEBIT, template.direction)
        assertEquals(setOf("amount", "account"), template.captureGroups)
    }

    @Test
    fun `rejects invalid TOML syntax with file and position context`() {
        val ex =
            assertThrows<RuleLoadException> {
                RuleLoader.load(minimalRejectToml, mapOf("bad.toml" to "id = \"unterminated"))
            }
        assertTrue(ex.message.orEmpty().contains("bad.toml"))
        assertTrue(ex.message.orEmpty().contains("line"))
    }

    @Test
    fun `rejects RE2 unsupported lookahead syntax`() {
        val bankToml =
            """
            id = "look"
            sender_patterns = ["^[A-Z]{2}-LOOKBK$"]

            [[templates]]
            name = "bad_lookahead"
            direction = "debit"
            pattern = '''(?=foo)Rs\.(?P<amount>\d+)'''
            """.trimIndent()
        val ex =
            assertThrows<RuleLoadException> {
                RuleLoader.load(minimalRejectToml, mapOf("look.toml" to bankToml))
            }
        assertTrue(ex.message.orEmpty().contains("RE2/J"))
    }

    @Test
    fun `rejects templates missing amount group or using unknown groups`() {
        val missingAmount =
            """
            id = "noamt"
            sender_patterns = ["^[A-Z]{2}-NOAMTB$"]
            [[templates]]
            name = "missing_amount"
            direction = "debit"
            pattern = '''Ref (?P<ref>\d+)'''
            """.trimIndent()
        val ex1 =
            assertThrows<RuleLoadException> {
                RuleLoader.load(minimalRejectToml, mapOf("noamt.toml" to missingAmount))
            }
        assertTrue(ex1.message.orEmpty().contains("amount"))

        val unknownGroup =
            """
            id = "unk"
            sender_patterns = ["^[A-Z]{2}-UNKBK$"]
            [[templates]]
            name = "bad_group"
            direction = "debit"
            pattern = '''Rs\.(?P<amount>\d+) (?P<foo>\w+)'''
            """.trimIndent()
        val ex2 =
            assertThrows<RuleLoadException> {
                RuleLoader.load(minimalRejectToml, mapOf("unk.toml" to unknownGroup))
            }
        assertTrue(ex2.message.orEmpty().contains("foo"))
    }

    @Test
    fun `rejects duplicate bank ids and duplicate template names`() {
        val bankToml =
            """
            id = "dup"
            sender_patterns = ["^[A-Z]{2}-DUPBK$"]
            [[templates]]
            name = "t1"
            direction = "debit"
            pattern = '''Rs\.(?P<amount>\d+)'''
            """.trimIndent()
        assertThrows<RuleLoadException> {
            RuleLoader.load(minimalRejectToml, mapOf("a.toml" to bankToml, "b.toml" to bankToml))
        }

        val dupTemplate =
            """
            id = "dup"
            sender_patterns = ["^[A-Z]{2}-DUPBK$"]
            [[templates]]
            name = "t1"
            direction = "debit"
            pattern = '''Rs\.(?P<amount>\d+)'''
            [[templates]]
            name = "t1"
            direction = "credit"
            pattern = '''Cr Rs\.(?P<amount>\d+)'''
            """.trimIndent()
        assertThrows<RuleLoadException> {
            RuleLoader.load(minimalRejectToml, mapOf("dup.toml" to dupTemplate))
        }
    }

    @Test
    fun `rejects invalid channel direction and date format`() {
        val badChannel =
            """
            id = "c1"
            sender_patterns = ["^[A-Z]{2}-C1$"]
            [[templates]]
            name = "t"
            channel = "push"
            direction = "debit"
            pattern = '''Rs\.(?P<amount>\d+)'''
            """.trimIndent()
        assertThrows<RuleLoadException> {
            RuleLoader.load(minimalRejectToml, mapOf("c1.toml" to badChannel))
        }

        val badDate =
            """
            id = "d1"
            sender_patterns = ["^[A-Z]{2}-D1$"]
            [[templates]]
            name = "t"
            direction = "debit"
            pattern = '''Rs\.(?P<amount>\d+) (?P<date>\S+)'''
            date_formats = ["invalid-QQQQ-pattern-ZZZZZZ"]
            """.trimIndent()
        assertThrows<RuleLoadException> {
            RuleLoader.load(minimalRejectToml, mapOf("d1.toml" to badDate))
        }
    }

    @Test
    fun `extractNamedGroups skips escaped parens and character classes`() {
        val groups = RuleLoader.extractNamedGroups("""\(\?P<fake>\)[(?P<also_fake>)](?P<amount>\d+) (?P<ref>\w+)""")
        assertEquals(setOf("amount", "ref"), groups)
    }
}
