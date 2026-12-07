package takagi.ru.rosettapass.state

import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultItem
import java.net.URI
import java.util.Locale

data class VaultDuplicateGroup(
    val key: String,
    val label: String,
    val subtitle: String,
    val items: List<VaultItem>,
    val exact: Boolean
)

data class VaultCleanupResult(
    val items: List<VaultItem>,
    val removedDuplicates: Int,
    val removedEmpty: Int,
    val normalizedUrlItems: Int
)

data class VaultChangedItem(
    val older: VaultItem,
    val newer: VaultItem,
    val changedFields: List<String>
)

data class VaultDiffResult(
    val added: List<VaultItem>,
    val changed: List<VaultChangedItem>,
    val removed: List<VaultItem>,
    val unchangedCount: Int
)

data class ReusedPasswordGroup(
    val fingerprint: String,
    val items: List<VaultItem>
)

data class VaultHealthReport(
    val reusedGroups: List<ReusedPasswordGroup>,
    val weakItems: List<VaultItem>,
    val missingUrlItems: List<VaultItem>,
    val emptyLoginItems: List<VaultItem>,
    val duplicateGroups: List<VaultDuplicateGroup>
) {
    val totalIssueCount: Int
        get() = reusedGroups.size + weakItems.size + missingUrlItems.size + emptyLoginItems.size + duplicateGroups.size
}

/**
 * Pure in-memory companion utilities for RosettaPass:
 * deduplication, backup diffing, URL cleanup, and offline vault hygiene scanning.
 */
object VaultToolsEngine {

    fun friendlyFieldName(key: String, zh: Boolean): String = when (key) {
        "monica" -> if (zh) "扩展信息" else "Metadata"
        "structured" -> if (zh) "附加字段" else "Extra fields"
        "urls" -> if (zh) "网址" else "URL"
        else -> ConversionAudit.fieldName(key, zh)
    }

    fun normalizeHost(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val host = runCatching { URI(withScheme).host }.getOrNull()
        return (host ?: trimmed.substringBefore('/'))
            .lowercase(Locale.ROOT)
            .removePrefix("www.")
            .trim()
    }

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.trimEnd('/')
    }

    fun itemMatchKey(item: VaultItem): String {
        val host = item.passkey?.rpId?.lowercase(Locale.ROOT)?.removePrefix("www.")
            ?: item.urls.firstOrNull()?.let(::normalizeHost).orEmpty()
        val title = item.title.trim().lowercase(Locale.ROOT)
        val user = item.username.trim().lowercase(Locale.ROOT)
        return when (item.type) {
            ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP -> {
                val anchor = host.ifEmpty { title }
                "${item.type.name}|$anchor|$user"
            }
            ItemType.CARD -> "${item.type.name}|$title|${item.card?.number?.takeLast(4).orEmpty()}"
            else -> "${item.type.name}|$title|$user"
        }
    }

    fun findDuplicateGroups(items: List<VaultItem>): List<VaultDuplicateGroup> {
        return items.groupBy(::itemMatchKey)
            .filter { (key, group) -> group.size > 1 && !key.endsWith("||") }
            .map { (key, group) ->
                val sample = group.first()
                val label = sample.title.ifBlank {
                    sample.urls.firstOrNull()?.let(::normalizeHost).orEmpty().ifBlank { sample.type.name }
                }
                val sub = sample.username.ifBlank { sample.urls.firstOrNull().orEmpty() }
                val exact = group.drop(1).all { diffFields(sample, it).isEmpty() }
                VaultDuplicateGroup(key = key, label = label, subtitle = sub, items = group, exact = exact)
            }
            .sortedByDescending { it.items.size }
    }

    fun findEmptyLogins(items: List<VaultItem>): List<VaultItem> {
        return items.filter { item ->
            item.type == ItemType.LOGIN &&
                item.password.isBlank() &&
                item.passkey == null &&
                item.totp == null &&
                item.notes.isBlank()
        }
    }

    fun deduplicate(items: List<VaultItem>, removeEmptyLogins: Boolean = false, cleanUrls: Boolean = true): VaultCleanupResult {
        val duplicateGroups = items.groupBy(::itemMatchKey)
        val seenKeys = hashSetOf<String>()
        var removedDuplicates = 0
        val merged = mutableListOf<VaultItem>()

        for (item in items) {
            val key = itemMatchKey(item)
            val group = duplicateGroups[key].orEmpty()
            if (group.size <= 1 || key.endsWith("||")) {
                merged += item
            } else if (seenKeys.add(key)) {
                merged += mergeGroup(group)
                removedDuplicates += group.size - 1
            }
        }

        var removedEmpty = 0
        val afterEmpty = if (removeEmptyLogins) {
            val emptyIds = findEmptyLogins(merged).mapTo(hashSetOf()) { it.id }
            removedEmpty = emptyIds.size
            merged.filterNot { it.id in emptyIds }
        } else {
            merged
        }

        var normalizedUrlItems = 0
        val finalItems = if (cleanUrls) {
            afterEmpty.map { item ->
                val cleaned = item.urls.map(::normalizeUrl).filter(String::isNotEmpty).distinct()
                if (cleaned != item.urls) {
                    normalizedUrlItems++
                    item.copy(urls = cleaned)
                } else {
                    item
                }
            }
        } else {
            afterEmpty
        }

        return VaultCleanupResult(
            items = finalItems,
            removedDuplicates = removedDuplicates,
            removedEmpty = removedEmpty,
            normalizedUrlItems = normalizedUrlItems
        )
    }

    private fun mergeGroup(group: List<VaultItem>): VaultItem {
        // Pick the richest & most recently modified item as primary, then fill missing fields from siblings.
        val sorted = group.sortedWith(
            compareByDescending<VaultItem> { richnessScore(it) }
                .thenByDescending { it.modifiedAt }
        )
        val base = sorted.first()
        val allUrls = sorted.flatMap { it.urls }.map(::normalizeUrl).filter(String::isNotEmpty).distinct()
        val allTags = sorted.flatMap { it.tags }.map(String::trim).filter(String::isNotEmpty).distinct()
        val allNotes = sorted.map { it.notes.trim() }.filter(String::isNotEmpty).distinct().joinToString("\n\n")
        val allAttachments = sorted.flatMap { it.attachments }.distinctBy { it.name to it.content }
        val allHistory = sorted.flatMap { it.history }.distinct()

        return base.copy(
            title = base.title.ifBlank { sorted.firstNotNullOfOrNull { it.title.takeIf(String::isNotBlank) }.orEmpty() },
            username = base.username.ifBlank { sorted.firstNotNullOfOrNull { it.username.takeIf(String::isNotBlank) }.orEmpty() },
            password = base.password.ifBlank { sorted.firstNotNullOfOrNull { it.password.takeIf(String::isNotBlank) }.orEmpty() },
            urls = allUrls,
            notes = if (base.notes.isNotBlank() && allNotes == base.notes.trim()) base.notes else allNotes,
            folder = base.folder.ifBlank { sorted.firstNotNullOfOrNull { it.folder.takeIf(String::isNotBlank) }.orEmpty() },
            favorite = sorted.any { it.favorite },
            totp = base.totp ?: sorted.firstNotNullOfOrNull { it.totp },
            passkey = base.passkey ?: sorted.firstNotNullOfOrNull { it.passkey },
            card = base.card ?: sorted.firstNotNullOfOrNull { it.card },
            tags = allTags,
            attachments = allAttachments,
            history = allHistory,
            monicaSource = base.monicaSource ?: sorted.firstNotNullOfOrNull { it.monicaSource }
        )
    }

    private fun richnessScore(item: VaultItem): Int {
        var score = 0
        if (item.password.isNotBlank()) score += 4
        if (item.passkey != null) score += 4
        if (item.totp != null) score += 3
        if (item.urls.isNotEmpty()) score += 2
        if (item.notes.isNotBlank()) score += 2
        if (item.folder.isNotBlank()) score += 1
        if (item.tags.isNotEmpty()) score += 1
        if (item.attachments.isNotEmpty()) score += 2
        if (item.favorite) score += 1
        return score
    }

    fun diffFields(older: VaultItem, newer: VaultItem): List<String> = buildList {
        if (older.title != newer.title) add("title")
        if (older.username != newer.username) add("username")
        if (older.password != newer.password) add("password")
        if (older.urls.map(::normalizeUrl).distinct() != newer.urls.map(::normalizeUrl).distinct()) add("urls")
        if (older.notes.trim() != newer.notes.trim()) add("notes")
        if (older.folder != newer.folder) add("folder")
        if (older.favorite != newer.favorite) add("favorite")
        if (older.totp != newer.totp) add("otp")
        if (older.passkey != newer.passkey) add("passkey")
        if (older.card != newer.card) add("card")
        if (older.tags.distinct() != newer.tags.distinct()) add("tags")
        if (older.attachments != newer.attachments) add("attachments")
    }

    fun diff(older: List<VaultItem>, newer: List<VaultItem>): VaultDiffResult {
        val oldBuckets = older.groupBy(::itemMatchKey).mapValues { it.value.toMutableList() }.toMutableMap()
        val added = mutableListOf<VaultItem>()
        val changed = mutableListOf<VaultChangedItem>()
        var unchanged = 0

        for (item in newer) {
            val bucket = oldBuckets[itemMatchKey(item)]
            if (bucket.isNullOrEmpty()) {
                added += item
            } else {
                val exactIdx = bucket.indexOfFirst { diffFields(it, item).isEmpty() }
                if (exactIdx >= 0) {
                    bucket.removeAt(exactIdx)
                    unchanged++
                } else {
                    val prev = bucket.removeAt(0)
                    changed += VaultChangedItem(prev, item, diffFields(prev, item))
                }
            }
        }
        val removed = oldBuckets.values.flatten()
        return VaultDiffResult(added = added, changed = changed, removed = removed, unchangedCount = unchanged)
    }

    fun scanHealth(items: List<VaultItem>): VaultHealthReport {
        val logins = items.filter { it.type == ItemType.LOGIN }
        val reused = logins
            .filter { it.password.isNotEmpty() }
            .groupBy { it.password }
            .filter { (_, group) -> group.size > 1 }
            .entries
            .mapIndexed { idx, (_, group) ->
                ReusedPasswordGroup(fingerprint = "group_${idx + 1}", items = group)
            }
            .sortedByDescending { it.items.size }

        val weak = logins.filter { it.password.isNotEmpty() && isWeakPassword(it.password) }
        val missingUrl = logins.filter { it.urls.all { u -> u.isBlank() } && it.passkey == null }
        val emptyLogins = findEmptyLogins(items)
        val duplicates = findDuplicateGroups(items)

        return VaultHealthReport(
            reusedGroups = reused,
            weakItems = weak,
            missingUrlItems = missingUrl,
            emptyLoginItems = emptyLogins,
            duplicateGroups = duplicates
        )
    }

    fun isWeakPassword(password: String): Boolean {
        if (password.length < 10) return true
        if (password.all { it.isDigit() }) return true
        val classes = listOf(
            password.any { it.isLowerCase() },
            password.any { it.isUpperCase() },
            password.any { it.isDigit() },
            password.any { !it.isLetterOrDigit() }
        ).count { it }
        if (password.length < 14 && classes <= 1) return true
        val lower = password.lowercase(Locale.ROOT)
        return lower in setOf("password123", "1234567890", "qwertyuiop", "admin12345", "iloveyou12")
    }
}
