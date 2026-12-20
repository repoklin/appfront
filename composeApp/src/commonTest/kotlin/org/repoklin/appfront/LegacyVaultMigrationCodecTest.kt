package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LegacyVaultMigrationCodecTest {
    @Test
    fun parsesTheKnownLegacyPostgresApiRecordShape() {
        val json = legacyExport(
            id = "12345678-1234-4234-8234-123456789abc",
            kind = "CREDENTIAL",
            title = "Old email account",
            payload = """{"subtitle":"owner@example.test","username":"owner@example.test","secret":"legacy-password","seedPhrase":"","network":"","otpSecret":"legacy-otp","holder":"","bankOrIssuer":"","accountOrCardNumber":"","securityCode":"","expiry":"","docNumber":"","url":"https://example.test","note":"legacy note"}""",
            favorite = true
        )

        val result = LegacyVaultMigrationCodec.parse(json)

        assertEquals(1, result.size)
        val item = result.single()
        assertEquals("12345678123442348234123456789abc", item.id)
        assertEquals(VaultKind.CREDENTIAL, item.kind)
        assertEquals("Old email account", item.title)
        assertEquals("owner@example.test", item.username)
        assertEquals("legacy-password", item.secret)
        assertEquals("legacy-otp", item.otpSecret)
        assertEquals("legacy note", item.note)
        assertTrue(item.favorite)
    }

    @Test
    fun acceptsTheOldThirtyTwoHexIdFormatWithoutChangingIt() {
        val json = legacyExport(id = "0123456789abcdef0123456789abcdef")

        val item = LegacyVaultMigrationCodec.parse(json).single()

        assertEquals("0123456789abcdef0123456789abcdef", item.id)
    }

    @Test
    fun rejectsUnknownOrActualEncryptionIVValuesInsteadOfGuessing() {
        val unknownMarker = legacyExport(iv = "random-gcm-nonce")
        val error = assertFailsWith<IllegalArgumentException> {
            LegacyVaultMigrationCodec.parse(unknownMarker)
        }
        assertTrue(error.message.orEmpty().contains("recognized"))

        val actualEncryptedLookingPayload = legacyExport(
            iv = "v1-kmp",
            payload = "not a JSON object"
        )
        assertFailsWith<IllegalArgumentException> {
            LegacyVaultMigrationCodec.parse(actualEncryptedLookingPayload)
        }
    }

    @Test
    fun rejectsUnknownFieldsAndEmptyDetailObjects() {
        assertFailsWith<IllegalArgumentException> {
            LegacyVaultMigrationCodec.parse(legacyExport(payload = """{"futureSecret":"value"}"""))
        }
        assertFailsWith<IllegalArgumentException> {
            LegacyVaultMigrationCodec.parse(legacyExport(payload = "{}"))
        }
    }

    @Test
    fun rejectsMalformedRowsAndUnknownKinds() {
        assertFailsWith<IllegalStateException> {
            LegacyVaultMigrationCodec.parse("""[{"id":"bad"}]""")
        }
        assertFailsWith<IllegalStateException> {
            LegacyVaultMigrationCodec.parse(legacyExport(kind = "UNKNOWN_KIND"))
        }
        assertFailsWith<IllegalStateException> {
            LegacyVaultMigrationCodec.parse(legacyExport(id = "not-a-uuid"))
        }
    }

    @Test
    fun rejectsEmptyOrExcessiveLegacyExports() {
        assertFailsWith<IllegalArgumentException> {
            LegacyVaultMigrationCodec.parse("[]")
        }
        assertFailsWith<IllegalArgumentException> {
            LegacyVaultMigrationCodec.parse(" ")
        }
    }

    private fun legacyExport(
        id: String = "12345678-1234-4234-8234-123456789abc",
        kind: String = "NOTE",
        title: String = "Legacy note",
        payload: String = """{"subtitle":"Legacy","note":"plaintext legacy note"}""",
        iv: String = "v1-kmp",
        favorite: Boolean = false
    ): String = SimpleJson.objectJson(
        "id" to id,
        "kind" to kind,
        "title" to title,
        "encryptedPayload" to payload,
        "iv" to iv,
        "favorite" to favorite
    ).let { "[$it]" }
}
