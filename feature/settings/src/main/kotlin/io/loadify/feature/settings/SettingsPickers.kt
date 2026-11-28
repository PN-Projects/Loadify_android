package io.loadify.feature.settings

import io.loadify.core.algo.progress.Formatters
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.VideoContainer
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.FilenameTemplate
import io.loadify.core.model.settings.Settings
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** The radio choices behind each Settings picker, built from the enums so they never drift. */
internal object SettingsPickers {
    private const val BYTES_PER_KB = 1000.0

    /** Speed-limit choices in KB/s; 0 means no limit. */
    val SPEEDS = listOf(0, 500, 1_000, 2_000, 5_000, 10_000)

    fun speedLabel(kbps: Int): String = if (kbps == 0) "No limit" else Formatters.speed(kbps * BYTES_PER_KB)

    fun pickerFor(kind: PickerKind, s: Settings): Picker = when (kind) {
        PickerKind.FILE_NAME ->
            single(kind, "File name", FilenameTemplate.entries.map { it.name to it.label }, s.filenameTemplate.name)

        PickerKind.QUALITY ->
            single(kind, "Default quality", QualityPreset.entries.map { it.name to it.label }, s.defaultQuality.name)

        PickerKind.PARALLEL -> single(
            kind,
            "Parallel downloads",
            (Settings.MIN_PARALLEL..Settings.MAX_PARALLEL).map { "$it" to "$it at a time" },
            "${s.maxParallel}",
        )

        PickerKind.SPEED -> single(kind, "Speed limit", SPEEDS.map { "$it" to speedLabel(it) }, "${s.speedLimitKbps}")

        PickerKind.CHANNEL ->
            single(kind, "Update channel", EngineChannel.entries.map { it.name to it.label }, s.engineChannel.name)

        PickerKind.FORMAT -> Picker(
            kind,
            "Default format",
            persistentListOf(
                section("Video", VideoContainer.entries.map { it.name to it.label }, s.defaultVideoContainer.name),
                section("Audio", AudioFormat.entries.map { it.name to it.label }, s.defaultAudioFormat.name),
            ),
        )
    }

    private fun single(kind: PickerKind, title: String, options: List<Pair<String, String>>, selected: String) =
        Picker(kind, title, persistentListOf(section(null, options, selected)))

    private fun section(title: String?, options: List<Pair<String, String>>, selected: String) =
        PickerSection(title, options.map { (k, l) -> PickerOption(k, l) }.toImmutableList(), selected)
}
