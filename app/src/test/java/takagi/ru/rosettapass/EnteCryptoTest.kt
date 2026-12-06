package takagi.ru.rosettapass

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.otp.EnteBackupCrypto
import java.util.Base64

class EnteCryptoTest {
    private val corpus = Json.parseToJsonElement(javaClass.getResource("/ente-vectors.json")!!.readText()).jsonObject
    private val password = corpus["password"]!!.jsonPrimitive.content

    @Test fun decryptsIndependentLibsodiumVectorsAtEveryBlockBoundary() {
        for (vector in corpus["vectors"]!!.jsonArray) {
            val row = vector.jsonObject
            assertArrayEquals(Base64.getDecoder().decode(row["plaintext"]!!.jsonPrimitive.content),
                EnteBackupCrypto.decrypt(row["backup"].toString().toByteArray(), password))
        }
    }

    @Test fun rejectsWrongPasswordTamperingVersionsAndUnboundedKdf() {
        val original = corpus["vectors"]!!.jsonArray.last().jsonObject["backup"]!!.jsonObject
        assertThrows(SecurityException::class.java) { EnteBackupCrypto.decrypt(original.toString().toByteArray(), "wrong") }
        val encrypted = Base64.getDecoder().decode(original["encryptedData"]!!.jsonPrimitive.content)
        for (index in listOf(0, 1, encrypted.lastIndex)) {
            val damaged = encrypted.copyOf().apply { this[index] = (this[index].toInt() xor 1).toByte() }
            val changed = JsonObject(original + ("encryptedData" to JsonPrimitive(Base64.getEncoder().encodeToString(damaged))))
            assertThrows(SecurityException::class.java) { EnteBackupCrypto.decrypt(changed.toString().toByteArray(), password) }
        }
        val version = JsonObject(original + ("version" to JsonPrimitive(2)))
        assertThrows(IllegalArgumentException::class.java) { EnteBackupCrypto.decrypt(version.toString().toByteArray(), password) }
        val hugeKdf = JsonObject(original["kdfParams"]!!.jsonObject + ("memLimit" to JsonPrimitive(Long.MAX_VALUE)))
        val huge = JsonObject(original + ("kdfParams" to hugeKdf))
        assertThrows(IllegalArgumentException::class.java) { EnteBackupCrypto.decrypt(huge.toString().toByteArray(), password) }
    }
}
