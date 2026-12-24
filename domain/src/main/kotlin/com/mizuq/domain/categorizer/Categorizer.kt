/*
 * Built-in category catalog and deterministic precedence-based categorization engine.
 */
package com.mizuq.domain.categorizer

import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.merchant.MerchantRules
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.model.CategorySource
import java.util.Locale

/** Result of categorizing a transaction merchant. `categoryId == null` represents Uncategorized. */
public data class CategoryAssignment(
    public val categoryId: CategoryId?,
    public val source: CategorySource,
)

/**
 * Assigns categories strictly in the precedence order defined in AGENTS.md Section 8:
 * 1. User override (`merchant -> categoryId`) -> [CategorySource.USER_OVERRIDE]
 * 2. Merchant alias default category -> [CategorySource.RULE]
 * 3. Keyword rules -> [CategorySource.RULE]
 * 4. Otherwise `null` (Uncategorized) -> [CategorySource.RULE]
 */
public class Categorizer(
    private val rules: MerchantRules,
    private val normalizer: MerchantNormalizer,
) {
    /**
     * Categorizes a transaction given its normalized [merchant], optional [merchantRaw], and
     * current user override map (keyed by normalized merchant name).
     */
    public fun categorize(
        merchant: String?,
        merchantRaw: String?,
        overrides: Map<String, CategoryId>,
    ): CategoryAssignment {
        val canonical = merchant ?: normalizer.normalize(merchantRaw)
        val overrideHit = canonical?.let { lookupOverride(it, overrides) }
        val aliasHit = canonical?.let { normalizer.findAliasFor(it)?.defaultCategory }
        val keywordHit = findKeywordCategory(canonical ?: merchantRaw)

        return when {
            overrideHit != null -> CategoryAssignment(overrideHit, CategorySource.USER_OVERRIDE)
            aliasHit != null -> CategoryAssignment(aliasHit, CategorySource.RULE)
            keywordHit != null -> CategoryAssignment(keywordHit, CategorySource.RULE)
            else -> CategoryAssignment(null, CategorySource.RULE)
        }
    }

    private fun lookupOverride(
        merchant: String,
        overrides: Map<String, CategoryId>,
    ): CategoryId? {
        val exact = overrides[merchant]
        if (exact != null) return exact
        val key = merchant.trim().lowercase(Locale.ROOT)
        return overrides.entries.firstOrNull { it.key.trim().lowercase(Locale.ROOT) == key }?.value
    }

    private fun findKeywordCategory(text: String?): CategoryId? {
        if (text.isNullOrBlank()) return null
        val lower = text.lowercase(Locale.ROOT)
        return rules.keywordRules
            .firstOrNull { rule ->
                rule.keywords.any { keyword -> containsKeyword(lower, keyword) }
            }?.categoryId
    }

    private fun containsKeyword(
        haystack: String,
        keyword: String,
    ): Boolean {
        val idx = haystack.indexOf(keyword)
        if (idx == -1) return false
        val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
        val endIdx = idx + keyword.length
        val afterOk = endIdx == haystack.length || !haystack[endIdx].isLetterOrDigit()
        return beforeOk && afterOk
    }
}

/** Default built-in categories matching `rules/merchants.toml`. */
public object BuiltinCategories {
    public val all: List<Category> =
        listOf(
            builtin("food", "Food & Dining", CategoryKind.EXPENSE, "restaurant", "#E57373"),
            builtin("groceries", "Groceries", CategoryKind.EXPENSE, "shopping_cart", "#81C784"),
            builtin("transport", "Transport", CategoryKind.EXPENSE, "directions_car", "#64B5F6"),
            builtin("shopping", "Shopping", CategoryKind.EXPENSE, "shopping_bag", "#BA68C8"),
            builtin("bills", "Bills & Utilities", CategoryKind.EXPENSE, "receipt_long", "#FFB74D"),
            builtin("health", "Health", CategoryKind.EXPENSE, "local_hospital", "#4DB6AC"),
            builtin("entertainment", "Entertainment", CategoryKind.EXPENSE, "movie", "#F06292"),
            builtin("travel", "Travel", CategoryKind.EXPENSE, "flight", "#4FC3F7"),
            builtin("rent", "Rent", CategoryKind.EXPENSE, "home", "#A1887F"),
            builtin("subscriptions", "Subscriptions", CategoryKind.EXPENSE, "autorenew", "#7986CB"),
            builtin("education", "Education", CategoryKind.EXPENSE, "school", "#90A4AE"),
            builtin("salary", "Salary", CategoryKind.INCOME, "payments", "#66BB6A"),
            builtin("refund", "Refund", CategoryKind.INCOME, "undo", "#26A69A"),
            builtin("cashback", "Cashback", CategoryKind.INCOME, "redeem", "#9CCC65"),
            builtin("interest", "Interest", CategoryKind.INCOME, "trending_up", "#4DD0E1"),
        )

    private fun builtin(
        id: String,
        name: String,
        kind: CategoryKind,
        icon: String,
        color: String,
    ): Category =
        Category(
            id = CategoryId(id),
            name = name,
            kind = kind,
            icon = icon,
            color = color,
            builtin = true,
            archived = false,
        )
}
