package takagi.ru.rosettapass.codec.monica

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Reads in memory and bounds actual inflated bytes, including entries we ignore. */
internal object MonicaArchive {
    const val MAX_BYTES = 64 * 1024 * 1024
    const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    const val MAX_ENTRIES = 50_000

    fun isZip(bytes: ByteArray) = bytes.size >= 4 && bytes[0] == 0x50.toByte() &&
        bytes[1] == 0x4b.toByte() && ((bytes[2] == 3.toByte() && bytes[3] == 4.toByte()) ||
            (bytes[2] == 5.toByte() && bytes[3] == 6.toByte()))

    fun read(bytes: ByteArray,
        retain: (String) -> Boolean = { it.substringAfterLast('.').lowercase() in setOf("json", "csv", "mafile") },
        maxEntryBytes: Int = MAX_ENTRY_BYTES,
        consume: (String, ByteArray) -> Unit) {
        require(maxEntryBytes in 1..MAX_BYTES)
        require(bytes.size <= MAX_BYTES && isZip(bytes)) { "Invalid or oversized Monica ZIP backup" }
        require(hasEndRecord(bytes)) { "Truncated ZIP backup" }
        val names = hashSetOf<String>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val buffer = ByteArray(8192)
            try {
                while (true) {
                    takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    require(names.size < MAX_ENTRIES && names.add(name)) { "Too many or duplicate ZIP entries" }
                    require(!name.startsWith('/') && '\\' !in name && ':' !in name &&
                        name.split('/').none { it == ".." || it == "." }) { "Invalid ZIP entry path" }
                    var size = 0
                    // Only JSON/CSV/maFile can contain convertible records. Binary assets
                    // still count toward the inflated-byte limit, but are never retained.
                    val keep = !entry.isDirectory && retain(name)
                    val output = if (keep) ByteArrayOutputStream() else null
                    while (true) {
                        takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
                        val count = zip.read(buffer)
                        if (count < 0) break
                        size += count
                        total += count
                        require(total <= MAX_BYTES && (!keep || size <= maxEntryBytes)) { "Backup exceeds decompression limits" }
                        output?.write(buffer, 0, count)
                    }
                    if (!entry.isDirectory) {
                        val data = output?.toByteArray() ?: byteArrayOf()
                        try { consume(name, data) } finally { data.fill(0) }
                    }
                    zip.closeEntry() // Also verifies the ZIP CRC.
                }
            } finally { buffer.fill(0) }
        }
    }

    private fun hasEndRecord(bytes: ByteArray): Boolean {
        // The EOCD is at most 65,535 comment bytes from the end; do not accept a truncated stream.
        for (offset in bytes.size - 22 downTo maxOf(0, bytes.size - 22 - 65535)) {
            if (bytes[offset] == 0x50.toByte() && bytes[offset + 1] == 0x4b.toByte() &&
                bytes[offset + 2] == 5.toByte() && bytes[offset + 3] == 6.toByte()) {
                val comment = (bytes[offset + 20].toInt() and 255) or ((bytes[offset + 21].toInt() and 255) shl 8)
                if (offset + 22 + comment == bytes.size) return true
            }
        }
        return false
    }
}
