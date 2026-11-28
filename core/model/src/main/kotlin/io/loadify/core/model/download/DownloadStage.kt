package io.loadify.core.model.download

/** Fine-grained engine stage reported while a job is in flight. */
enum class DownloadStage {
    DOWNLOADING,
    MERGING,
    CONVERTING,
    EMBEDDING_META,
    ;

    /** Post-processing stages render with the Purple progress bar. */
    val isPostProcessing: Boolean get() = this != DOWNLOADING
}
