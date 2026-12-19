package org.repoklin.appfront

import dev.whyoleg.cryptography.random.CryptographyRandom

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
        require(options.length in 8..64) { "Password length must be between 8 and 64 characters." }
        val selected = buildList {
            if (options.upper) add(UPPER)
            if (options.lower) add(LOWER)
            if (options.numbers) add(DIGITS)
            if (options.symbols) add(SYMBOLS)
        }
        require(selected.isNotEmpty()) { "Select at least one character class." }
        require(options.length >= selected.size) { "Password length is too short for the selected character classes." }

        val random = CryptographyRandom.Default
        val result = ArrayList<Char>(options.length)
        selected.forEach { alphabet -> result += alphabet[random.nextInt(alphabet.length)] }
        val pool = selected.joinToString(separator = "")
        while (result.size < options.length) result += pool[random.nextInt(pool.length)]

        // Fisher-Yates with the same platform CSPRNG; Random.nextInt(bound) is unbiased.
        for (index in result.lastIndex downTo 1) {
            val other = random.nextInt(index + 1)
            val temp = result[index]
            result[index] = result[other]
            result[other] = temp
        }
        return result.joinToString(separator = "")
    }
}
