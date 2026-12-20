package org.repoklin.appfront

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CsvCodecTest {
    @Test
    fun parsesUtf8BomQuotedCommasEscapedQuotesAndMultilineFields() {
        val rows = CsvCodec.parseRows(
            "\uFEFFtitle,note\r\nSecure entry,\"line one, line two\nShe said \"\"keep it safe\"\"\"\r\n"
        )

        assertEquals(2, rows.size)
        assertEquals("Secure entry", rows[1][0])
        assertEquals("line one, line two\nShe said \"keep it safe\"", rows[1][1])
    }

    @Test
    fun importsCredentialRowsWithoutLosingQuotedValues() {
        val items = CsvCodec.importCsv(
            "username,title,password,note,url,otpUrl\n" +
                "alice,Email,\"p,ass\" ,\"private, note\",https://example.com,otpauth://totp/example"
        )

        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(VaultKind.CREDENTIAL, item.kind)
        assertEquals("Email", item.title)
        assertEquals("p,ass", item.secret)
        assertEquals("private, note", item.note)
        assertEquals("alice", item.username)
    }

    @Test
    fun exportedCredentialCsvCanBeParsedBackWithSpecialCharacters() {
        val original = VaultItem(
            id = "entry-1",
            kind = VaultKind.CREDENTIAL,
            title = "Mail, personal",
            subtitle = "alice",
            username = "alice@example.com",
            secret = "p,ass\"word",
            note = "line one\nline two"
        )

        val csv = CsvCodec.exportCsv(listOf(original), VaultKind.CREDENTIAL)
        val rows = CsvCodec.parseRows(csv)

        assertEquals(2, rows.size)
        assertEquals(
            listOf(original.username, original.title, original.secret, original.note, original.url, original.otpSecret),
            rows[1]
        )
    }

    @Test
    fun emptyAndBlankInputDoesNotCreateRecords() {
        assertTrue(CsvCodec.importCsv("").isEmpty())
        assertTrue(CsvCodec.importCsv("title,note\n\n   ,   ").isEmpty())
    }
}
