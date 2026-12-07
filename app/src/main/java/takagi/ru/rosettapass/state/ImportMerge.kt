package takagi.ru.rosettapass.state

import takagi.ru.rosettapass.model.*
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class MergeChoice { SKIP, KEEP_BOTH, REPLACE, MERGE }

class ImportConflict(val incomingIndex: Int, val existing: List<VaultItem>, val incoming: VaultItem,
    val identical: Boolean, val changedFields: List<String>) {
    val canReplace get() = existing.size == 1
}

class ImportMergePlan(val baseline: List<VaultItem>, val bundle: VaultBundle, val conflicts: List<ImportConflict>,
    val replaceAll: Boolean = false)

/** Matching suggests a review; it never decides which credential should win. */
object ImportMerge {
    fun prepare(existing: List<VaultItem>, bundle: VaultBundle, replaceAll: Boolean = false): ImportMergePlan {
        val seen = (if (replaceAll) emptyList() else existing).toMutableList()
        val lookup = MatchIndex(seen)
        val conflicts = bundle.items.mapIndexedNotNull { index, incoming ->
            takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
            val matching = lookup.find(incoming).map { seen[it] }
            val conflict = if (matching.isEmpty()) null else ImportConflict(index, matching, incoming,
                matching.all { differences(it, incoming).isEmpty() },
                matching.flatMap { differences(it, incoming) }.distinct())
            lookup.add(seen.size, incoming)
            seen += incoming
            conflict
        }
        return ImportMergePlan(existing.toList(), bundle, conflicts, replaceAll)
    }

    fun resolve(plan: ImportMergePlan, choices: Map<Int, MergeChoice>, fields: Map<Int, Set<String>> = emptyMap()): List<VaultItem> {
        require(plan.conflicts.all { it.incomingIndex in choices }) { "请处理所有重复或冲突记录 / Resolve every conflict" }
        val conflicts = plan.conflicts.associateBy { it.incomingIndex }
        val result = (if (plan.replaceAll) emptyList() else plan.baseline).toMutableList()
        val lookup = MatchIndex(result)
        val usedIds = result.mapTo(mutableSetOf()) { it.id }
        fun add(item: VaultItem) {
            var candidate = item
            while (!usedIds.add(candidate.id)) candidate = candidate.copy(id = UUID.randomUUID().toString())
            lookup.add(result.size, candidate)
            result += candidate
        }
        plan.bundle.items.forEachIndexed { index, incoming ->
            takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
            val conflict = conflicts[index]
            val choice = if (conflict == null) MergeChoice.KEEP_BOTH else choices.getValue(index)
            when (choice) {
                MergeChoice.SKIP -> Unit
                MergeChoice.KEEP_BOTH -> add(incoming)
                MergeChoice.REPLACE, MergeChoice.MERGE -> {
                    require(conflict?.canReplace == true) { "存在多个匹配项，请保留两条或跳过 / Ambiguous match" }
                    val matches = lookup.find(incoming)
                    require(matches.size <= 1) { "匹配项已变化，请重新检查 / Match changed" }
                    if (matches.isEmpty()) {
                        require(choice != MergeChoice.MERGE) { "The record to merge was skipped; keep both or skip this record" }
                        add(incoming)
                    }
                    else {
                        val position = matches.single()
                        lookup.remove(position, result[position])
                        result[position] = if(choice == MergeChoice.MERGE) mergeFields(result[position], incoming, fields[index].orEmpty())
                            else incoming.copy(id = result[position].id)
                        lookup.add(position, result[position])
                    }
                }
            }
        }
        return result
    }

    private fun mergeFields(old: VaultItem, new: VaultItem, fields: Set<String>): VaultItem {
        require(fields.all { it in differences(old, new) }) { "Merge fields changed; review again" }
        return old.copy(
            title = if("title" in fields) new.title else old.title,
            username = if("username" in fields) new.username else old.username,
            password = if("password" in fields) new.password else old.password,
            urls = if("urls" in fields) new.urls else old.urls,
            notes = if("notes" in fields) new.notes else old.notes,
            folder = if("folder" in fields) new.folder else old.folder,
            favorite = if("favorite" in fields) new.favorite else old.favorite,
            totp = if("otp" in fields) new.totp else old.totp,
            passkey = if("passkey" in fields) new.passkey else old.passkey,
            card = if("card" in fields) new.card else old.card,
            structuredFields = if("structured" in fields) new.structuredFields else old.structuredFields,
            tags = if("tags" in fields) new.tags else old.tags,
            attachments = if("attachments" in fields) new.attachments else old.attachments,
            history = if("history" in fields) new.history else old.history,
            customFields = if("custom" in fields) new.customFields else old.customFields,
            androidApps = if("apps" in fields) new.androidApps else old.androidApps,
            monicaSource = if("metadata" in fields) new.monicaSource else old.monicaSource,
            modifiedAt = if(fields.isEmpty()) old.modifiedAt else System.currentTimeMillis())
    }

    fun unique(item: VaultItem, existing: List<VaultItem>): VaultItem =
        if (existing.none { it.id == item.id }) item else item.copy(id = UUID.randomUUID().toString())

    fun differences(a: VaultItem, b: VaultItem): List<String> = buildList {
        fun field(key: String, before: Any?, after: Any?) { if (before != after) add(key) }
        field("structured", a.structuredFields, b.structuredFields); field("tags", a.tags, b.tags)
        field("attachments", a.attachments, b.attachments); field("history", a.history, b.history)
        field("type", a.type, b.type); field("title", a.title, b.title)
        field("username", a.username, b.username); field("password", a.password, b.password)
        field("urls", a.urls, b.urls); field("notes", a.notes, b.notes)
        field("folder", a.folder, b.folder); field("favorite", a.favorite, b.favorite)
        field("otp", a.totp, b.totp); field("passkey", a.passkey, b.passkey)
        field("card", a.card, b.card); field("custom", a.customFields, b.customFields)
        field("apps", a.androidApps, b.androidApps)
        field("metadata", a.monicaSource?.record, b.monicaSource?.record)
    }

    private fun matches(a: VaultItem, b: VaultItem): Boolean {
        if (a.type != b.type) return false
        if (differences(a, b).isEmpty()) return true
        return when (a.type) {
            ItemType.LOGIN -> a.username == b.username && a.urls.mapNotNull(::origin).toSet()
                .intersect(b.urls.mapNotNull(::origin).toSet()).isNotEmpty()
            ItemType.TOTP -> a.totp != null && b.totp != null &&
                ((a.totp.secret == b.totp.secret) || (a.totp.issuer.isNotBlank() && a.totp.accountName.isNotBlank() &&
                    a.totp.issuer == b.totp.issuer && a.totp.accountName == b.totp.accountName))
            ItemType.PASSKEY -> a.passkey != null && b.passkey != null &&
                a.passkey.rpId == b.passkey.rpId && a.passkey.credentialId == b.passkey.credentialId
            ItemType.CARD -> !a.card?.number.isNullOrEmpty() && a.card.number == b.card?.number
            else -> false // Equal titles alone are never identity.
        }
    }

    private class MatchIndex(private val rows: List<VaultItem>) {
        private val buckets = mutableMapOf<String, MutableSet<Int>>()
        init { rows.forEachIndexed(::add) }
        fun add(index: Int, item: VaultItem) { keys(item).forEach { buckets.getOrPut(it) { linkedSetOf() }.add(index) } }
        fun remove(index: Int, item: VaultItem) { keys(item).forEach { buckets[it]?.remove(index) } }
        fun find(item: VaultItem): List<Int> = keys(item).flatMap { buckets[it].orEmpty() }.distinct()
            .filter { matches(rows[it], item) }
    }

    private fun keys(item: VaultItem): List<String> = buildList {
        // Hashes only narrow the candidate set; full field equality is always checked afterwards.
        val comparable = item.copy(id = "", createdAt = 0, modifiedAt = 0,
            monicaSource = item.monicaSource?.copy(batchId = ""))
        add("exact:${comparable.hashCode()}")
        when (item.type) {
            ItemType.LOGIN -> item.urls.mapNotNull(::origin).forEach { add("login:$it:${item.username}") }
            ItemType.TOTP -> item.totp?.let {
                add("otp-secret:${it.secret.hashCode()}")
                if (it.issuer.isNotBlank() && it.accountName.isNotBlank()) add("otp:${it.issuer}:${it.accountName}")
            }
            ItemType.PASSKEY -> item.passkey?.let { add("pk:${it.rpId}:${it.credentialId}") }
            ItemType.CARD -> item.card?.number?.takeIf { it.isNotEmpty() }?.let { add("card:${it.hashCode()}") }
            else -> Unit
        }
    }

    private fun origin(url: String): String? = runCatching {
        val uri = URI(url)
        val host = uri.host?.lowercase(Locale.ROOT) ?: return@runCatching null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return@runCatching null
        val port = when { uri.port >= 0 -> uri.port; scheme == "https" -> 443; scheme == "http" -> 80; else -> -1 }
        "$scheme://$host:$port"
    }.getOrNull()
}
