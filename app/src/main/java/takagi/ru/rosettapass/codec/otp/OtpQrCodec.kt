package takagi.ru.rosettapass.codec.otp

import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import java.util.Locale

enum class OtpQrError { INVALID, UNSUPPORTED, TOO_LARGE, INCOMPLETE, CONFLICT, NO_QR, IMAGE, CAMERA }
class OtpQrException(val reason: OtpQrError) : IllegalArgumentException(reason.name)
internal fun qrRequire(valid: Boolean, reason: OtpQrError = OtpQrError.INVALID) {
    if (!valid) throw OtpQrException(reason)
}

data class OtpQrPayload(val credentials: List<OtpCredential>, val batch: Batch? = null) {
    data class Batch(val id: Int, val size: Int, val index: Int, val version: Int)
}

/** Google migration wire format adapted from Monica Android's TotpUriParser.
 * See third_party/monica-otp. No protobuf runtime or Play Services is needed.
 */
object OtpQrCodec {
    const val MAX_TEXT_LENGTH = 64 * 1024

    fun parse(text: String): OtpQrPayload {
        qrRequire(text.length <= MAX_TEXT_LENGTH, OtpQrError.TOO_LARGE)
        val value = text.trim()
        return try {
            if (value.startsWith("otpauth-migration://", true)) parseMigration(value)
            else OtpQrPayload(listOf(parseStandard(value)))
        } catch (e: OtpQrException) {
            throw e
        } catch (_: Exception) {
            // Never propagate URI/base64 exception messages: they may contain secrets.
            throw OtpQrException(OtpQrError.INVALID)
        }
    }

    private fun decode(value: String) = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")

    private fun query(uri: URI): Map<String, String> = buildMap {
        uri.rawQuery.orEmpty().split('&').filter(String::isNotBlank).forEach {
            val key = decode(it.substringBefore('='))
            qrRequire(!containsKey(key))
            put(key, decode(it.substringAfter('=', "")))
        }
    }

    private fun parseStandard(value: String): OtpCredential {
        val uri = URI(value.replace(" ", "%20"))
        qrRequire(uri.scheme.equals("otpauth", true))
        qrRequire(uri.rawFragment == null && uri.userInfo == null && uri.port == -1)
        qrRequire(uri.host?.lowercase(Locale.ROOT) in setOf("totp", "hotp"), OtpQrError.UNSUPPORTED)
        val params = query(uri)
        qrRequire(params["encoder"] == null, OtpQrError.UNSUPPORTED)
        params["digits"]?.let { qrRequire(it.toIntOrNull() in setOf(6, 8), OtpQrError.UNSUPPORTED) }
        params["period"]?.let { qrRequire((it.toIntOrNull() ?: 0) > 0) }
        params["counter"]?.let { qrRequire((it.toLongOrNull() ?: -1) >= 0) }
        if (uri.host.equals("hotp", true)) qrRequire(params.containsKey("counter"))
        return KeePassTotpCodec.parseOtpAuthUri(value) ?: throw OtpQrException(OtpQrError.INVALID)
    }

    private fun parseMigration(value: String): OtpQrPayload {
        val uri = URI(value)
        qrRequire(uri.rawAuthority.equals("offline", true) && uri.rawFragment == null && uri.rawPath.isNullOrEmpty())
        val encoded = query(uri)["data"] ?: throw OtpQrException(OtpQrError.INVALID)
        val bytes = Base64.getDecoder().decode(encoded.replace('-', '+').replace('_', '/'))
        try {
            qrRequire(bytes.size <= 48 * 1024, OtpQrError.TOO_LARGE)
            val reader = ProtoReader(bytes)
            val tokens = mutableListOf<OtpCredential>()
            val metadata = mutableMapOf<Int, Int>()
            while (!reader.done) {
                val (field, wire) = reader.tag()
                when (field) {
                    1 -> {
                        reader.wire(wire, 2)
                        qrRequire(tokens.size < 256, OtpQrError.TOO_LARGE)
                        val tokenBytes = reader.bytes()
                        try { tokens += parseToken(tokenBytes) } finally { tokenBytes.fill(0) }
                    }
                    in 2..5 -> {
                        reader.wire(wire, 0)
                        qrRequire(field !in metadata)
                        val n = reader.varint()
                        // int32 batch IDs can be negative, encoded as ten-byte protobuf varints.
                        qrRequire(n in Int.MIN_VALUE.toLong()..0xffffffffL)
                        if (field != 5) qrRequire(n in 0..Int.MAX_VALUE.toLong())
                        metadata[field] = n.toInt()
                    }
                    else -> reader.skip(wire)
                }
            }
            val version = metadata[2] ?: 1
            val size = metadata[3] ?: 1
            val index = metadata[4] ?: 0
            qrRequire(version in 1..2, OtpQrError.UNSUPPORTED)
            qrRequire(tokens.isNotEmpty() && size in 1..256 && index in 0 until size)
            qrRequire(size == 1 || metadata.containsKey(5))
            return OtpQrPayload(tokens, if (size > 1) OtpQrPayload.Batch(metadata.getValue(5), size, index, version) else null)
        } finally { bytes.fill(0) }
    }

    private fun parseToken(bytes: ByteArray): OtpCredential {
        val reader = ProtoReader(bytes)
        val seen = mutableSetOf<Int>()
        var secret = ""
        var name = ""
        var issuer = ""
        val numbers = mutableMapOf<Int, Long>()
        while (!reader.done) {
            val (field, wire) = reader.tag()
            if (field in 1..7) qrRequire(seen.add(field))
            when (field) {
                1 -> {
                    reader.wire(wire, 2)
                    val raw = reader.bytes(1024)
                    try {
                        qrRequire(raw.isNotEmpty())
                        secret = KeePassTotpCodec.encodeBase32(raw)
                    } finally { raw.fill(0) }
                }
                2, 3 -> {
                    reader.wire(wire, 2)
                    val raw = reader.bytes(4096)
                    val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(raw)).toString()
                    if (field == 2) name = text else issuer = text
                }
                in 4..7 -> { reader.wire(wire, 0); numbers[field] = reader.varint() }
                else -> reader.skip(wire)
            }
        }
        qrRequire(secret.isNotEmpty())
        val algorithm = when (numbers[4]) {
            1L -> "SHA1"; 2L -> "SHA256"; 3L -> "SHA512"
            else -> throw OtpQrException(OtpQrError.UNSUPPORTED)
        }
        val digits = when (numbers[5]) { 1L -> 6; 2L -> 8; else -> throw OtpQrException(OtpQrError.UNSUPPORTED) }
        val type = when (numbers[6]) { 1L -> OtpType.HOTP; 2L -> OtpType.TOTP; else -> throw OtpQrException(OtpQrError.UNSUPPORTED) }
        val counter = numbers[7] ?: 0L
        qrRequire(counter >= 0)
        issuer = issuer.trim()
        name = name.trim()
        if (issuer.isNotEmpty() && name.startsWith("$issuer:", true)) name = name.substring(issuer.length + 1).trim()
        qrRequire(issuer.isNotEmpty() || name.isNotEmpty())
        return OtpCredential(secret, issuer, name, digits = digits, algorithm = algorithm, otpType = type,
            counter = if (type == OtpType.HOTP) counter else 0)
    }

    private class ProtoReader(private val data: ByteArray) {
        private var position = 0
        val done get() = position == data.size
        fun wire(actual: Int, expected: Int) = qrRequire(actual == expected)
        fun varint(): Long {
            var result = 0L
            for (i in 0..9) {
                qrRequire(position < data.size)
                val b = data[position++].toInt() and 255
                qrRequire(i < 9 || b <= 1)
                result = result or ((b and 127).toLong() shl (7 * i))
                if (b and 128 == 0) return result
            }
            throw OtpQrException(OtpQrError.INVALID)
        }
        fun tag(): Pair<Int, Int> {
            val tag = varint()
            qrRequire(tag in 8..0xffffffffL)
            return (tag ushr 3).toInt() to (tag and 7).toInt()
        }
        private fun length(): Int {
            val n = varint()
            qrRequire(n in 0..(data.size - position).toLong())
            return n.toInt()
        }
        fun bytes(max: Int = 48 * 1024): ByteArray {
            val n = length()
            qrRequire(n <= max, OtpQrError.TOO_LARGE)
            return data.copyOfRange(position, position + n).also { position += n }
        }
        fun skip(wire: Int) {
            val count = when (wire) { 0 -> { varint(); 0 }; 1 -> 8; 2 -> length(); 5 -> 4
                else -> throw OtpQrException(OtpQrError.INVALID) }
            qrRequire(count <= data.size - position)
            position += count
        }
    }
}

/** Immutable, bounded, all-or-nothing scan session. A failed image never changes earlier scans. */
data class OtpQrCollection(
    private val standalone: List<OtpCredential> = emptyList(),
    private val batches: Map<Int, Map<Int, OtpQrPayload>> = emptyMap()
) {
    val credentials: List<OtpCredential> get() = (standalone + batches.values.flatMap { parts ->
        parts.toSortedMap().values.flatMap { it.credentials }
    }).distinct()
    val missingParts: Int get() = batches.values.sumOf { it.values.first().batch!!.size - it.size }
    val canImport get() = credentials.isNotEmpty() && missingParts == 0

    fun add(payloads: List<OtpQrPayload>): OtpQrCollection {
        var result = this
        payloads.forEach { payload ->
            val batch = payload.batch
            result = if (batch == null) result.copy(standalone = (result.standalone + payload.credentials).distinct())
            else {
                val parts = result.batches[batch.id].orEmpty()
                val previous = parts.values.firstOrNull()?.batch
                qrRequire(previous == null || (previous.size == batch.size && previous.version == batch.version), OtpQrError.CONFLICT)
                qrRequire(parts[batch.index] == null || parts[batch.index] == payload, OtpQrError.CONFLICT)
                result.copy(batches = result.batches + (batch.id to (parts + (batch.index to payload))))
            }
            qrRequire(result.credentials.size <= 4096 && result.batches.size <= 32, OtpQrError.TOO_LARGE)
        }
        return result
    }

    fun bundle(label: String): VaultBundle {
        qrRequire(canImport, OtpQrError.INCOMPLETE)
        return VaultBundle(sourceLabel = label, sourceFormat = FormatId.OTP_URI_TXT,
            items = credentials.map { otp -> VaultItem(type = ItemType.TOTP,
                title = otp.issuer.ifBlank { otp.accountName.ifBlank { "Authenticator" } }, username = otp.accountName, totp = otp) })
    }
}
