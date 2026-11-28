package io.loadify.core.engine.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OutputsAndTailTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `printed final path wins and subtitles follow it`() {
        val staging = temp.newFolder("s")
        val video = File(staging, "Clip.mp4").apply { writeBytes(ByteArray(10)) }
        File(staging, "Clip.en.vtt").writeText("WEBVTT")
        File(staging, "bigger.webm.part").writeBytes(ByteArray(100))
        File(staging, CommandBuilder.FINAL_PATHS_FILE).writeText(video.absolutePath + "\n")
        FinalOutputs.collect(staging).map { it.name } shouldBe listOf("Clip.mp4", "Clip.en.vtt")
    }

    @Test
    fun `paths outside staging are ignored and the largest finished file is used`() {
        val staging = temp.newFolder("s")
        val outside = temp.newFile("evil.mp4")
        File(staging, CommandBuilder.FINAL_PATHS_FILE).writeText(outside.absolutePath)
        File(staging, "a.m4a").writeBytes(ByteArray(5))
        File(staging, "b.mp4").writeBytes(ByteArray(50))
        File(staging, "c.mp4.part").writeBytes(ByteArray(500))
        File(staging, "cover.jpg").writeBytes(ByteArray(900))
        FinalOutputs.collect(staging).map { it.name } shouldBe listOf("b.mp4")
    }

    @Test
    fun `empty staging yields nothing`() {
        FinalOutputs.collect(temp.newFolder("empty")) shouldBe emptyList()
    }

    @Test
    fun `log tail keeps the newest lines and redacts them`() {
        val tail = LogTail(capacity = 3)
        (1..5).forEach { tail.add("line $it") }
        tail.text() shouldBe "line 3\nline 4\nline 5"
        tail.add("got https://x.org/v?token=SECRET")
        tail.text(extra = "ERROR: boom") shouldBe "line 5\ngot https://x.org/v?token=…\nERROR: boom"
        tail.text() shouldNotContain "SECRET"
    }
}
