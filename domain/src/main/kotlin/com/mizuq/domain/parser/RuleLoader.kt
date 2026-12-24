/*
 * Data models and TOML loader for bank parsing templates and reject rules.
 * All regular expressions are compiled with RE2/J to guarantee linear-time evaluation.
 */
package com.mizuq.domain.parser

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParseChannel
import org.tomlj.Toml
import org.tomlj.TomlArray
import org.tomlj.TomlParseResult
import org.tomlj.TomlTable
import java.nio.file.Files
import java.nio.file.Path
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.readText

/** Error thrown when rule files fail TOML parsing or schema validation. */
public class RuleLoadException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** Compiled reject rule that filters out non-transaction messages (OTPs, promos, balance alerts). */
public data class RejectRule(
    public val name: String,
    public val reason: String,
    public val channel: ParseChannel?,
    public val pattern: Pattern,
)

/** Compiled transaction extraction template belonging to a single bank rule set. */
public data class BankTemplate(
    public val name: String,
    public val channel: ParseChannel,
    public val direction: Direction,
    public val pattern: Pattern,
    public val captureGroups: Set<String>,
    public val dateFormatters: List<DateTimeFormatter>,
)

/** Compiled sender matchers and ordered templates for a single bank. */
public data class BankRuleSet(
    public val id: String,
    public val senderPatterns: List<Pattern>,
    public val emailSenders: Set<String>,
    public val templates: List<BankTemplate>,
)

/** Complete validated rule bundle consumed by [MessageParser]. */
public data class RuleBundle(
    public val rejectRules: List<RejectRule>,
    public val banks: List<BankRuleSet>,
)

/**
 * Loads and validates `_reject.toml` and `<bank>.toml` files into a [RuleBundle].
 */
public object RuleLoader {
    private const val REJECT_FILE_NAME = "_reject.toml"
    private const val MERCHANTS_FILE_NAME = "merchants.toml"
    private val recognizedGroups: Set<String> =
        setOf(
            "amount",
            "account",
            "merchant",
            "ref",
            "date",
            "balance",
        )

    /**
     * Loads all rule files from [rulesDirectory].
     * Skips `merchants.toml` (handled separately by merchant normalization in Step 10).
     */
    public fun loadFromDirectory(rulesDirectory: Path): RuleBundle {
        if (!Files.isDirectory(rulesDirectory)) {
            throw RuleLoadException("Rules directory does not exist or is not a directory: $rulesDirectory")
        }

        val rejectPath = rulesDirectory.resolve(REJECT_FILE_NAME)
        val rejectToml =
            if (Files.isRegularFile(rejectPath)) {
                rejectPath.readText(Charsets.UTF_8)
            } else {
                throw RuleLoadException("Missing required reject rules file: $rejectPath")
            }

        val bankTomls = sortedMapOf<String, String>()
        Files.list(rulesDirectory).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.extension == "toml" }
                .filter { it.name != REJECT_FILE_NAME && it.name != MERCHANTS_FILE_NAME }
                .forEach { file ->
                    bankTomls[file.name] = file.readText(Charsets.UTF_8)
                }
        }
        return load(rejectToml = rejectToml, bankTomls = bankTomls)
    }

    /**
     * Loads and validates rules from raw TOML strings (suitable for Android assets or tests).
     */
    public fun load(
        rejectToml: String,
        bankTomls: Map<String, String>,
    ): RuleBundle {
        val rejectRules = parseRejectRules(REJECT_FILE_NAME, rejectToml)
        val seenBankIds = mutableSetOf<String>()
        val banks =
            bankTomls.toSortedMap().map { (fileName, content) ->
                val bank = parseBankRuleSet(fileName, content)
                if (!seenBankIds.add(bank.id)) {
                    throw RuleLoadException("Duplicate bank id '${bank.id}' found in $fileName.")
                }
                bank
            }
        return RuleBundle(rejectRules = rejectRules, banks = banks)
    }

    private fun parseRejectRules(
        fileName: String,
        content: String,
    ): List<RejectRule> {
        val doc = parseToml(fileName, content)
        val rulesArray =
            doc.getArray("rules")
                ?: throw RuleLoadException("$fileName: missing required [[rules]] array.")

        val seenNames = mutableSetOf<String>()
        val rules = mutableListOf<RejectRule>()
        for (i in 0 until rulesArray.size()) {
            val table = requireTableAt(fileName, "rules", rulesArray, i)
            val name = requireNonBlankString(fileName, table, "name", "rules[$i]")
            if (!seenNames.add(name)) {
                throw RuleLoadException("$fileName: duplicate reject rule name '$name'.")
            }
            val reason = requireNonBlankString(fileName, table, "reason", "rules[$i] ($name)")
            val channelRaw = table.getString("channel")?.trim()?.lowercase(Locale.ROOT)
            val channel =
                when (channelRaw) {
                    null, "all" -> null

                    "sms" -> ParseChannel.SMS

                    "email" -> ParseChannel.EMAIL

                    else -> throw RuleLoadException(
                        "$fileName: invalid channel '$channelRaw' in reject rule '$name' " +
                            "(expected sms, email, or all).",
                    )
                }
            val patternRaw = requireNonBlankString(fileName, table, "pattern", "rules[$i] ($name)")
            val compiled = compileRe2(fileName, "reject rule '$name'", patternRaw)
            rules += RejectRule(name = name, reason = reason, channel = channel, pattern = compiled)
        }
        return rules
    }

    private fun parseBankRuleSet(
        fileName: String,
        content: String,
    ): BankRuleSet {
        val doc = parseToml(fileName, content)
        val id = requireNonBlankString(fileName, doc, "id", "root").lowercase(Locale.ROOT)

        val senderPatternsArray = doc.getArray("sender_patterns")
        val senderPatterns =
            if (senderPatternsArray != null) {
                parseStringList(fileName, "sender_patterns", senderPatternsArray).mapIndexed { idx, raw ->
                    compileRe2(fileName, "sender_patterns[$idx]", raw)
                }
            } else {
                emptyList()
            }

        val emailSendersArray = doc.getArray("email_senders")
        val emailSenders =
            if (emailSendersArray != null) {
                parseStringList(fileName, "email_senders", emailSendersArray)
                    .map { it.trim().lowercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() }
                    .toSet()
            } else {
                emptySet()
            }

        if (senderPatterns.isEmpty() && emailSenders.isEmpty()) {
            throw RuleLoadException(
                "$fileName ($id): must specify at least one sender_patterns or email_senders entry.",
            )
        }

        val templatesArray =
            doc.getArray("templates")
                ?: throw RuleLoadException("$fileName ($id): missing required [[templates]] array.")
        val templates = parseTemplates(fileName, id, templatesArray)
        if (templates.isEmpty()) {
            throw RuleLoadException("$fileName ($id): must define at least one template.")
        }

        return BankRuleSet(
            id = id,
            senderPatterns = senderPatterns,
            emailSenders = emailSenders,
            templates = templates,
        )
    }

    private fun parseTemplates(
        fileName: String,
        bankId: String,
        array: TomlArray,
    ): List<BankTemplate> {
        val seenNames = mutableSetOf<String>()
        return (0 until array.size()).map { i ->
            val table = requireTableAt(fileName, "templates", array, i)
            val template = parseSingleTemplate(fileName, bankId, i, table)
            if (!seenNames.add(template.name)) {
                throw RuleLoadException("$fileName ($bankId): duplicate template name '${template.name}'.")
            }
            template
        }
    }

    private fun parseSingleTemplate(
        fileName: String,
        bankId: String,
        index: Int,
        table: TomlTable,
    ): BankTemplate {
        val name = requireNonBlankString(fileName, table, "name", "$bankId.templates[$index]")
        val channel = parseTemplateChannel(fileName, bankId, name, table.getString("channel"))
        val directionRaw = requireNonBlankString(fileName, table, "direction", "$bankId/$name").lowercase(Locale.ROOT)
        val direction = parseTemplateDirection(fileName, bankId, name, directionRaw)

        val patternRaw = requireNonBlankString(fileName, table, "pattern", "$bankId/$name")
        val groups = extractNamedGroups(patternRaw)
        validateTemplateGroups(fileName, bankId, name, groups)
        val compiled = compileRe2(fileName, "template '$bankId/$name'", patternRaw)

        val dateFormatsArray = table.getArray("date_formats")
        val dateFormatters =
            if (dateFormatsArray != null) {
                parseStringList(fileName, "$bankId/$name.date_formats", dateFormatsArray).map { fmt ->
                    compileDateFormatter(fileName, "$bankId/$name", fmt)
                }
            } else {
                emptyList()
            }

        return BankTemplate(
            name = name,
            channel = channel,
            direction = direction,
            pattern = compiled,
            captureGroups = groups,
            dateFormatters = dateFormatters,
        )
    }

    private fun parseTemplateChannel(
        fileName: String,
        bankId: String,
        name: String,
        raw: String?,
    ): ParseChannel =
        when (val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: "sms") {
            "sms" -> ParseChannel.SMS

            "email" -> ParseChannel.EMAIL

            else -> throw RuleLoadException(
                "$fileName ($bankId/$name): invalid channel '$normalized' (expected sms or email).",
            )
        }

    private fun parseTemplateDirection(
        fileName: String,
        bankId: String,
        name: String,
        raw: String,
    ): Direction =
        when (raw) {
            "debit" -> Direction.DEBIT

            "credit" -> Direction.CREDIT

            else -> throw RuleLoadException(
                "$fileName ($bankId/$name): invalid direction '$raw' (expected debit or credit).",
            )
        }

    private fun validateTemplateGroups(
        fileName: String,
        bankId: String,
        name: String,
        groups: Set<String>,
    ) {
        if ("amount" !in groups) {
            throw RuleLoadException(
                "$fileName ($bankId/$name): template pattern must declare a (?P<amount>...) named group.",
            )
        }
        val unknownGroups = groups - recognizedGroups
        if (unknownGroups.isNotEmpty()) {
            throw RuleLoadException(
                "$fileName ($bankId/$name): unrecognized named group(s) ${unknownGroups.sorted()}. " +
                    "Allowed: ${recognizedGroups.sorted()}.",
            )
        }
    }

    private fun parseToml(
        fileName: String,
        content: String,
    ): TomlParseResult {
        val parsed = Toml.parse(content)
        if (parsed.hasErrors()) {
            val details =
                parsed.errors().joinToString("; ") { err ->
                    val pos = err.position()
                    "line ${pos.line()}, col ${pos.column()}: ${err.message}"
                }
            throw RuleLoadException("$fileName: invalid TOML syntax ($details).")
        }
        return parsed
    }

    private fun requireTableAt(
        fileName: String,
        key: String,
        array: TomlArray,
        index: Int,
    ): TomlTable {
        val item = array.get(index)
        return item as? TomlTable
            ?: throw RuleLoadException("$fileName: expected table at $key[$index].")
    }

    private fun requireNonBlankString(
        fileName: String,
        table: TomlTable,
        key: String,
        context: String,
    ): String {
        val value = table.getString(key)
        if (value == null || value.isBlank()) {
            throw RuleLoadException("$fileName ($context): missing or blank required string '$key'.")
        }
        return value.trim()
    }

    private fun parseStringList(
        fileName: String,
        key: String,
        array: TomlArray,
    ): List<String> =
        (0 until array.size()).map { idx ->
            val element = array.get(idx)
            if (element is String && element.isNotBlank()) {
                element
            } else {
                throw RuleLoadException("$fileName: expected non-blank string at $key[$idx].")
            }
        }

    private fun compileRe2(
        fileName: String,
        label: String,
        rawPattern: String,
    ): Pattern =
        try {
            Pattern.compile(rawPattern)
        } catch (e: PatternSyntaxException) {
            throw RuleLoadException("$fileName ($label): invalid RE2/J pattern: ${e.message}", e)
        }

    private fun compileDateFormatter(
        fileName: String,
        label: String,
        rawFormat: String,
    ): DateTimeFormatter =
        try {
            DateTimeFormatter
                .ofPattern(rawFormat, Locale.ENGLISH)
                .withResolverStyle(ResolverStyle.SMART)
        } catch (e: IllegalArgumentException) {
            throw RuleLoadException("$fileName ($label): invalid date format '$rawFormat': ${e.message}", e)
        }

    /**
     * Extracts RE2 named capture group names (`(?P<name>...)`) without invoking regexes.
     * Skips escaped characters and character classes (`[...]`) to avoid false positives.
     */
    internal fun extractNamedGroups(pattern: String): Set<String> {
        val groups = mutableSetOf<String>()
        var i = 0
        var inCharClass = false
        while (i < pattern.length) {
            val ch = pattern[i]
            i =
                when {
                    ch == '\\' -> {
                        i + 2
                    }

                    inCharClass -> {
                        if (ch == ']') inCharClass = false
                        i + 1
                    }

                    ch == '[' -> {
                        inCharClass = true
                        i + 1
                    }

                    pattern.startsWith("(?P<", i) -> {
                        val end = pattern.indexOf('>', i + 4)
                        if (end > i + 4) {
                            groups += pattern.substring(i + 4, end)
                            end + 1
                        } else {
                            i + 1
                        }
                    }

                    else -> {
                        i + 1
                    }
                }
        }
        return groups
    }
}
