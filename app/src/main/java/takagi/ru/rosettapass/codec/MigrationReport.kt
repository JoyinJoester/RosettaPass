package takagi.ru.rosettapass.codec

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.state.StagingRepository

/** Default reports contain no titles, file names, custom field names or credential values. */
object MigrationReport {
    fun bytes(state: StagingRepository.StagingState, target: FormatId, includeLabels: Boolean = false, generatedOutputVerified: Boolean = false, verifiedRecords: Int = 0): ByteArray {
        val reports = state.selectedItems.map { ConversionWork.checkpoint(); ConversionAudit.inspect(it, target) }
        return buildJsonObject {
            put("generatedOutputVerified", generatedOutputVerified)
            if(generatedOutputVerified) put("verifiedOutputRecords", verifiedRecords)
            put("destinationRestoreVerified", false)
            put("schemaVersion", 1); put("targetFormat", target.name); put("anonymized", !includeLabels)
            put("stagedRecords", state.items.size); put("selectedRecords", reports.size)
            put("projectedRecords", reports.sumOf { it.outputCount }); put("unverifiedRecords", reports.count { it.failed })
            put("importWarningCount", state.importWarnings.size)
            put("scope", "Projected field audit; destination application restore and sign-in require separate verification")
            putJsonArray("sources") { state.sources.forEachIndexed { index, source -> addJsonObject {
                put("index", index + 1); put("format", source.format.name)
                if(includeLabels) put("label", source.label)
                put("sourceAccountingComplete", source.accounting.complete)
                if(source.accounting.complete) put("sourceRecords", source.accounting.total); put("importedRecords", source.accounting.imported)
                put("skippedRecords", source.accounting.skipped); put("downgradedRecords", source.accounting.downgraded)
                put("sourceAttachments", source.accounting.attachments); put("sourceHistoryEntries", source.accounting.history)
                put("acceptedAfterMerge", source.count)
            } } }
            putJsonArray("records") { reports.forEachIndexed { index, report -> addJsonObject {
                put("index", index + 1); if(includeLabels) put("title", report.title)
                put("outputCount", report.outputCount); put("failed", report.failed)
                putJsonArray("fields") { report.fields.forEach { field -> addJsonObject {
                    put("field", if(field.key.startsWith("custom:")) "custom" else field.key)
                    put("outcome", field.outcome.name)
                } } }
            } } }
        }.toString().toByteArray(Charsets.UTF_8)
    }
}
