package takagi.ru.rosettapass.codec

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Bound provider input even when its advertised size is missing or incorrect. */
fun InputStream.readVaultBytes(limit: Int = 64 * 1024 * 1024): ByteArray {
    val buffer = ByteArray(8192)
    val output = object : ByteArrayOutputStream() {
        fun wipe() { buf.fill(0) }
    }
    try {
        while (true) {
            ConversionWork.checkpoint()
            val read = read(buffer)
            if (read == -1) break
            require(output.size().toLong() + read <= limit) { "文件超过大小限制（${limit / 1024 / 1024} MiB）" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    } finally {
        buffer.fill(0)
        output.wipe()
    }
}
