/*
 * Pure merchant normalization and alias rule loading backed by rules/merchants.toml.
 */
package com.mizuq.domain.merchant

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.parser.RuleLoadException
import org.tomlj.Toml
import org.tomlj.TomlArray
import org.tomlj.TomlTable
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.readText

/** Alias entry mapping one or more RE2/J patterns to a canonical merchant name. */
public data class MerchantAlias(
    public val canonical: String,
    public val defaultCategory: CategoryId?,
    public val patterns: List<Pattern>,
)

/** Keyword categorization rule mapping lowercase phrases to a [CategoryId]. */
public data class KeywordRule(
    public val categoryId: CategoryId,
    public val keywords: List<String>,
)

/** Parsed and validated merchant normalization and categorization rules. */
public data class MerchantRules(
    public val aliases: List<MerchantAlias>,
    public val keywordRules: List<KeywordRule>,
)

/** Loads and validates `rules/merchants.toml` using `tomlj` and RE2/J. */
public object MerchantRulesLoader {
    private const val FILE_NAME = "merchants.toml"

    /** Loads `merchants.toml` from [rulesDirectory]. */
    public fun loadFromDirectory(rulesDirectory: Path): MerchantRules {
        val path = rulesDirectory.resolve(FILE_NAME)
        if (!Files.isRegularFile(path)) {
            throw RuleLoadException("Missing required merchant rules file: $path")
        }
        return load(path.readText(Charsets.UTF_8))
    }

    /** Loads merchant rules from raw TOML text (suitable for Android assets or tests). */
    public fun load(tomlContent: String): MerchantRules {
        val doc = Toml.parse(tomlContent)
        if (doc.hasErrors()) {
            val details =
                doc.errors().joinToString("; ") { err ->
                    "line ${err.position().line()}, col ${err.position().column()}: ${err.message}"
                }
            throw RuleLoadException("$FILE_NAME: invalid TOML syntax ($details).")
        }

        val aliases = doc.getArray("aliases")?.let(::parseAliases).orEmpty()
        val keywords = doc.getArray("keywords")?.let(::parseKeywords).orEmpty()
        return MerchantRules(aliases = aliases, keywordRules = keywords)
    }

    private fun parseAliases(array: TomlArray): List<MerchantAlias> =
        (0 until array.size()).map { idx ->
            val table =
                array.get(idx) as? TomlTable
                    ?: throw RuleLoadException("$FILE_NAME: expected table at aliases[$idx].")
            val canonical =
                table.getString("canonical")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw RuleLoadException("$FILE_NAME: missing 'canonical' in aliases[$idx].")
            val category =
                table
                    .getString("default_category")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(::CategoryId)
            val patternArray =
                table.getArray("patterns")
                    ?: throw RuleLoadException("$FILE_NAME: missing 'patterns' in alias '$canonical'.")
            val patterns =
                (0 until patternArray.size()).map { pIdx ->
                    val raw =
                        patternArray.get(pIdx) as? String
                            ?: throw RuleLoadException("$FILE_NAME: non-string pattern in alias '$canonical'[$pIdx].")
                    try {
                        Pattern.compile(raw)
                    } catch (e: PatternSyntaxException) {
                        throw RuleLoadException(
                            "$FILE_NAME: invalid RE2/J pattern in alias '$canonical': ${e.message}",
                            e,
                        )
                    }
                }
            MerchantAlias(canonical = canonical, defaultCategory = category, patterns = patterns)
        }

    private fun parseKeywords(array: TomlArray): List<KeywordRule> =
        (0 until array.size()).map { idx ->
            val table =
                array.get(idx) as? TomlTable
                    ?: throw RuleLoadException("$FILE_NAME: expected table at keywords[$idx].")
            val categoryRaw =
                table.getString("category")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw RuleLoadException("$FILE_NAME: missing 'category' in keywords[$idx].")
            val kwArray =
                table.getArray("keywords")
                    ?: throw RuleLoadException("$FILE_NAME: missing 'keywords' in keywords[$idx].")
            val keywords =
                (0 until kwArray.size())
                    .map { kIdx ->
                        val raw =
                            kwArray.get(kIdx) as? String
                                ?: throw RuleLoadException("$FILE_NAME: non-string keyword in '$categoryRaw'[$kIdx].")
                        raw.trim().lowercase(Locale.ROOT)
                    }.filter { it.isNotEmpty() }
            KeywordRule(categoryId = CategoryId(categoryRaw), keywords = keywords)
        }
}

/**
 * Pure, idempotent merchant normalizer that strips noise (UPI handles, order/ref numbers,
 * `*`, trailing digits) and resolves aliases from [MerchantRules].
 */
public class MerchantNormalizer(
    private val rules: MerchantRules,
) {
    /**
     * Returns a normalized canonical merchant name, or `null` if [raw] contains no usable text.
     * Guaranteed idempotent: `normalize(normalize(x)) == normalize(x)`.
     */
    public fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null

        val cleaned = stripNoise(raw)
        if (cleaned.isEmpty()) return null

        val alias = findAlias(cleaned)
        return alias?.canonical ?: toDisplayCase(cleaned)
    }

    /** Finds the matching [MerchantAlias] for an already-normalized or raw merchant string. */
    public fun findAliasFor(rawOrNormalized: String?): MerchantAlias? {
        if (rawOrNormalized.isNullOrBlank()) return null
        val cleaned = stripNoise(rawOrNormalized)
        return if (cleaned.isEmpty()) null else findAlias(cleaned)
    }

    private fun findAlias(cleaned: String): MerchantAlias? =
        rules.aliases.firstOrNull { alias ->
            alias.patterns.any { pattern -> pattern.matcher(cleaned).find() }
        }

    private fun stripNoise(raw: String): String {
        var text = raw.trim()
        // Strip UPI handle suffixes such as @ybl, @okaxis, @paytm.
        text = upiHandlePattern.matcher(text).replaceAll(" ")
        // Strip order/reference noise fragments (ORDER #12345, TXN-9988, REF 123456).
        text = noiseTokenPattern.matcher(text).replaceAll(" ")
        // Replace separators and asterisks with spaces.
        text = separatorPattern.matcher(text).replaceAll(" ")
        // Strip trailing purely-numeric identifiers (store/terminal numbers) when words precede them.
        text = trailingDigitsPattern.matcher(text).replaceAll("")
        // Collapse repeated spaces and trim punctuation.
        text = whitespacePattern.matcher(text).replaceAll(" ").trim()
        return text
    }

    private fun toDisplayCase(cleaned: String): String =
        cleaned
            .split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { token ->
                val isShortAcronym = token.length <= 3 && token.all { it.isUpperCase() }
                if (isShortAcronym) {
                    token
                } else {
                    token.lowercase(Locale.ROOT).replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) }
                }
            }

    private companion object {
        val upiHandlePattern: Pattern = Pattern.compile("""@[A-Za-z0-9._-]+""")
        val noiseTokenPattern: Pattern =
            Pattern.compile(
                """(?i)\b(?:order|ord|txn|ref|inv|bill)\s*(?:no\.?|id|#|:|-)?\s*[A-Za-z0-9-]*\d+[A-Za-z0-9-]*\b""",
            )
        val separatorPattern: Pattern = Pattern.compile("""[*_#/\\|]+""")
        val trailingDigitsPattern: Pattern = Pattern.compile("""\s+\d+$""")
        val whitespacePattern: Pattern = Pattern.compile("""\s+""")
    }
}
