package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.*

/** Inputs come from Python csv/json/zipfile, PyCryptodome and libsodium, not our exporters. */
class NativeFixtureImportTest {
    private fun fixture(name: String) = javaClass.getResource("/native/$name")!!.readBytes()
    @Test fun independentManagerFilesPreserveExactCredentials() {
        for (name in listOf("proton.json", "proton.zip", "lastpass.csv", "nordpass.csv", "dashlane.zip")) {
            val item = FormatRegistry.importBytes(fixture(name), name).items.single()
            assertEquals(name, "  synthetic,\"secret\"\r\nline2  ", item.password)
            assertEquals(name, " user ", item.username)
            assertEquals(name, "Work", item.folder)
            assertEquals(name, listOf("https://example.invalid"), item.urls)
        }
    }
    @Test fun independentAuthenticatorEncryptionPreservesOtpAndRejectsWrongPasswords() {
        for (name in listOf("twofas.2fas", "twofas-encrypted.2fas", "ente.txt", "ente-encrypted.json", "aegis-encrypted.json")) {
            val bytes = fixture(name)
            val detected = FormatRegistry.detectFormat(bytes, name)
            assertEquals(name, name.contains("encrypted"), FormatRegistry.requiresPasswordToImport(bytes, detected))
            val bundle = FormatRegistry.importBytes(bytes, name, password = "test-master-password")
            assertTrue(name, bundle.warnings.isEmpty())
            assertEquals(name, OtpCredential("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", "Rosetta Interop", "synthetic@example.invalid",
                period = 60, digits = 8, algorithm = "SHA256"), bundle.items.single().totp)
            if (name.contains("encrypted")) assertThrows(Exception::class.java) { FormatRegistry.importBytes(bytes, name, password = "wrong") }
        }
    }
}
