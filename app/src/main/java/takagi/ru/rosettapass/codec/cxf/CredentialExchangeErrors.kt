package takagi.ru.rosettapass.codec.cxf

import androidx.annotation.StringRes
import androidx.credentials.providerevents.exception.ImportCredentialsInvalidJsonException
import androidx.credentials.providerevents.exception.ImportCredentialsNoExportOptionException
import androidx.credentials.providerevents.exception.ImportCredentialsProviderConfigurationException
import androidx.credentials.providerevents.exception.ImportCredentialsSystemErrorException
import androidx.credentials.providerevents.exception.ImportCredentialsUnknownCallerException
import androidx.credentials.providerevents.exception.ImportCredentialsUnknownErrorException
import androidx.credentials.providerevents.exception.RegisterExportProviderConfigurationException
import androidx.credentials.providerevents.exception.RegisterExportUnknownErrorException
import takagi.ru.rosettapass.R

object CredentialExchangeErrors {
    @StringRes
    fun message(error: Throwable): Int = when (error) {
        is ImportCredentialsProviderConfigurationException,
        is RegisterExportProviderConfigurationException -> R.string.exchange_unavailable
        is ImportCredentialsNoExportOptionException -> R.string.exchange_no_sources
        is ImportCredentialsInvalidJsonException,
        is CxfCredentialCodec.InvalidDocument -> R.string.exchange_invalid_data
        is ImportCredentialsUnknownCallerException,
        is SecurityException -> R.string.exchange_unverified_app
        is ImportCredentialsSystemErrorException,
        is ImportCredentialsUnknownErrorException,
        is RegisterExportUnknownErrorException -> R.string.exchange_system_error
        else -> R.string.exchange_failed
    }
}
