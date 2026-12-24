package com.mizuq.addon.gmail

/**
 * Minimal pure-Kotlin HTML-to-plain-text extractor for bank alert emails.
 * Strips `<script>`/`<style>` blocks, turns block/line-break tags into newlines, decodes common
 * HTML entities (including the INR symbol), and collapses excess whitespace.
 */
object EmailHtmlToText {
    private val scriptOrStyleRegex = Regex("""(?is)<(?:script|style)\b[^>]*>.*?</(?:script|style)>""")
    private val commentRegex = Regex("""(?s)<!--.*?-->""")
    private val lineBreakRegex = Regex("""(?i)<(?:br\s*/?|/p|/div|/tr|/li|/h[1-6])>""")
    private val tagRegex = Regex("""(?s)<[^>]+>""")
    private val numericDecRegex = Regex("""&#(\d+);""")
    private val numericHexRegex = Regex("""&#[xX]([0-9a-fA-F]+);""")
    private val spacesRegex = Regex("""[ \t\u00A0]+""")
    private val multiNewlineRegex = Regex("""\n{3,}""")

    fun convert(html: String): String {
        if (html.isBlank()) return ""
        var text = scriptOrStyleRegex.replace(html, " ")
        text = commentRegex.replace(text, " ")
        text = lineBreakRegex.replace(text, "\n")
        text = tagRegex.replace(text, " ")
        text = decodeEntities(text)
        return text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { spacesRegex.replace(it, " ").trim() }
            .joinToString("\n")
            .let { multiNewlineRegex.replace(it, "\n\n").trim() }
    }

    private fun decodeEntities(input: String): String {
        var out =
            input
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&rupee;", "₹")
        out =
            numericDecRegex.replace(out) { m ->
                m.groupValues[1]
                    .toIntOrNull()
                    ?.takeIf { it in 32..0x10FFFF }
                    ?.let { String(Character.toChars(it)) } ?: m.value
            }
        out =
            numericHexRegex.replace(out) { m ->
                m.groupValues[1]
                    .toIntOrNull(16)
                    ?.takeIf { it in 32..0x10FFFF }
                    ?.let { String(Character.toChars(it)) } ?: m.value
            }
        return out
    }
}
