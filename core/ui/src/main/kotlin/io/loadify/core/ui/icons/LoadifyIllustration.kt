package io.loadify.core.ui.icons

import androidx.annotation.DrawableRes
import io.loadify.core.ui.R

/** Minimal line illustrations for empty and error states, drawn in the palette. */
enum class LoadifyIllustration(@DrawableRes val res: Int) {
    EmptyActive(R.drawable.illustration_empty_active),
    EmptyHistory(R.drawable.illustration_empty_history),
    EmptySearch(R.drawable.illustration_empty_search),
    ErrorGeneric(R.drawable.illustration_error_generic),
}
