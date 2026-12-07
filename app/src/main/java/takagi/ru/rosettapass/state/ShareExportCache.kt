package takagi.ru.rosettapass.state

import java.io.File
import java.util.UUID

/** Unique immutable files keep earlier recipients working. Explicit wipe invalidates every share. */
class ShareExportCache(cacheDir: File, private val now: () -> Long = System::currentTimeMillis) {
    private val directory = File(cacheDir, "exports")

    companion object {
        const val TTL_MILLIS = 60 * 60 * 1000L
        const val MAX_BYTES = 128 * 1024 * 1024L
        const val MAX_FILES = 16
        private val lock = Any()
    }

    fun prune() = synchronized(lock) {
        directory.listFiles()?.filter { it.isFile && expired(it) }?.forEach { it.delete() }
    }

    fun create(suggestedName: String, bytes: ByteArray, lifetimeMillis: Long = TTL_MILLIS): File = synchronized(lock) {
        require(lifetimeMillis in 1..TTL_MILLIS)
        require(suggestedName == File(suggestedName).name && '/' !in suggestedName && '\\' !in suggestedName && suggestedName !in setOf("", ".", ".."))
        prune()
        val existing = directory.listFiles().orEmpty()
        require(existing.size < MAX_FILES && existing.sumOf { it.length() } + bytes.size <= MAX_BYTES) {
            "分享缓存已满，请保存文件或清空暂存后重试 / Share cache full; save to a file or clear staged data"
        }
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create share directory" }
        val file = File(directory, "${now() + lifetimeMillis}_${UUID.randomUUID()}-$suggestedName")
        try {
            file.outputStream().use { it.write(bytes) }
            check(file.setLastModified(now())) { "Cannot set share expiry" }
            file
        } catch (error: Exception) { file.delete(); throw error }
    }

    fun requireReadable(file: File) = synchronized(lock) {
        require(file.canonicalFile.parentFile == directory.canonicalFile && file.isFile && !expired(file)) {
            "Share expired or cleared"
        }
    }

    fun clear() = synchronized(lock) { directory.deleteRecursively(); Unit }

    private fun expired(file: File): Boolean {
        val age = now() - file.lastModified()
        val deadline = file.name.substringBefore('_').toLongOrNull()
        return age < 0 || age >= TTL_MILLIS || (deadline != null && now() >= deadline)
    }
}
