package io.loadify.core.model.settings

import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.loadify.core.model.download.DestinationType
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class SettingsTest {

    @Test
    fun `defaults match the documented settings`() {
        val s = Settings()
        s.saveLocationType shouldBe DestinationType.MEDIASTORE
        s.wifiOnly shouldBe true
        s.maxParallel shouldBe 2
        s.probeTimeoutSec shouldBe 45
        s.validated() shouldBe s
    }

    @Test
    fun `validated clamps ranges, repairs SAF without uri and is idempotent`() = runTest {
        checkAll(
            1_000,
            Arb.int(),
            Arb.int(),
            Arb.int(),
            Arb.long(),
            Arb.enum<DestinationType>(),
            Arb.string(0..2_000).orNull(),
            Arb.boolean(),
        ) { parallel, speed, timeout, lastCheck, type, uri, wifi ->
            val v = Settings(
                maxParallel = parallel,
                speedLimitKbps = speed,
                probeTimeoutSec = timeout,
                engineLastCheck = lastCheck,
                saveLocationType = type,
                saveLocationUri = uri,
                wifiOnly = wifi,
                extractorArgs = uri.orEmpty(),
            ).validated()
            v.maxParallel shouldBeInRange Settings.MIN_PARALLEL..Settings.MAX_PARALLEL
            v.speedLimitKbps shouldBeInRange 0..Settings.MAX_SPEED_LIMIT_KBPS
            v.probeTimeoutSec shouldBeInRange Settings.MIN_PROBE_TIMEOUT_SEC..Settings.MAX_PROBE_TIMEOUT_SEC
            (v.engineLastCheck >= 0) shouldBe true
            (v.extractorArgs.length <= Settings.MAX_TEXT_LENGTH) shouldBe true
            if (v.saveLocationType == DestinationType.SAF_TREE) (v.saveLocationUri.isNullOrBlank()) shouldBe false
            v.validated() shouldBe v
        }
    }
}
