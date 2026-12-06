package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.codec.FieldOutcome
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*

class MigrationReviewTest {
    private fun login(id: String = "one", password: String = " original ") = VaultItem(
        id = id, type = ItemType.LOGIN, title = "Example", username = " user ", password = password,
        urls = listOf("https://example.invalid/login", "https://second.invalid"), notes = " note\r\n ")

    @Test fun repeatedImportRequiresReviewAndKeepBothHasUniqueIds() {
        val old = login()
        val bundle = VaultBundle("again.csv", FormatId.CHROME_CSV, listOf(old))
        val plan = ImportMerge.prepare(listOf(old), bundle)
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.conflicts.single().identical)
        assertEquals(1, ImportMerge.resolve(plan, mapOf(0 to MergeChoice.SKIP)).size)
        val both = ImportMerge.resolve(plan, mapOf(0 to MergeChoice.KEEP_BOTH))
        assertEquals(2, both.size)
        assertEquals(2, both.map { it.id }.toSet().size)
        assertEquals(old.password, both[1].password)
    }

    @Test fun changedPasswordIsConflictButTitleAloneIsNotIdentity() {
        val old = login()
        val incoming = login("new", "changed")
        val plan = ImportMerge.prepare(listOf(old), VaultBundle("new.csv", FormatId.CHROME_CSV, listOf(incoming)))
        assertFalse(plan.conflicts.single().identical)
        assertTrue("password" in plan.conflicts.single().changedFields)
        assertEquals("changed", ImportMerge.resolve(plan, mapOf(0 to MergeChoice.REPLACE)).single().password)
        val unrelated = incoming.copy(username = "different", urls = listOf("https://other.invalid"))
        assertTrue(ImportMerge.prepare(listOf(old), VaultBundle("other", FormatId.CHROME_CSV, listOf(unrelated))).conflicts.isEmpty())
    }

    @Test fun decisionsAreRequiredAndCancelledPlanDoesNotMutateStaging() {
        StagingRepository.clear()
        val old = login()
        StagingRepository.replaceWith(VaultBundle("old", FormatId.CHROME_CSV, listOf(old)))
        val plan = ImportMerge.prepare(StagingRepository.state.value.items,
            VaultBundle("new", FormatId.CHROME_CSV, listOf(login("new", "changed"))))
        assertThrows(IllegalArgumentException::class.java) { ImportMerge.resolve(plan, emptyMap()) }
        assertEquals(old.password, StagingRepository.state.value.items.single().password)
        StagingRepository.clear()
    }

    @Test fun firefoxAuditLocatesDroppedFieldsAndKeepsPasswordWhitespace() {
        val report = ConversionAudit.inspect(login(), FormatId.FIREFOX_CSV)
        assertTrue(report.outputCount > 0)
        assertEquals(FieldOutcome.PRESERVED, report.fields.single { it.key == "password" }.outcome)
        assertEquals(FieldOutcome.LOST, report.fields.single { it.key == "notes" }.outcome)
        assertEquals(FieldOutcome.CHANGED, report.fields.single { it.key == "urls" }.outcome)
        assertFalse(report.toString().contains(" original "))
    }

    @Test fun unsupportedNoteAndHotpAreReportedAsSkipped() {
        val note = VaultItem(type = ItemType.NOTE, title = "Note", notes = "synthetic")
        assertEquals(0, ConversionAudit.inspect(note, FormatId.CHROME_CSV).outputCount)
        val hotp = VaultItem(type = ItemType.TOTP, title = "Counter",
            totp = OtpCredential("JBSWY3DPEHPK3PXP", otpType = OtpType.HOTP, counter = 42))
        assertEquals(0, ConversionAudit.inspect(hotp, FormatId.CXF_JSON).outputCount)
        assertEquals(FieldOutcome.LOST, ConversionAudit.inspect(hotp, FormatId.CXF_JSON).fields.single { it.key == "otp.secret" }.outcome)
    }

    @Test fun verifiedOutputCountsReadableRecordsAndPreservesPassword() {
        val source = listOf(login(), VaultItem(type = ItemType.NOTE, title = "Note", notes = "note"))
        for (format in listOf(FormatId.VIA_CSV, FormatId.BITWARDEN_JSON, FormatId.KEEPASS_KDBX, FormatId.MONICA_ZIP_ENCRYPTED)) {
            val output = ConversionAudit.exportVerified(source, format, "test master")
            val restored = takagi.ru.rosettapass.codec.FormatRegistry.importBytes(output.bytes, "output", format, "test master")
            assertEquals(restored.items.size, output.readableCount)
            assertEquals(source[0].password, restored.items.single { it.username == source[0].username }.password)
            output.bytes.fill(0)
        }
    }

    @Test fun duplicateWithinNewFileIsReviewedBeforeReplacingExistingData() {
        val old = login()
        val bundle = VaultBundle("new.csv", FormatId.CHROME_CSV, listOf(login("a", "new"), login("a", "new")))
        val plan = ImportMerge.prepare(listOf(old), bundle, replaceAll = true)
        assertEquals(listOf(1), plan.conflicts.map { it.incomingIndex })
        assertEquals("new", ImportMerge.resolve(plan, mapOf(1 to MergeChoice.SKIP)).single().password)
        assertEquals(old.password, plan.baseline.single().password)
    }

    @Test fun ambiguousIdentityCannotReplaceMultipleAccounts() {
        val plan = ImportMerge.prepare(listOf(login("a"), login("b", "another")),
            VaultBundle("new.csv", FormatId.CHROME_CSV, listOf(login("c", "new"))))
        assertFalse(plan.conflicts.single().canReplace)
        assertThrows(IllegalArgumentException::class.java) { ImportMerge.resolve(plan, mapOf(0 to MergeChoice.REPLACE)) }
    }

    @Test fun staleMergeCannotOverwriteStagingAndSelectionRemainsIndependent() {
        StagingRepository.clear()
        StagingRepository.replaceWith(VaultBundle("old", FormatId.CHROME_CSV, listOf(login())))
        val plan = ImportMerge.prepare(StagingRepository.state.value.items,
            VaultBundle("new", FormatId.CHROME_CSV, listOf(login())))
        StagingRepository.applyMerge(plan, mapOf(0 to MergeChoice.KEEP_BOTH))
        val items = StagingRepository.state.value.items
        StagingRepository.toggleItem(items.first().id)
        assertEquals(listOf(items.last()), StagingRepository.state.value.selectedItems)
        assertThrows(IllegalArgumentException::class.java) { StagingRepository.applyMerge(plan, mapOf(0 to MergeChoice.SKIP)) }
        StagingRepository.clear()
    }

    @Test fun tenThousandUniqueRecordsDoNotCreateConflicts() {
        val rows = (0 until 10_000).map { login("$it").copy(username = "user$it") }
        val plan = ImportMerge.prepare(rows, VaultBundle("again", FormatId.CHROME_CSV, rows))
        assertEquals(10_000, plan.conflicts.size)
        assertEquals(10_000, ImportMerge.resolve(plan, plan.conflicts.associate { it.incomingIndex to MergeChoice.SKIP }).size)
    }

    @Test fun keepassCardFieldsAreReportedAsMappedAndSecretsStayOutOfReport() {
        val card = VaultItem(type = ItemType.CARD, title = "Synthetic card",
            card = CardCredential(number = "4111111111111111", code = "123", expMonth = "02", expYear = "2030"))
        val report = ConversionAudit.inspect(card, FormatId.KEEPASS_KDBX)
        assertEquals(FieldOutcome.MAPPED, report.fields.single { it.key == "card.number" }.outcome)
        assertEquals(FieldOutcome.MAPPED, report.fields.single { it.key == "card.month" }.outcome)
        assertFalse(report.toString().contains("4111111111111111"))
    }
}
