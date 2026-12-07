package takagi.ru.rosettapass.codec.otp

import java.nio.ByteBuffer
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec

/** RFC 4226 / 6238 verification. Does not advance or persist a HOTP counter. */
object OtpVerification {
    fun uri(otp: OtpCredential, title: String): String {
        validate(otp)
        decodeSecret(otp.secret).fill(0)
        return KeePassTotpCodec.buildOtpAuthUri(otp, title)
    }
    private fun validate(otp: OtpCredential) {
        require(otp.otpType in setOf(OtpType.TOTP, OtpType.HOTP)) { "Only standard TOTP/HOTP is supported here" }
        require(otp.digits in setOf(6, 8) && otp.period > 0 && otp.counter >= 0)
        require(otp.algorithm.uppercase(Locale.ROOT) in setOf("SHA1", "SHA256", "SHA512"))
    }
    fun code(otp: OtpCredential, unixSeconds: Long): String {
        validate(otp)
        require(unixSeconds >= 0)
        val key = decodeSecret(otp.secret)
        val counter = if(otp.otpType == OtpType.HOTP) otp.counter else unixSeconds / otp.period
        val digest = try {
            Mac.getInstance("Hmac" + otp.algorithm.uppercase(Locale.ROOT)).apply {
                init(SecretKeySpec(key, algorithm))
            }.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        } finally { key.fill(0) }
        try {
            val offset = digest.last().toInt() and 15
            val binary = ByteBuffer.wrap(digest, offset, 4).int and 0x7fffffff
            return (binary % if(otp.digits == 8) 100000000 else 1000000).toString().padStart(otp.digits, '0')
        } finally { digest.fill(0) }
    }
    private fun decodeSecret(value: String): ByteArray {
        val text = value.filterNot(Char::isWhitespace).trimEnd('=').uppercase(Locale.ROOT)
        require(text.isNotEmpty() && text.length <= 4096) { "Invalid OTP secret" }
        val output = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        text.forEach {
            val n = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(it)
            require(n >= 0) { "Invalid OTP secret" }
            buffer = (buffer shl 5) or n
            bits += 5
            if(bits >= 8) { bits -= 8; output.write((buffer shr bits) and 255) }
        }
        require(bits < 5 && (buffer and ((1 shl bits) - 1)) == 0) { "Invalid OTP padding" }
        return output.toByteArray()
    }
}
