package takagi.ru.rosettapass.codec.otp

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import takagi.ru.rosettapass.codec.readVaultBytes

object OtpQrImageDecoder {
    fun decode(context: Context, uri: Uri): List<String> {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readVaultBytes(16 * 1024 * 1024) }
                ?: throw OtpQrException(OtpQrError.IMAGE)
        } catch (_: Exception) { throw OtpQrException(OtpQrError.IMAGE) }
        try { return decode(bytes) } finally { bytes.fill(0) }
    }

    fun decode(bytes: ByteArray): List<String> {
        qrRequire(bytes.size <= 16 * 1024 * 1024, OtpQrError.TOO_LARGE)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        qrRequire(options.outWidth > 0 && options.outHeight > 0, OtpQrError.IMAGE)
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 3072) options.inSampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw OtpQrException(OtpQrError.IMAGE)
        val pixels = IntArray(bitmap.width * bitmap.height)
        val width = bitmap.width
        val height = bitmap.height
        try { bitmap.getPixels(pixels, 0, width, 0, 0, width, height) } finally { bitmap.recycle() }
        try {
            val source = RGBLuminanceSource(width, height, pixels)
            val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")
            val found = linkedSetOf<String>()
            for (candidate in listOf(source, source.invert())) {
                try {
                    QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(candidate)), hints)
                        .forEach { found += it.text }
                } catch (_: ReaderException) { /* Try the opposite contrast. */ }
            }
            qrRequire(found.isNotEmpty(), OtpQrError.NO_QR)
            return found.toList()
        } finally { pixels.fill(0) }
    }
}
