/*
 * Exact integer-based money parsing, formatting, and balance calculation helpers.
 * Monetary values are always represented as Long paise; floating-point types are never used.
 */
package com.mizuq.domain.money

/**
 * Utilities for parsing, formatting, and combining INR amounts in paise.
 */
public object Money {
    /** Number of paise in one Indian Rupee. */
    public const val PAISE_PER_RUPEE: Long = 100L

    /** Indian Rupee currency symbol. */
    public const val INR_SYMBOL: String = "\u20B9"

    private const val MAX_DECIMAL_DIGITS = 2
    private const val FIRST_GROUP_SIZE = 3
    private const val SUBSEQUENT_GROUP_SIZE = 2

    private val currencyPrefixRegex = Regex("""(?i)^(?:INR|RS\.?|₹)\s*""")

    /**
     * Parses a textual rupee amount (for example `"1,23,456.78"`, `"Rs. 500"`, `"INR 1250.5"`,
     * `"₹99"`) into non-negative [Long] paise without using floating-point arithmetic.
     *
     * Returns `null` if the input is blank, negative, malformed, has more than 2 decimal places,
     * contains misplaced commas, or overflows [Long].
     */
    public fun parsePaise(raw: String): Long? {
        val cleaned =
            currencyPrefixRegex
                .replace(raw.trim(), "")
                .trim()
                .takeIf { it.isNotEmpty() && !it.startsWith("-") && !it.startsWith("+") }
                ?.let(::stripAndValidateCommas)
                ?: return null

        val (integerPart, fractionPart) = splitDecimalParts(cleaned) ?: return null
        val rupees = integerPart.toLongOrNull() ?: return null
        val paise =
            when (fractionPart.length) {
                0 -> 0L
                1 -> (fractionPart[0] - '0').toLong() * 10L
                else -> (fractionPart[0] - '0').toLong() * 10L + (fractionPart[1] - '0').toLong()
            }

        return try {
            Math.addExact(Math.multiplyExact(rupees, PAISE_PER_RUPEE), paise)
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun splitDecimalParts(cleaned: String): Pair<String, String>? {
        val dotIndex = cleaned.indexOf('.')
        val integerPart: String
        val fractionPart: String
        if (dotIndex == -1) {
            integerPart = cleaned
            fractionPart = ""
        } else {
            if (cleaned.indexOf('.', dotIndex + 1) != -1) return null
            integerPart = cleaned.substring(0, dotIndex)
            fractionPart = cleaned.substring(dotIndex + 1)
        }
        val valid =
            integerPart.isNotEmpty() &&
                integerPart.all(::isAsciiDigit) &&
                fractionPart.length <= MAX_DECIMAL_DIGITS &&
                fractionPart.all(::isAsciiDigit)
        return if (valid) integerPart to fractionPart else null
    }

    /**
     * Formats [paise] using Indian digit grouping (e.g. `₹1,23,456.78`).
     *
     * @param paise Amount in paise (may be negative for net balances or deficits).
     * @param includeSymbol Whether to prefix the output with [INR_SYMBOL].
     * @param showTrailingZeroPaise Whether to always emit `.00` for whole rupee amounts.
     */
    public fun formatInr(
        paise: Long,
        includeSymbol: Boolean = true,
        showTrailingZeroPaise: Boolean = true,
    ): String {
        val isNegative = paise < 0L
        val absRupees: Long
        val absPaise: Long
        if (paise == Long.MIN_VALUE) {
            // Avoid overflow from -Long.MIN_VALUE (-9223372036854775808 paise).
            absRupees = -(paise / PAISE_PER_RUPEE)
            absPaise = -(paise % PAISE_PER_RUPEE)
        } else {
            val absTotal = kotlin.math.abs(paise)
            absRupees = absTotal / PAISE_PER_RUPEE
            absPaise = absTotal % PAISE_PER_RUPEE
        }

        val grouped = formatIndianGrouping(absRupees.toString())
        val fraction =
            if (absPaise == 0L && !showTrailingZeroPaise) {
                ""
            } else {
                ".${absPaise.toString().padStart(MAX_DECIMAL_DIGITS, '0')}"
            }
        val sign = if (isNegative) "-" else ""
        val symbol = if (includeSymbol) INR_SYMBOL else ""
        return "$sign$symbol$grouped$fraction"
    }

    /**
     * Applies Indian digit grouping (`12,34,567`) to a non-empty string of ASCII digits.
     */
    public fun formatIndianGrouping(integerDigits: String): String {
        require(integerDigits.isNotEmpty() && integerDigits.all(::isAsciiDigit)) {
            "integerDigits must be a non-empty string of ASCII digits."
        }
        if (integerDigits.length <= FIRST_GROUP_SIZE) return integerDigits

        val tail = integerDigits.substring(integerDigits.length - FIRST_GROUP_SIZE)
        val head = integerDigits.substring(0, integerDigits.length - FIRST_GROUP_SIZE)

        val groups = ArrayDeque<String>()
        var idx = head.length
        while (idx > 0) {
            val start = (idx - SUBSEQUENT_GROUP_SIZE).coerceAtLeast(0)
            groups.addFirst(head.substring(start, idx))
            idx = start
        }
        return "${groups.joinToString(",")},$tail"
    }

    /**
     * Computes an account balance in paise using exact checked integer arithmetic:
     * `openingBalance + income - expense + transfersIn - transfersOut`.
     *
     * @throws ArithmeticException if the result overflows [Long].
     */
    public fun computeAccountBalance(
        openingBalancePaise: Long,
        incomePaise: Long,
        expensePaise: Long,
        transfersInPaise: Long,
        transfersOutPaise: Long,
    ): Long {
        var balance = Math.addExact(openingBalancePaise, incomePaise)
        balance = Math.subtractExact(balance, expensePaise)
        balance = Math.addExact(balance, transfersInPaise)
        return Math.subtractExact(balance, transfersOutPaise)
    }

    private fun stripAndValidateCommas(value: String): String? {
        if (!value.contains(',')) return value
        val dotIndex = value.indexOf('.')
        val intPart = if (dotIndex == -1) value else value.substring(0, dotIndex)
        val fracPart = if (dotIndex == -1) "" else value.substring(dotIndex)
        if (fracPart.contains(',')) return null
        if (intPart.startsWith(',') || intPart.endsWith(',') || intPart.contains(",,")) return null

        val segments = intPart.split(',')
        // Accept both Indian grouping (e.g. 1,23,456) and international grouping (e.g. 123,456).
        val last = segments.last()
        val middleSegments = segments.drop(1).dropLast(1)
        val first = segments.first()
        val valid =
            last.length == FIRST_GROUP_SIZE &&
                first.isNotEmpty() && first.length <= FIRST_GROUP_SIZE &&
                middleSegments.all { it.length == SUBSEQUENT_GROUP_SIZE || it.length == FIRST_GROUP_SIZE }
        return if (valid) "${segments.joinToString("")}$fracPart" else null
    }

    private fun isAsciiDigit(ch: Char): Boolean = ch in '0'..'9'
}
