package io.loadify.core.model

/** The one suggested action shown with an error. [None] means no button. */
enum class ErrorAction {
    Retry,
    UpdateEngine,
    PickNewLocation,
    OpenSettings,
    FreeSpace,
    None,
}
