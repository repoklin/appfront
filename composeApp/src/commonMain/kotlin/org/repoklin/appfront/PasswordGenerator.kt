package org.repoklin.appfront

import kotlin.random.Random

data class PasswordOptions(
    val length: Int = 20,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val numbers: Boolean = true,
    val symbols: Boolean = true
)

object PasswordGenerator {
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{}"

    fun generate(options: PasswordOptions = PasswordOptions()): String {
        val pool = buildString {
            if (options.upper) append(UPPER)
            if (options.lower) append(LOWER)
            if (options.numbers) append(DIGITS)
            if (options.symbols) append(SYMBOLS)
        }.ifEmpty { LOWER + UPPER + DIGITS }

        val len = options.length.coerceIn(8, 64)
        return buildString(len) {
            repeat(len) {
                append(pool[Random.nextInt(pool.length)])
            }
        }
    }
}
