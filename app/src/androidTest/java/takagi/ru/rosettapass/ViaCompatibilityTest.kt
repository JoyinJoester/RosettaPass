package takagi.ru.rosettapass

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dalvik.system.InMemoryDexClassLoader
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.*
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Optional interoperability check against the public Via 7.5.0 release.
 * The APK is supplied locally by the test runner and is never bundled or installed.
 */
@RunWith(AndroidJUnit4::class)
class ViaCompatibilityTest {
    @Test fun nativeViaCodecAndRosettaPassAgreeOnCredentials() {
        val path = InstrumentationRegistry.getArguments().getString("viaApkPath")
        assumeTrue("Supply the official Via 7.5.0 APK with -e viaApkPath", path != null)
        val apk = File(path!!)
        val hash = MessageDigest.getInstance("SHA-256").digest(apk.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("47cc578541dbfa9ed6b65072565e2ef258a246c4eff7a60b6d8db626f15f1587", hash)
        val dex = ZipFile(apk).use { zip -> zip.getInputStream(zip.getEntry("classes.dex")).use { it.readBytes() } }
        val loader = InMemoryDexClassLoader(ByteBuffer.wrap(dex), ClassLoader.getSystemClassLoader())
        val writerClass = loader.loadClass("c6.v0")
        val writer = writerClass.getField("a").get(null)
        val write = writerClass.getMethod("b", *Array(5) { String::class.java })
        val readerClass = loader.loadClass("com.tuyafeng.wormhole.AndroidPasswordCsv")
        val reader = readerClass.getField("a").get(null)
        val read = readerClass.getMethod("a", java.io.BufferedReader::class.java)
        val values = listOf("example.invalid", "https://example.invalid/a,b?q=a%2Bb", " synthetic-user ",
            " \tsynthetic,\"password\"\r\nline2 ", " note\nend ")
        val nativeRow = write.invoke(writer, *values.toTypedArray()) as String
        val source = "name,url,username,password,note\r\n$nativeRow\r\n"
        val item = FormatRegistry.importBytes(source.toByteArray(), "pass.csv", FormatId.VIA_CSV).items.single()
        assertEquals(values, listOf(item.title, item.urls.single(), item.username, item.password, item.notes))
        val rosetta = FormatRegistry.exportBytes(listOf(item), FormatId.VIA_CSV).first.decodeToString()
        val nativeRecords = read.invoke(reader, rosetta.reader().buffered()) as List<*>
        assertEquals(1, nativeRecords.size)
        val record = nativeRecords.single()!!
        val restored = listOf("a", "d", "e", "c", "b").map { record.javaClass.getMethod(it).invoke(record) }
        assertEquals(values, restored)
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "via-native-synthetic.csv")
            .writeText(source)
    }
}
