package io.loadify.feature.get.options

import io.kotest.matchers.shouldBe
import io.loadify.core.download.NetworkState
import io.loadify.core.model.media.SubtitleTrack
import io.loadify.core.model.settings.Settings
import io.loadify.core.testing.Samples
import java.util.Locale
import org.junit.Test

class OptionRulesTest {
    private fun track(lang: String, auto: Boolean) = SubtitleTrack(lang, null, auto, listOf("vtt"))

    private val info = Samples.info(
        subtitles = mapOf("de" to track("de", false), "en" to track("en", false)),
        automaticCaptions = listOf("en-orig", "en", "fr", "ja", "hi").associateWith { track(it, true) },
    )

    @Test
    fun `auto translations are hidden except preferred and original`() {
        val choices = OptionRules.subtitleChoices(info, listOf("hi"))
        // Preferred first; then manual tracks by display name (locale-dependent), auto last.
        choices.first().key shouldBe "a:hi"
        choices.map { it.key }.toSet() shouldBe setOf("a:hi", "m:de", "m:en", "a:en-orig")
        choices.last().key shouldBe "a:en-orig"
    }

    @Test
    fun `default ticks prefer manual tracks`() {
        val choices = OptionRules.subtitleChoices(info, listOf("en", "fr"))
        OptionRules.defaultSubtitles(choices, listOf("en", "fr")) shouldBe setOf("m:en", "a:fr")
        val selection = OptionRules.subtitleSelection(choices, setOf("m:en", "a:fr"), embed = true)
        selection?.languages shouldBe listOf("en", "fr")
        selection?.includeAutomatic shouldBe true
    }

    @Test
    fun `preferred languages fall back to the device language`() {
        OptionRules.preferredLanguages(Settings(subtitleLangs = "EN, pt-BR"), Locale.JAPAN) shouldBe
            listOf("en", "pt-br")
        OptionRules.preferredLanguages(Settings(), Locale.JAPAN) shouldBe listOf("ja")
    }

    @Test
    fun `button and row sizes show estimates honestly`() {
        OptionRules.buttonLabel("1080p", 148 * Samples.MB, estimate = false) shouldBe "Download · 1080p · 148 MB"
        OptionRules.buttonLabel("720p", 76 * Samples.MB, estimate = true) shouldBe "Download · 720p · ~76 MB"
        OptionRules.buttonLabel("Original", null, estimate = true) shouldBe "Download · Original · size unknown"
        OptionRules.rowSize(null, estimate = true) shouldBe "~"
    }

    @Test
    fun `mobile data hint only above the threshold or with Wi-Fi only`() {
        val cellular = NetworkState(connected = true, unmetered = false)
        OptionRules.dataHint(cellular, wifiOnly = false, bytes = 150 * Samples.MB) shouldBe null
        OptionRules.dataHint(cellular, wifiOnly = false, bytes = 412 * Samples.MB) shouldBe
            "You're on mobile data. This uses about 412 MB."
        OptionRules.dataHint(NetworkState(connected = true, unmetered = true), wifiOnly = true, bytes = 1) shouldBe null
        OptionRules.dataHint(NetworkState(connected = false, unmetered = false), wifiOnly = true, bytes = 1) shouldBe
            null
    }
}
