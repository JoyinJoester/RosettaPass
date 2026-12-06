package takagi.ru.rosettapass.codec.passkey

import kotlinx.serialization.json.*
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.RSAPrivateCrtKeyParameters
import org.bouncycastle.crypto.params.RSAKeyParameters
import org.bouncycastle.crypto.util.PrivateKeyFactory
import org.bouncycastle.crypto.util.PublicKeyFactory
import org.bouncycastle.jce.provider.BouncyCastleProvider
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec.SkipReason
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec.SkipReason.*
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.IDN
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Provider
import java.security.Security
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.zip.DataFormatException
import java.util.zip.Inflater

class InvalidPasskeyField(val reason: SkipReason) : IllegalArgumentException(reason.name)

internal fun decodeTransferBytes(text: String, limit: Int, encoding: SkipReason, tooLarge: SkipReason): ByteArray {
    if (text.length > ((limit + 2) / 3) * 4) throw InvalidPasskeyField(tooLarge)
    val standard = '/' in text || '+' in text
    val bytes = try {
        (if (standard) Base64.getDecoder() else Base64.getUrlDecoder()).decode(text)
    } catch (_: IllegalArgumentException) {
        throw InvalidPasskeyField(encoding)
    }
    if (bytes.size > limit) {
        bytes.fill(0)
        throw InvalidPasskeyField(tooLarge)
    }
    val encoder = if (standard) Base64.getEncoder() else Base64.getUrlEncoder()
    if (encoder.withoutPadding().encodeToString(bytes) != text.trimEnd('=')) {
        bytes.fill(0)
        throw InvalidPasskeyField(encoding)
    }
    return bytes
}

object PasskeyPrfValidator {
    private fun seed(obj: JsonObject, name: String): ByteArray {
        val uv = name == "credWithUV"
        val element = obj[name] ?: throw InvalidPasskeyField(if (uv) PRF_UV_MISSING else PRF_NO_UV_MISSING)
        val text = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw InvalidPasskeyField(if (uv) PRF_UV_TYPE else PRF_NO_UV_TYPE)
        val sizeError = if (uv) PRF_UV_SIZE else PRF_NO_UV_SIZE
        if (text.length > 44) throw InvalidPasskeyField(sizeError)
        val bytes = decodeTransferBytes(text, 32, if (uv) PRF_UV_ENCODING else PRF_NO_UV_ENCODING, sizeError)
        if (bytes.size != 32) {
            bytes.fill(0)
            throw InvalidPasskeyField(sizeError)
        }
        return bytes
    }

    fun validate(value: JsonElement) {
        val obj = value as? JsonObject ?: throw InvalidPasskeyField(PRF_OBJECT)
        if (obj.keys.any { it !in setOf("algorithm", "credWithUV", "credWithoutUV") }) {
            throw InvalidPasskeyField(PRF_UNKNOWN_FIELD)
        }
        val algorithm = obj["algorithm"] ?: throw InvalidPasskeyField(PRF_ALGORITHM_MISSING)
        if (algorithm != JsonPrimitive("hmac-sha256")) throw InvalidPasskeyField(PRF_ALGORITHM)
        seed(obj, "credWithUV").fill(0)
        seed(obj, "credWithoutUV").fill(0)
    }
}

class PasskeyBlobs private constructor(
    val fields: JsonObject,
    internal val uncompressedSize: Int,
    private val frame: Frame
) {
    private enum class Frame { RAW, ZLIB, EXPLICIT_EMPTY }

    override fun toString() = "PasskeyBlobs(<redacted>)"

    fun exchangeFields(): JsonObject = buildJsonObject {
        fun asUrl(value: JsonElement) = JsonPrimitive(
            value.jsonPrimitive.content.replace('+', '-').replace('/', '_').trimEnd('=')
        )
        fields["credBlob"]?.let { put("credBlob", asUrl(it)) }
        (fields["hmacCredentials"] as? JsonObject)?.let { prf ->
            put("hmacCredentials", JsonObject(prf.mapValues { (name, value) ->
                if (name == "algorithm") value else asUrl(value)
            }))
        }
        (fields["largeBlob"] as? JsonObject)?.let { obj ->
            putJsonObject("largeBlob") {
                put("uncompressedSize", uncompressedSize)
                if (frame == Frame.EXPLICIT_EMPTY) {
                    put("data", "AwA")
                } else if (frame == Frame.RAW) {
                    put("data", asUrl(obj.getValue("data")))
                } else {
                    val zlib = compressedBytes(obj)
                    val raw = try { zlib.copyOfRange(2, zlib.size - 4) } finally { zlib.fill(0) }
                    try {
                        put("data", Base64.getUrlEncoder().withoutPadding().encodeToString(raw))
                    } finally {
                        raw.fill(0)
                    }
                }
            }
        }
    }

    companion object {
        private const val LIMIT = 65536

        private fun compressedBytes(obj: JsonObject): ByteArray {
            val data = obj["data"] ?: throw InvalidPasskeyField(LARGE_DATA_MISSING)
            return decodeTransferBytes(data.string(LARGE_DATA_TYPE), LIMIT + 128, LARGE_DATA_ENCODING, LARGE_DATA_LIMIT)
        }

        private fun JsonElement.string(reason: SkipReason) =
            (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw InvalidPasskeyField(reason)

        private fun claimedLength(obj: JsonObject): Int {
            val value = obj["uncompressedSize"] ?: throw InvalidPasskeyField(LARGE_SIZE_MISSING)
            val s = (value as? JsonPrimitive)?.content ?: throw InvalidPasskeyField(LARGE_SIZE_INVALID)
            if (s.isEmpty() || (s.length > 1 && s[0] == '0') || s.any { it !in '0'..'9' }) {
                throw InvalidPasskeyField(LARGE_SIZE_INVALID)
            }
            return s.toIntOrNull()?.takeIf { it <= LIMIT } ?: throw InvalidPasskeyField(LARGE_SIZE_LIMIT)
        }

        private fun hasZlibHeader(bytes: ByteArray): Boolean {
            if (bytes.size < 2) return false
            val cmf = bytes[0].toInt() and 255
            val flg = bytes[1].toInt() and 255
            return cmf and 15 == 8 && cmf ushr 4 <= 7 && (cmf * 256 + flg) % 31 == 0
        }

        private fun inflate(compressed: ByteArray, length: Int, raw: Boolean): ByteArray {
            val inflater = Inflater(raw)
            val result = ByteArray(length + 1)
            try {
                inflater.setInput(compressed)
                var size = 0
                while (!inflater.finished()) {
                    val n = inflater.inflate(result, size, result.size - size)
                    size += n
                    if (size > length) throw InvalidPasskeyField(LARGE_SIZE_MISMATCH)
                    if (n == 0 && !inflater.finished()) {
                        throw InvalidPasskeyField(
                            when {
                                inflater.needsDictionary() -> LARGE_DICTIONARY
                                inflater.needsInput() -> LARGE_TRUNCATED
                                else -> LARGE_CORRUPT
                            }
                        )
                    }
                }
                if (size != length) throw InvalidPasskeyField(LARGE_SIZE_MISMATCH)
                if (inflater.remaining != 0) throw InvalidPasskeyField(LARGE_TRAILING)
                return result.copyOf(length)
            } catch (_: DataFormatException) {
                throw InvalidPasskeyField(LARGE_CORRUPT)
            } finally {
                result.fill(0)
                inflater.end()
            }
        }

        fun parse(fields: JsonObject, remainingBytes: Long = Long.MAX_VALUE): PasskeyBlobs {
            if (fields.isEmpty() || fields.keys.any { it !in setOf("credBlob", "largeBlob", "hmacCredentials") }) {
                throw InvalidPasskeyField(EXT_UNKNOWN_FIELD)
            }
            fields["hmacCredentials"]?.let(PasskeyPrfValidator::validate)
            val size = fields["largeBlob"]?.let { value ->
                val obj = value as? JsonObject ?: throw InvalidPasskeyField(LARGE_OBJECT)
                if (obj.keys.any { it != "data" && it != "uncompressedSize" }) {
                    throw InvalidPasskeyField(LARGE_UNKNOWN_FIELD)
                }
                claimedLength(obj)
            } ?: 0
            if (size > remainingBytes) throw InvalidPasskeyField(LARGE_BATCH_LIMIT)
            val frame = (fields["largeBlob"] as? JsonObject)?.let { obj ->
                val compressed = compressedBytes(obj)
                try {
                    if (compressed.isEmpty() && size == 0) return@let Frame.EXPLICIT_EMPTY
                    try {
                        inflate(compressed, size, raw = true).fill(0)
                        Frame.RAW
                    } catch (rawError: InvalidPasskeyField) {
                        if (!hasZlibHeader(compressed)) throw rawError
                        inflate(compressed, size, raw = false).fill(0)
                        Frame.ZLIB
                    }
                } finally {
                    compressed.fill(0)
                }
            } ?: Frame.RAW
            fields["credBlob"]?.let {
                decodeTransferBytes(it.string(CRED_TYPE), 255, CRED_ENCODING, CRED_LIMIT).fill(0)
            }
            return PasskeyBlobs(fields, size, frame)
        }
    }
}

/** Validates PKCS#8 and derives the original COSE public key; never generates a replacement key. */
object CxfPasskeyMaterial {
    data class Material(val algorithm: Int, val cosePublicKey: String)

    fun decode(pkcs8: ByteArray, requestedAlgorithm: Int? = null): Material? = runCatching {
        val info = PrivateKeyInfo.getInstance(pkcs8)
        val key = PrivateKeyFactory.createKey(info)
        val fields: Map<Int, Any>
        val algorithm: Int
        when (key) {
            is ECPrivateKeyParameters -> {
                val p256 = SECNamedCurves.getByName("secp256r1")
                require(
                    key.parameters.n == p256.n && key.parameters.curve == p256.curve &&
                        key.parameters.g == p256.g && key.d > BigInteger.ZERO && key.d < p256.n
                )
                val point = key.parameters.g.multiply(key.d).normalize()
                algorithm = -7
                fields = linkedMapOf(
                    1 to 2, 3 to algorithm, -1 to 1,
                    -2 to point.affineXCoord.encoded, -3 to point.affineYCoord.encoded
                )
            }
            is RSAPrivateCrtKeyParameters -> {
                require(info.privateKeyAlgorithm.algorithm.id == "1.2.840.113549.1.1.1")
                require(key.modulus.bitLength() in 2048..8192 && key.publicExponent > BigInteger.ONE)
                require(key.p > BigInteger.ONE && key.q > BigInteger.ONE && key.p != key.q && key.p * key.q == key.modulus)
                val pMinusOne = key.p - BigInteger.ONE
                val qMinusOne = key.q - BigInteger.ONE
                require(key.dp == key.exponent.mod(pMinusOne) && key.dq == key.exponent.mod(qMinusOne))
                require(key.qInv.multiply(key.q).mod(key.p) == BigInteger.ONE)
                val lambda = pMinusOne.divide(pMinusOne.gcd(qMinusOne)).multiply(qMinusOne)
                require(key.exponent.multiply(key.publicExponent).mod(lambda) == BigInteger.ONE)
                require(requestedAlgorithm == null || requestedAlgorithm in listOf(-257, -37))
                algorithm = requestedAlgorithm ?: -257
                fields = linkedMapOf(
                    1 to 3, 3 to algorithm,
                    -1 to unsigned(key.modulus), -2 to unsigned(key.publicExponent)
                )
            }
            is Ed25519PrivateKeyParameters -> {
                algorithm = -8
                fields = linkedMapOf(1 to 1, 3 to algorithm, -1 to 6, -2 to key.generatePublicKey().encoded)
            }
            else -> return null
        }
        Material(algorithm, Base64.getEncoder().encodeToString(encodeCose(fields)))
    }.getOrNull()

    fun matchesPublicKey(material: Material, encoded: ByteArray): Boolean = runCatching {
        val expected = Base64.getDecoder().decode(material.cosePublicKey)
        if (MessageDigest.isEqual(expected, encoded)) return true
        MessageDigest.isEqual(expected, canonicalPublicKey(encoded, material.algorithm))
    }.getOrDefault(false)

    private fun canonicalPublicKey(encoded: ByteArray, algorithm: Int): ByteArray {
        require(algorithm in listOf(-7, -257, -37, -8))
        if (encoded.isNotEmpty() && (encoded[0].toInt() and 0xe0) == 0xa0) return encoded
        val info = SubjectPublicKeyInfo.getInstance(encoded)
        val fields: Map<Int, Any> = when (val key = PublicKeyFactory.createKey(info)) {
            is ECPublicKeyParameters -> {
                val p256 = SECNamedCurves.getByName("secp256r1")
                require(
                    algorithm == -7 && key.parameters.n == p256.n &&
                        key.parameters.curve == p256.curve && key.parameters.g == p256.g
                )
                val point = key.q.normalize()
                linkedMapOf(
                    1 to 2, 3 to algorithm, -1 to 1,
                    -2 to point.affineXCoord.encoded, -3 to point.affineYCoord.encoded
                )
            }
            is RSAKeyParameters -> {
                require(
                    algorithm in listOf(-257, -37) && !key.isPrivate &&
                        info.algorithm.algorithm.id == "1.2.840.113549.1.1.1"
                )
                linkedMapOf(
                    1 to 3, 3 to algorithm,
                    -1 to unsigned(key.modulus), -2 to unsigned(key.exponent)
                )
            }
            is Ed25519PublicKeyParameters -> {
                require(algorithm == -8)
                linkedMapOf(1 to 1, 3 to algorithm, -1 to 6, -2 to key.encoded)
            }
            else -> throw IllegalArgumentException("Unsupported passkey public key")
        }
        return encodeCose(fields)
    }

    private fun unsigned(value: BigInteger): ByteArray = value.toByteArray().let {
        if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it
    }

    private fun encodeCose(fields: Map<Int, Any>): ByteArray {
        val output = ByteArrayOutputStream()
        fun head(major: Int, value: Int) {
            when {
                value < 24 -> output.write(major * 32 + value)
                value <= 255 -> {
                    output.write(major * 32 + 24)
                    output.write(value)
                }
                else -> {
                    output.write(major * 32 + 25)
                    output.write(value shr 8)
                    output.write(value and 255)
                }
            }
        }
        fun integer(value: Int) = if (value >= 0) head(0, value) else head(1, -1 - value)
        head(5, fields.size)
        fields.forEach { (key, value) ->
            integer(key)
            when (value) {
                is Int -> integer(value)
                is ByteArray -> {
                    head(2, value.size)
                    output.write(value)
                }
                else -> error("Unsupported COSE value")
            }
        }
        return output.toByteArray()
    }
}

/** Lossless conversion between WebAuthn bytes, UUID and Bitwarden's b64. carrier. */
object PasskeyCredentialIdCodec {
    private val uuidPattern = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val base64Pattern = Regex("[A-Za-z0-9_+/\\-]+={0,2}")

    fun normalize(credentialId: String?): String? {
        val raw = credentialId?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val bytes = decode(raw) ?: return raw
        return if (bytes.size == 16) {
            val buffer = ByteBuffer.wrap(bytes)
            UUID(buffer.long, buffer.long).toString()
        } else {
            encode(bytes)
        }
    }

    fun toWebAuthnId(credentialId: String?): String? {
        val raw = credentialId?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return decode(raw)?.let(::encode) ?: raw
    }

    fun toBitwardenCredentialId(credentialId: String?): String? {
        val normalized = normalize(credentialId) ?: return null
        if (uuidPattern.matches(normalized)) return normalized
        return decode(normalized)?.let { "b64." + encode(it) } ?: normalized
    }

    fun decode(raw: String): ByteArray? {
        if (uuidPattern.matches(raw)) {
            val uuid = UUID.fromString(raw)
            return ByteBuffer.allocate(16).putLong(uuid.mostSignificantBits)
                .putLong(uuid.leastSignificantBits).array()
        }
        val encoded = if (raw.startsWith("b64.", ignoreCase = true)) raw.substring(4) else raw
        if (!base64Pattern.matches(encoded)) return null
        if (encoded.any { it == '+' || it == '/' } && encoded.any { it == '-' || it == '_' }) return null
        val unpadded = encoded.trimEnd('=')
        if (unpadded.length % 4 == 1) return null
        val padding = encoded.length - unpadded.length
        if (padding > 0 && (encoded.length % 4 != 0 || padding != (4 - unpadded.length % 4) % 4)) return null
        val canonical = unpadded.replace('+', '-').replace('/', '_')
        val decoded = runCatching { Base64.getUrlDecoder().decode(canonical) }.getOrNull() ?: return null
        return decoded.takeIf { it.isNotEmpty() && encode(it) == canonical }
    }

    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

object PasskeyRpIdNormalizer {
    fun normalize(rpId: String?): String? {
        val trimmed = rpId?.trim().orEmpty().trimEnd('.')
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        return runCatching { IDN.toASCII(lower, IDN.USE_STD3_ASCII_RULES) }.getOrDefault(lower)
    }
}

object PasskeyPrivateKeySupport {
    private const val PEM_BEGIN_PRIVATE_KEY = "-----BEGIN PRIVATE KEY-----"
    private const val PEM_END_PRIVATE_KEY = "-----END PRIVATE KEY-----"
    const val ALGORITHM_ES256 = -7
    const val ALGORITHM_RS256 = -257
    const val ALGORITHM_EDDSA = -8

    data class DecodedPrivateKey(
        val privateKey: PrivateKey,
        val pkcs8Bytes: ByteArray,
        val publicKeyAlgorithm: Int
    )

    fun decodeFlexiblePrivateKey(keyMaterial: String?): DecodedPrivateKey? {
        val normalized = keyMaterial?.trim().orEmpty()
        if (normalized.isBlank()) return null
        val pkcs8Bytes = extractPkcs8Bytes(normalized) ?: return null
        return decodePkcs8Bytes(pkcs8Bytes)
    }

    fun exportPem(keyMaterial: String?): String? {
        val decoded = decodeFlexiblePrivateKey(keyMaterial) ?: return null
        return try {
            pkcs8ToPem(decoded.pkcs8Bytes)
        } finally {
            decoded.pkcs8Bytes.fill(0)
        }
    }

    fun exportPkcs8Base64Url(keyMaterial: String?): String? {
        val decoded = decodeFlexiblePrivateKey(keyMaterial) ?: return null
        return try {
            Base64.getUrlEncoder().withoutPadding().encodeToString(decoded.pkcs8Bytes)
        } finally {
            decoded.pkcs8Bytes.fill(0)
        }
    }

    fun exportPkcs8Base64(keyMaterial: String?): String? {
        val decoded = decodeFlexiblePrivateKey(keyMaterial) ?: return null
        return try {
            Base64.getEncoder().encodeToString(decoded.pkcs8Bytes)
        } finally {
            decoded.pkcs8Bytes.fill(0)
        }
    }

    private fun extractPkcs8Bytes(keyMaterial: String): ByteArray? {
        val pemBody = keyMaterial
            .substringAfter(PEM_BEGIN_PRIVATE_KEY, missingDelimiterValue = keyMaterial)
            .substringBefore(PEM_END_PRIVATE_KEY, missingDelimiterValue = keyMaterial)
            .replace("\\s".toRegex(), "")
        return decodeBase64Compat(pemBody) ?: decodeBase64Compat(keyMaterial.replace("\\s".toRegex(), ""))
    }

    private fun decodePkcs8Bytes(pkcs8Bytes: ByteArray): DecodedPrivateKey? {
        val keySpec = PKCS8EncodedKeySpec(pkcs8Bytes)
        val candidates = listOf(
            "EC" to ALGORITHM_ES256,
            "RSA" to ALGORITHM_RS256,
            "Ed25519" to ALGORITHM_EDDSA
        )
        candidates.forEach { (keyAlgorithm, coseAlgorithm) ->
            val privateKey = generatePrivateKey(keyAlgorithm, keySpec)
            if (privateKey != null) {
                return DecodedPrivateKey(privateKey, pkcs8Bytes, coseAlgorithm)
            }
        }
        return null
    }

    private fun generatePrivateKey(keyAlgorithm: String, keySpec: PKCS8EncodedKeySpec): PrivateKey? {
        runCatching { KeyFactory.getInstance(keyAlgorithm).generatePrivate(keySpec) }.getOrNull()?.let { return it }
        val provider = getBundledBouncyCastleProvider() ?: return null
        return runCatching { KeyFactory.getInstance(keyAlgorithm, provider).generatePrivate(keySpec) }.getOrNull()
    }

    private fun getBundledBouncyCastleProvider(): Provider? {
        val existing = Security.getProvider("BC")
        if (existing?.javaClass?.name == BouncyCastleProvider::class.java.name) return existing
        val provider = BouncyCastleProvider()
        return runCatching {
            Security.addProvider(provider)
            provider
        }.getOrElse { provider }
    }

    private fun decodeBase64Compat(value: String): ByteArray? {
        val compact = value.replace("\\s".toRegex(), "")
        if (compact.isBlank()) return null
        val padded = compact.padEnd(compact.length + (4 - compact.length % 4) % 4, '=')
        val looksUrlSafe = compact.any { it == '-' || it == '_' }
        val candidates = if (looksUrlSafe) {
            listOf(
                { Base64.getUrlDecoder().decode(padded) },
                { Base64.getDecoder().decode(padded) }
            )
        } else {
            listOf(
                { Base64.getDecoder().decode(padded) },
                { Base64.getUrlDecoder().decode(padded) }
            )
        }
        candidates.forEach { decode ->
            val decoded = runCatching { decode() }.getOrNull()
            if (decoded != null && decoded.isNotEmpty()) return decoded
        }
        return null
    }

    private fun pkcs8ToPem(pkcs8Bytes: ByteArray): String {
        val body = Base64.getEncoder().encodeToString(pkcs8Bytes)
            .chunked(64)
            .joinToString("\n")
        return "$PEM_BEGIN_PRIVATE_KEY\n$body\n$PEM_END_PRIVATE_KEY"
    }
}
