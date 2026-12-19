package org.repoklin.appfront

/**
 * Strict RFC 4648 Base64 codec for binary vault envelopes.
 * This implementation is common-code only and accepts the padded standard alphabet.
 */
internal object VaultBase64 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val reverse = IntArray(128) { -1 }.also { table ->
        ALPHABET.forEachIndexed { index, char -> table[char.code] = index }
    }

    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val output = StringBuilder(((bytes.size + 2) / 3) * 4)
        var index = 0
        while (index < bytes.size) {
            val first = bytes[index++].toInt() and 0xff
            val hasSecond = index < bytes.size
            val second = if (hasSecond) bytes[index++].toInt() and 0xff else 0
            val hasThird = index < bytes.size
            val third = if (hasThird) bytes[index++].toInt() and 0xff else 0

            output.append(ALPHABET[first ushr 2])
            output.append(ALPHABET[((first and 0x03) shl 4) or (second ushr 4)])
            output.append(if (hasSecond) ALPHABET[((second and 0x0f) shl 2) or (third ushr 6)] else '=')
            output.append(if (hasThird) ALPHABET[third and 0x3f] else '=')
        }
        return output.toString()
    }

    fun decode(value: String): ByteArray {
        require(value.isNotEmpty() && value.length % 4 == 0) { "Invalid Base64 length" }
        val padding = when {
            value.endsWith("==") -> 2
            value.endsWith("=") -> 1
            else -> 0
        }
        val output = ByteArray((value.length / 4) * 3 - padding)
        var outputIndex = 0
        var index = 0
        while (index < value.length) {
            val lastBlock = index == value.length - 4
            val c0 = value[index++]
            val c1 = value[index++]
            val c2 = value[index++]
            val c3 = value[index++]

            val a = digit(c0)
            val b = digit(c1)
            val c = if (c2 == '=' && lastBlock) 0 else digit(c2)
            val d = if (c3 == '=' && lastBlock) 0 else digit(c3)

            require(c2 != '=' || (lastBlock && c3 == '=')) { "Invalid Base64 padding" }
            require(c3 != '=' || lastBlock) { "Invalid Base64 padding" }
            if (outputIndex < output.size) output[outputIndex++] = ((a shl 2) or (b ushr 4)).toByte()
            if (outputIndex < output.size) output[outputIndex++] = (((b and 0x0f) shl 4) or (c ushr 2)).toByte()
            if (outputIndex < output.size) output[outputIndex++] = (((c and 0x03) shl 6) or d).toByte()
        }
        return output
    }

    private fun digit(char: Char): Int {
        require(char.code < reverse.size && reverse[char.code] >= 0) { "Invalid Base64 character" }
        return reverse[char.code]
    }
}
