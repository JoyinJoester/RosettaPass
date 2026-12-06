package takagi.ru.rosettapass.codec.otp

import takagi.ru.rosettapass.R

fun OtpQrError.messageRes(): Int = when (this) {
    OtpQrError.INVALID -> R.string.qr_invalid
    OtpQrError.UNSUPPORTED -> R.string.qr_unsupported
    OtpQrError.TOO_LARGE -> R.string.qr_too_large
    OtpQrError.INCOMPLETE -> R.string.qr_incomplete
    OtpQrError.CONFLICT -> R.string.qr_conflict
    OtpQrError.NO_QR -> R.string.qr_not_found
    OtpQrError.IMAGE -> R.string.qr_image_error
    OtpQrError.CAMERA -> R.string.qr_camera_error
}
