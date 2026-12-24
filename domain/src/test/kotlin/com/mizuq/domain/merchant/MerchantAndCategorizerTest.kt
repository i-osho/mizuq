package com.mizuq.domain.merchant

import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategorySource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Path

class MerchantAndCategorizerTest {
    private val rules =
        MerchantRulesLoader.loadFromDirectory(
            Path.of(requireNotNull(System.getProperty("mizuq.rulesDir"))),
        )
    private val normalizer = MerchantNormalizer(rules)
    private val categorizer = Categorizer(rules, normalizer)

    @ParameterizedTest
    @CsvSource(
        "'SWIGGY ORDER #12345', 'Swiggy'",
        "'swiggy.pay@ybl', 'Swiggy'",
        "'AMAZON PAY INDIA TXN9988', 'Amazon'",
        "'UBER* TRIP 123456', 'Uber'",
        "'DEMO COFFEE SHOP 42', 'Demo Coffee Shop'",
        "'demo.shop@okaxis', 'Demo.shop'",
        "'APOLLO PHARMACY *004', 'Apollo Pharmacy'",
    )
    fun `normalizes noisy merchants and is strictly idempotent`(
        raw: String,
        expected: String,
    ) {
        val once = normalizer.normalize(raw)
        val twice = normalizer.normalize(once)
        assertEquals(expected, once)
        assertEquals(once, twice)
    }

    @Test
    fun `returns null for blank or handle-only input`() {
        assertNull(normalizer.normalize(null))
        assertNull(normalizer.normalize("   "))
        assertNull(normalizer.normalize("@ybl"))
    }

    @Test
    fun `categorizer enforces strict precedence override then alias then keyword then uncategorized`() {
        val overrides = mapOf("Swiggy" to CategoryId("groceries"))
        val overrideHit = categorizer.categorize("Swiggy", "SWIGGY ORDER #99", overrides)
        assertEquals(CategoryId("groceries"), overrideHit.categoryId)
        assertEquals(CategorySource.USER_OVERRIDE, overrideHit.source)

        val aliasHit = categorizer.categorize("Swiggy", "SWIGGY", emptyMap())
        assertEquals(CategoryId("food"), aliasHit.categoryId)
        assertEquals(CategorySource.RULE, aliasHit.source)

        val keywordHit = categorizer.categorize("Demo Pharmacy", "DEMO PHARMACY", emptyMap())
        assertEquals(CategoryId("health"), keywordHit.categoryId)
        assertEquals(CategorySource.RULE, keywordHit.source)

        val uncategorized = categorizer.categorize("Zzz Unknown Place", "ZZZ UNKNOWN PLACE", emptyMap())
        assertNull(uncategorized.categoryId)
        assertEquals(CategorySource.RULE, uncategorized.source)
    }

    @Test
    fun `all category ids referenced in merchants toml exist in BuiltinCategories`() {
        val knownIds = BuiltinCategories.all.map { it.id }.toSet()
        rules.aliases.mapNotNull { it.defaultCategory }.forEach { id ->
            assertTrue(id in knownIds, "Unknown alias default_category '$id'")
        }
        rules.keywordRules.forEach { kw ->
            assertTrue(kw.categoryId in knownIds, "Unknown keyword category '${kw.categoryId}'")
        }
    }
}
