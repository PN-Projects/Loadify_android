package io.loadify.feature.get.navigation

import kotlinx.serialization.Serializable

/** Get tab home. */
@Serializable
data object GetRoute

/** Analyzing a single link; also the share-sheet entry point. */
@Serializable
data class AnalyzeRoute(val url: String)

/**
 * Options for a probed link. [items] is a compact range ("1-5,8") of chosen playlist entries
 * when coming from the picker; null for a single item.
 */
@Serializable
data class OptionsRoute(val probeKey: String, val items: String? = null)

@Serializable
data class PlaylistRoute(val probeKey: String)

/** Several links pasted at once. */
@Serializable
data class BatchRoute(val urls: List<String>)
