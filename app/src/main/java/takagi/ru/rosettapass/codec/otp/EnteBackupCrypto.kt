package takagi.ru.rosettapass.codec.otp

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import kotlinx.serialization.json.*
import org.bouncycastle.crypto.engines.ChaChaEngine
import org.bouncycastle.crypto.engines.ChaCha7539Engine
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64

/** Ente v1 single-message libsodium secretstream backups. See docs/format-coverage.md. */
internal object EnteBackupCrypto {
    private val nativeArgon2 by lazy { try { Argon2Kt() } catch (_: LinkageError) { null } }

    fun detect(bytes: ByteArray): Boolean = runCatching {
        val root = Json.parseToJsonElement(bytes.decodeToString().removePrefix("\uFEFF")).jsonObject
        root["kdfParams"] is JsonObject && root["encryptionNonce"] is JsonPrimitive && root["encryptedData"] is JsonPrimitive
    }.getOrDefault(false)

    fun decrypt(bytes: ByteArray, password: String): ByteArray {
        val root = Json.parseToJsonElement(bytes.decodeToString().removePrefix("\uFEFF")).jsonObject
        require(root["version"]?.jsonPrimitive?.intOrNull == 1) { "Unsupported Ente backup version" }
        val params = root["kdfParams"]!!.jsonObject
        val memory = params["memLimit"]!!.jsonPrimitive.long
        val operations = params["opsLimit"]!!.jsonPrimitive.int
        // Avoid process death from attacker-controlled allocations or unbounded KDF work.
        require(memory in 8192L..268435456L && memory % 1024L == 0L && operations in 1..32 &&
            memory * operations <= 4294967296L) {
            "Ente KDF exceeds mobile limits (256 MiB / 32 passes). Export plaintext from Ente first. / 请先从 Ente 导出明文"
        }
        val salt = Base64.getDecoder().decode(params["salt"]!!.jsonPrimitive.content)
        val header = Base64.getDecoder().decode(root["encryptionNonce"]!!.jsonPrimitive.content)
        val cipher = Base64.getDecoder().decode(root["encryptedData"]!!.jsonPrimitive.content)
        require(salt.size == 16 && header.size == 24 && cipher.size in 17..(32 * 1024 * 1024)) { "Invalid Ente encrypted backup" }
        val key = derive(password, salt, (memory / 1024).toInt(), operations)
        return try { openMessage(key, header, cipher) } finally { key.fill(0) }
    }

    private fun derive(password: String, salt: ByteArray, memoryKiB: Int, operations: Int): ByteArray {
        val encoded = password.toByteArray(Charsets.UTF_8)
        try {
            val native = nativeArgon2
            if (native != null) {
                val input = ByteBuffer.allocateDirect(encoded.size).apply { put(encoded); flip() }
                val saltInput = ByteBuffer.allocateDirect(salt.size).apply { put(salt); flip() }
                try {
                    return native.hash(mode = Argon2Mode.ARGON2_ID, password = input, salt = saltInput,
                        tCostInIterations = operations, mCostInKibibyte = memoryKiB, parallelism = 1,
                        hashLengthInBytes = 32, version = Argon2Version.V13).rawHashAsByteArray()
                } finally {
                    input.clear(); while (input.hasRemaining()) input.put(0.toByte())
                    saltInput.clear(); while (saltInput.hasRemaining()) saltInput.put(0.toByte())
                }
            }
            // The JVM test path also works on devices without the native library, within heap limits.
            require(memoryKiB.toLong() * 1024 * 2 < Runtime.getRuntime().maxMemory()) {
                "Insufficient memory for Ente backup; export plaintext from Ente first"
            }
            val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withSalt(salt)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13).withMemoryAsKB(memoryKiB)
                .withParallelism(1).withIterations(operations).build()
            return ByteArray(32).also { Argon2BytesGenerator().apply { init(params); generateBytes(encoded, it) } }
        } finally { encoded.fill(0) }
    }

    private fun openMessage(key: ByteArray, header: ByteArray, cipher: ByteArray): ByteArray {
        val state = IntArray(16)
        val initial = ByteBuffer.wrap("expand 32-byte k".toByteArray(Charsets.US_ASCII) + key + header.copyOfRange(0, 16)).order(ByteOrder.LITTLE_ENDIAN)
        for (i in state.indices) state[i] = initial.int
        val rounds = IntArray(16)
        ChaChaEngine.chachaCore(20, state, rounds)
        val subkey = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        for (i in intArrayOf(0, 1, 2, 3, 12, 13, 14, 15)) subkey.putInt(rounds[i] - state[i])
        state.fill(0); rounds.fill(0); initial.array().fill(0)
        val nonce = byteArrayOf(1, 0, 0, 0) + header.copyOfRange(16, 24)
        val engine = ChaCha7539Engine()
        val first = ByteArray(128)
        val macKey = ByteArray(32)
        val tagBlock = ByteArray(64)
        try {
            engine.init(false, ParametersWithIV(KeyParameter(subkey.array()), nonce))
            engine.processBytes(first, 0, first.size, first, 0)
            first.copyInto(macKey, 0, 0, 32)
            first.copyInto(tagBlock, 0, 64, 128)
            val tag = (cipher[0].toInt() xor tagBlock[0].toInt()) and 255
            tagBlock[0] = cipher[0]
            val length = cipher.size - 17
            val mac = Poly1305().apply {
                init(KeyParameter(macKey))
                update(tagBlock, 0, 64)
                update(cipher, 1, length)
                // Secretstream's historical padding is length % 16, unlike IETF AEAD padding.
                update(ByteArray(16), 0, length % 16)
                val lengths = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(0).putLong(64L + length).array()
                update(lengths, 0, lengths.size)
            }
            val calculated = ByteArray(16).also { mac.doFinal(it, 0) }
            val valid = MessageDigest.isEqual(calculated, cipher.copyOfRange(cipher.size - 16, cipher.size))
            calculated.fill(0)
            if (!valid) throw SecurityException("Incorrect Ente password or damaged backup / 密码错误或备份损坏")
            require(tag == 0 || tag == 3) { "Unsupported multi-message Ente backup" }
            return ByteArray(length).also { engine.processBytes(cipher, 1, length, it, 0) }
        } finally {
            first.fill(0); macKey.fill(0); tagBlock.fill(0); subkey.array().fill(0)
        }
    }
}
