package takagi.ru.rosettapass.codec.cxf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.credentials.providerevents.ProviderEventsManager
import androidx.credentials.providerevents.transfer.CredentialTypes
import androidx.credentials.providerevents.transfer.ExportEntry
import androidx.credentials.providerevents.transfer.RegisterExportRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.R
import java.security.MessageDigest
import java.security.SecureRandom

object CredentialExchangeRegistrar {
    val supportedTypes = setOf(
        CredentialTypes.CREDENTIAL_TYPE_BASIC_AUTH,
        CredentialTypes.CREDENTIAL_TYPE_PUBLIC_KEY
    )
    private const val PREFS_NAME = "rosettapass_cxf_entry"
    private const val SECRET_KEY = "cxf_export_entry_secret_v1"
    private val mutex = Mutex()

    suspend fun register(context: Context, subtitleOverride: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val appContext = context.applicationContext
                val secret = getOrCreateSecret(appContext)
                val drawable = appContext.packageManager.getApplicationIcon(appContext.applicationInfo)
                val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, bitmap.width, bitmap.height)
                drawable.draw(Canvas(bitmap))
                val entry = ExportEntry(
                    id = secret,
                    accountDisplayName = "RosettaPass",
                    userDisplayName = subtitleOverride ?: appContext.getString(R.string.exchange_source),
                    icon = bitmap,
                    supportedCredentialTypes = supportedTypes,
                )
                ProviderEventsManager.create(appContext)
                    .registerExport(RegisterExportRequest.create(appContext, listOf(entry)))
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }

    fun matchesSecret(context: Context, received: String): Boolean {
        if (received.length !in 32..128) return false
        val expected = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(SECRET_KEY, null) ?: return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            received.toByteArray(Charsets.UTF_8)
        )
    }

    private fun getOrCreateSecret(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(SECRET_KEY, null)?.let { return it }
        val fresh = CxfCredentialCodec.base64Url(ByteArray(32).also { SecureRandom().nextBytes(it) })
        prefs.edit().putString(SECRET_KEY, fresh).apply()
        return fresh
    }
}
