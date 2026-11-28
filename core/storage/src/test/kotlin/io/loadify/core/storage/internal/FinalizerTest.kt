package io.loadify.core.storage.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FinalizerTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** In-memory sink that records the protocol and can inject failures at each step. */
    private class FakeSink(
        private val existing: Set<String> = emptySet(),
        private val failCreate: Throwable? = null,
        private val failWriteAfter: Int? = null,
        private val failPublish: Throwable? = null,
        private val onWrite: () -> Unit = {},
    ) : Sink {
        val written = ByteArrayOutputStream()
        var createdName: String? = null
        var published = false
        var discarded = false
        override val displayDir = "Movies/Loadify"

        override fun existingNames() = existing

        override fun create(name: String, mime: String): PendingEntry {
            failCreate?.let { throw it }
            createdName = name
            return object : PendingEntry {
                override fun open(): OutputStream = object : OutputStream() {
                    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        onWrite()
                        if (failWriteAfter != null &&
                            written.size() + len > failWriteAfter
                        ) {
                            throw IOException("write failed: ENOSPC")
                        }
                        written.write(b, off, len)
                    }
                }

                override fun publish(): Published {
                    failPublish?.let { throw it }
                    published = true
                    return Published("content://media/1", requireNotNull(createdName))
                }

                override fun discard() {
                    discarded = true
                }
            }
        }
    }

    private fun staged(bytes: Int) = temp.newFile("staged.bin").apply {
        writeBytes(ByteArray(bytes) { (it % 251).toByte() })
    }

    @Test
    fun `copies, verifies, publishes under a sanitised collision-free name`() = runTest {
        val src = staged(200_000)
        val sink = FakeSink(existing = setOf("clip_ one.mp4"))
        val saved = requireNotNull(Finalizer.save(sink, src, "Clip: one.mp4", "video/mp4").getOrNull())
        saved.displayName shouldBe "Clip_ one (1).mp4"
        saved.sizeBytes shouldBe 200_000
        saved.displayPath shouldBe "Movies/Loadify/Clip_ one (1).mp4"
        sink.written.toByteArray().contentEquals(src.readBytes()) shouldBe true
        sink.published shouldBe true
        sink.discarded shouldBe false
    }

    @Test
    fun `disk full mid-copy is NO_SPACE and leaves nothing behind`() = runTest {
        val sink = FakeSink(failWriteAfter = 70_000)
        Finalizer.save(sink, staged(200_000), "a.mp4", "video/mp4").errorOrNull()?.code shouldBe ErrorCode.NO_SPACE
        sink.discarded shouldBe true
        sink.published shouldBe false
    }

    @Test
    fun `revoked folder is DEST_INVALID`() = runTest {
        val sink = FakeSink(failCreate = SecurityException("revoked"))
        Finalizer.save(sink, staged(10), "a.mp4", "video/mp4").errorOrNull()?.code shouldBe ErrorCode.DEST_INVALID
    }

    @Test
    fun `publish failure discards the pending entry`() = runTest {
        val sink = FakeSink(failPublish = IOException("Could not publish"))
        Finalizer.save(sink, staged(10), "a.mp4", "video/mp4").errorOrNull()?.code shouldBe ErrorCode.UNKNOWN
        sink.discarded shouldBe true
    }

    @Test
    fun `missing staged file is reported, not thrown`() = runTest {
        val missing = temp.root.resolve("nope.mp4")
        Finalizer.save(FakeSink(), missing, "a.mp4", "video/mp4").errorOrNull()?.code shouldBe
            ErrorCode.POSTPROCESS_FAILED
    }

    @Test
    fun `cancellation mid-copy discards and propagates`() = runTest {
        lateinit var job: Job
        lateinit var sink: FakeSink
        sink = FakeSink(onWrite = { if (sink.written.size() > 100_000) job.cancel() })
        val src = staged(500_000)
        job = launch { Finalizer.save(sink, src, "a.mp4", "video/mp4") }
        job.join()
        job.isCancelled shouldBe true
        sink.discarded shouldBe true
        sink.published shouldBe false
    }

    @Test
    fun `short copies are never accepted`() = runTest {
        shouldThrow<IOException> { StreamCopier.copy(ByteArrayInputStream(ByteArray(5)), ByteArrayOutputStream(), 10) }
        StreamCopier.copy(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), 0) shouldBe 0
    }

    @Test
    fun `collision check is case-insensitive and keeps the original casing`() {
        Finalizer.uniqueName("Clip.MP4", setOf("clip.mp4", "clip (1).mp4")) shouldBe "Clip (2).MP4"
        Finalizer.uniqueName("new.mp4", setOf("clip.mp4")) shouldBe "new.mp4"
    }

    @Test
    fun `error mapping`() {
        StorageErrors.map(IOException("No space left on device")).code shouldBe ErrorCode.NO_SPACE
        StorageErrors.map(java.io.FileNotFoundException("gone")).code shouldBe ErrorCode.DEST_INVALID
        StorageErrors.map(IllegalArgumentException("bad uri")).code shouldBe ErrorCode.DEST_INVALID
        StorageErrors.map(IOException("other")).code shouldBe ErrorCode.UNKNOWN
        StorageErrors.map(RuntimeException("x")).code shouldBe ErrorCode.UNKNOWN
    }
}
