package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.model.*

class FinalExportAuditTest {
    private val rows = listOf(
        VaultItem(type = ItemType.LOGIN, title = "A", username = "same", password = " secret\r\n "),
        VaultItem(type = ItemType.LOGIN, title = "B", username = "same", password = "other"))

    @Test fun finalVerificationRejectsLostDuplicateAndChangedPasswordWithoutLeakingIt() {
        ConversionAudit.verifyRecords(rows, rows.reversed())
        for (changed in listOf(rows.take(1), listOf(rows[0], rows[0]),
            listOf(rows[0].copy(password = "changed"), rows[1]))) {
            val error = assertThrows(IllegalArgumentException::class.java) {
                ConversionAudit.verifyRecords(rows, changed)
            }
            assertFalse(error.message.orEmpty().contains("secret"))
        }
    }

    @Test fun generatedIdsAndDatesDoNotHideCredentialDifferences() {
        ConversionAudit.verifyRecords(rows, rows.map { it.copy(id = "generated", createdAt = 0, modifiedAt = 0) })
        assertThrows(IllegalArgumentException::class.java) {
            ConversionAudit.verifyRecords(rows, rows.map { it.copy(username = "different") })
        }
    }
}
