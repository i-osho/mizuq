/*
 * Cryptographic hashing helpers used for privacy-preserving deduplication keys.
 */
package com.mizuq.domain.util

import java.security.MessageDigest

/**
 * Pure JVM hashing utilities.
 */
public object Hashing {
    private val hexChars = "0123456789abcdef".toCharArray()

    /**
     * Returns the lowercase hexadecimal SHA-256 digest of [input] encoded as UTF-8.
     */
    public fun sha256Hex(input: String): String {
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest(input.toByteArray(Charsets.UTF_8))
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }
}
