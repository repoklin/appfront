package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ComposeAppCommonTest {
    @Test
    fun passwordGeneratorRespectsLengthAndCharacterClasses() {
        val options = PasswordOptions(length = 32, upper = true, lower = true, numbers = true, symbols = true)
        repeat(100) {
            val password = PasswordGenerator.generate(options)
            assertEquals(32, password.length)
            assertTrue(password.any { it in "ABCDEFGHJKLMNPQRSTUVWXYZ" })
            assertTrue(password.any { it in "abcdefghijkmnopqrstuvwxyz" })
            assertTrue(password.any { it in "23456789" })
            assertTrue(password.any { it in "!@#\$%^&*()-_=+[]{}" })
        }
    }

    @Test
    fun passwordGeneratorRejectsEmptyCharacterSelection() {
        assertFailsWith<IllegalArgumentException> {
            PasswordGenerator.generate(PasswordOptions(upper = false, lower = false, numbers = false, symbols = false))
        }
    }

    @Test
    fun passwordGeneratorRejectsOutOfRangeLength() {
        assertFailsWith<IllegalArgumentException> { PasswordGenerator.generate(PasswordOptions(length = 7)) }
        assertFailsWith<IllegalArgumentException> { PasswordGenerator.generate(PasswordOptions(length = 65)) }
    }
}
