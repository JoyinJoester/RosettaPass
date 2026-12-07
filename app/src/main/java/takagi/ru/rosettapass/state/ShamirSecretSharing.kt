package takagi.ru.rosettapass.state

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.CRC32

data class ShamirShare(
    val index: Int,
    val threshold: Int,
    val total: Int,
    val token: String
)

/**
 * Pure offline GF(256) Shamir's Secret Sharing (AES irreducible polynomial 0x11B).
 * Splits any master password, recovery key, or seed phrase into N shares where
 * any M shares reconstruct the exact secret and fewer than M leak zero bits.
 */
object ShamirSecretSharing {
    private const val PREFIX = "rp-sss-v1"
    private val rng = SecureRandom()

    private val expTable = IntArray(512)
    private val logTable = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            expTable[i] = x
            logTable[x] = i
            x = x xor (x shl 1)
            if ((x and 0x100) != 0) x = x xor 0x11B
        }
        for (i in 255 until 512) {
            expTable[i] = expTable[i - 255]
        }
    }

    private fun mul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return expTable[logTable[a] + logTable[b]]
    }

    private fun div(a: Int, b: Int): Int {
        require(b != 0) { "Division by zero in GF(256)" }
        if (a == 0) return 0
        return expTable[logTable[a] + 255 - logTable[b]]
    }

    fun split(secret: ByteArray, totalShares: Int, threshold: Int): List<ShamirShare> {
        require(secret.isNotEmpty()) { "Secret cannot be empty" }
        require(threshold in 2..10) { "Threshold must be between 2 and 10" }
        require(totalShares in threshold..10) { "Total shares must be between threshold and 10" }

        // Append 4-byte CRC32 so reconstruction can detect mismatched/corrupted shares immediately.
        val crc = CRC32().apply { update(secret) }.value.toInt()
        val payload = ByteBuffer.allocate(secret.size + 4)
            .put(secret)
            .putInt(crc)
            .array()

        val shareBytes = Array(totalShares) { ByteArray(payload.size) }
        val coeffs = ByteArray(threshold - 1)

        try {
            for (byteIdx in payload.indices) {
                rng.nextBytes(coeffs)
                val a0 = payload[byteIdx].toInt() and 0xFF
                for (s in 0 until totalShares) {
                    val x = s + 1
                    var y = a0
                    var xPow = x
                    for (c in 0 until threshold - 1) {
                        val coeff = coeffs[c].toInt() and 0xFF
                        y = y xor mul(coeff, xPow)
                        xPow = mul(xPow, x)
                    }
                    shareBytes[s][byteIdx] = y.toByte()
                }
            }

            val encoder = Base64.getUrlEncoder().withoutPadding()
            return List(totalShares) { s ->
                val idx = s + 1
                val b64 = encoder.encodeToString(shareBytes[s])
                ShamirShare(
                    index = idx,
                    threshold = threshold,
                    total = totalShares,
                    token = "$PREFIX:$idx:$threshold:$totalShares:$b64"
                )
            }
        } finally {
            payload.fill(0)
            coeffs.fill(0)
            shareBytes.forEach { it.fill(0) }
        }
    }

    fun combine(tokens: List<String>): ByteArray {
        val cleaned = tokens.map(String::trim).filter(String::isNotEmpty)
        require(cleaned.size >= 2) { "至少需要 2 份分片 / At least 2 shares are required" }

        data class Parsed(val x: Int, val threshold: Int, val total: Int, val data: ByteArray)

        val decoder = Base64.getUrlDecoder()
        val parsed = cleaned.map { raw ->
            val parts = raw.split(':')
            require(parts.size == 5 && parts[0] == PREFIX) { "分片格式无效 / Invalid share format" }
            val x = parts[1].toIntOrNull() ?: error("分片序号无效 / Invalid share index")
            val t = parts[2].toIntOrNull() ?: error("门限无效 / Invalid threshold")
            val n = parts[3].toIntOrNull() ?: error("总份数无效 / Invalid total")
            require(x in 1..n && t in 2..n) { "分片参数越界 / Share parameters out of range" }
            val bytes = runCatching { decoder.decode(parts[4]) }.getOrElse { error("分片编码损坏 / Corrupted share encoding") }
            require(bytes.size >= 5) { "分片数据过短 / Share payload too short" }
            Parsed(x, t, n, bytes)
        }

        val threshold = parsed.first().threshold
        val total = parsed.first().total
        val len = parsed.first().data.size
        require(parsed.all { it.threshold == threshold && it.total == total && it.data.size == len }) {
            "分片来自不同批次，无法合并 / Shares belong to different splits"
        }
        val unique = parsed.distinctBy { it.x }
        require(unique.size >= threshold) {
            "分片不足：需要至少 $threshold 份不同分片（当前 ${unique.size} 份） / Need at least $threshold distinct shares (have ${unique.size})"
        }

        val active = unique.take(threshold)
        val recovered = ByteArray(len)
        try {
            for (byteIdx in 0 until len) {
                var value = 0
                for (i in active.indices) {
                    val xi = active[i].x
                    val yi = active[i].data[byteIdx].toInt() and 0xFF
                    var num = 1
                    var den = 1
                    for (j in active.indices) {
                        if (i == j) continue
                        val xj = active[j].x
                        num = mul(num, xj)
                        den = mul(den, xi xor xj)
                    }
                    value = value xor mul(yi, div(num, den))
                }
                recovered[byteIdx] = value.toByte()
            }

            val secretLen = len - 4
            val secret = recovered.copyOfRange(0, secretLen)
            val expectedCrc = ByteBuffer.wrap(recovered, secretLen, 4).int
            val actualCrc = CRC32().apply { update(secret) }.value.toInt()
            require(actualCrc == expectedCrc) {
                "校验失败：分片内容有误或并非同一秘密 / Integrity check failed: shares do not match"
            }
            return secret
        } finally {
            recovered.fill(0)
            parsed.forEach { it.data.fill(0) }
        }
    }
}
