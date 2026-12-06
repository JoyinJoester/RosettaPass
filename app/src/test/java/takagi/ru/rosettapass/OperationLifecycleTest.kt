package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import takagi.ru.rosettapass.codec.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import java.io.ByteArrayInputStream
import java.util.concurrent.CancellationException

class OperationLifecycleTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun successiveSharesKeepIndependentContentsUntilExpiryOrWipe() {
        var time = 1700000000000L
        val cache = ShareExportCache(temporary.root) { time }
        val first = cache.create("same.json", "first synthetic export".toByteArray())
        time += 1000
        val second = cache.create("same.json", "second synthetic export".toByteArray())
        assertNotEquals(first, second)
        assertEquals("first synthetic export", first.readText())
        time += ShareExportCache.TTL_MILLIS - 1000
        assertThrows(IllegalArgumentException::class.java) { cache.requireReadable(first) }
        cache.requireReadable(second)
        cache.prune(); assertFalse(first.exists()); assertTrue(second.exists())
        cache.clear(); assertFalse(second.exists())
    }

    @Test fun cacheLimitDoesNotSilentlyDeleteFilesStillBeingShared() {
        val cache = ShareExportCache(temporary.root)
        val files = (1..ShareExportCache.MAX_FILES).map { cache.create("synthetic.txt", byteArrayOf(1)) }
        assertThrows(IllegalArgumentException::class.java) { cache.create("extra.txt", byteArrayOf(2)) }
        assertTrue(files.all { it.exists() })
        assertThrows(IllegalArgumentException::class.java) { cache.create("../outside.txt", byteArrayOf(3)) }
    }

    @Test fun cancelledReadStopsAtChunkBoundaryAndNextTaskIsUnaffected() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            ConversionWork.run({ if (++calls == 4) throw CancellationException() }) {
                ByteArrayInputStream(ByteArray(1024 * 1024)).readVaultBytes()
            }
        }
        assertArrayEquals(byteArrayOf(1, 2), ByteArrayInputStream(byteArrayOf(1, 2)).readVaultBytes())
    }

    @Test fun cancelledCsvAndMergeLeaveStagingUnchanged() {
        val old = VaultItem(type = ItemType.LOGIN, title = "Synthetic existing", password = " keep ")
        StagingRepository.replaceWith(VaultBundle("old", FormatId.CHROME_CSV, listOf(old)))
        try {
            val csv = "name,url,username,password\n" + (0..1000).joinToString("\n") { "Row$it,https://example.invalid,user$it,pass$it" }
            var calls = 0
            assertThrows(CancellationException::class.java) {
                ConversionWork.run({ if (++calls > 20) throw CancellationException() }) {
                    FormatRegistry.importBytes(csv.toByteArray(), "large.csv")
                }
            }
            val rows = (0..1000).map { old.copy(id = "$it", username = "user$it") }
            calls = 0
            assertThrows(CancellationException::class.java) {
                ConversionWork.run({ if (++calls > 20) throw CancellationException() }) {
                    ImportMerge.prepare(listOf(old), VaultBundle("large", FormatId.CHROME_CSV, rows))
                }
            }
            assertEquals(listOf(old), StagingRepository.state.value.items)
        } finally { StagingRepository.clear() }
    }

    @Test fun cancellationDuringVerificationCannotDeliverAnExport() {
        val item = VaultItem(type = ItemType.LOGIN, title = "Synthetic", password = "keep")
        var cancel = false
        assertThrows(CancellationException::class.java) {
            ConversionWork.run({ if (cancel) throw CancellationException() }) {
                ConversionAudit.exportVerified(listOf(item), FormatId.BITWARDEN_JSON, null) { cancel = true }
            }
        }
        assertEquals(1, ConversionAudit.exportVerified(listOf(item), FormatId.BITWARDEN_JSON, null).readableCount)
    }

    @Test fun commitOfBackgroundMergeChecksThatStagingHasNotBeenReplaced() {
        StagingRepository.clear()
        val first = VaultItem(type = ItemType.LOGIN, title = "First")
        val next = VaultItem(type = ItemType.LOGIN, title = "Next")
        val plan = ImportMerge.prepare(emptyList(), VaultBundle("first", FormatId.CHROME_CSV, listOf(first)))
        val resolved = ImportMerge.resolve(plan, emptyMap())
        StagingRepository.replaceWith(VaultBundle("next", FormatId.CHROME_CSV, listOf(next)))
        try {
            assertThrows(IllegalArgumentException::class.java) { StagingRepository.applyResolvedMerge(plan, emptyMap(), resolved) }
            assertEquals(listOf(next), StagingRepository.state.value.items)
        } finally { StagingRepository.clear() }
    }
}
