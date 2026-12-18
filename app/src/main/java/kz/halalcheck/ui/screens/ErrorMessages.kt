package kz.halalcheck.ui.screens

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kz.halalcheck.R
import kz.halalcheck.ScanError
import kz.halalcheck.ai.Provider

/** What went wrong, in plain language. [provider] fills the "%s" some texts have. */
class ErrorMessage(@StringRes val title: Int, @StringRes private val body: Int, private val provider: Provider) {
    /** [detail] is the provider's own explanation. It stays in the provider's language, so it comes last. */
    @Composable
    fun text(detail: String? = null, separator: String = " ") =
        listOfNotNull(stringResource(body, provider.label), detail?.let { stringResource(R.string.err_detail, provider.label, it) }).joinToString(separator)
}

fun ScanError.message(provider: Provider): ErrorMessage {
    val (title, text) = when (this) {
        ScanError.NO_KEY -> R.string.err_no_key_title to R.string.err_no_key_text
        ScanError.INVALID_KEY -> R.string.err_invalid_key_title to R.string.err_invalid_key_text
        ScanError.NO_INTERNET -> R.string.err_no_internet_title to R.string.err_no_internet_text
        ScanError.LIMIT -> R.string.err_limit_title to R.string.err_limit_text
        ScanError.MODEL_MISSING -> R.string.err_model_title to R.string.err_model_text
        ScanError.NO_ANSWER -> R.string.err_reply_title to R.string.err_reply_text
        ScanError.REJECTED -> R.string.err_rejected_title to R.string.err_rejected_text
        ScanError.SERVER -> R.string.err_server_title to R.string.err_server_text
        ScanError.BAD_PHOTO -> R.string.err_photo_title to R.string.err_photo_text
    }
    return ErrorMessage(title, text, provider)
}
