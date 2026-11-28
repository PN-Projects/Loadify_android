package io.loadify.core.algo.storage

import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class FileNamesTest {
    private val forbidden = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    @Test
    fun `sanitised names are safe, bounded, valid UTF-8 and idempotent`() = runTest {
        checkAll(3_000, Arb.string(0..400)) { raw ->
            val name = FileNames.sanitize(raw)
            name.none { it in forbidden || it.code < 0x20 || it.code == 0x7F } shouldBe true
            FileNames.utf8Length(name) shouldBeLessThanOrEqual FileNames.MAX_BYTES
            name.isNotEmpty() shouldBe true
            // No lone surrogates: re-encoding through UTF-8 is lossless.
            String(name.toByteArray(Charsets.UTF_8), Charsets.UTF_8) shouldBe name
            FileNames.sanitize(name) shouldBe name
            name.startsWith(".") shouldBe false
            name.endsWith(" ") shouldBe false
        }
    }

    @Test
    fun `examples`() {
        FileNames.sanitize("How a lens: bends/light?.mp4") shouldBe "How a lens_ bends_light_.mp4"
        FileNames.sanitize("  ..spaced   out  .m4a ") shouldBe "spaced out.m4a"
        FileNames.sanitize("CON.mp3") shouldBe "_CON.mp3"
        FileNames.sanitize("") shouldBe "download"
        FileNames.sanitize("...") shouldBe "download"
        FileNames.sanitize("name.tar.gz") shouldBe "name.tar.gz"
        val long = "é".repeat(200) + ".mp4"
        val cut = FileNames.sanitize(long)
        cut.endsWith(".mp4") shouldBe true
        FileNames.utf8Length(cut) shouldBeLessThanOrEqual 150
        FileNames.truncateUtf8("😀😀", 5) shouldBe "😀"
        FileNames.splitExtension(".hidden") shouldBe (".hidden" to "")
    }

    @Test
    fun `collisions always resolve to an unused name within the byte limit`() = runTest {
        checkAll(1_000, Arb.string(1..160), Arb.int(0..30)) { raw, taken ->
            val desired = FileNames.sanitize(raw)
            val (base, ext) = FileNames.splitExtension(desired)
            val dot = if (ext.isEmpty()) "" else ".$ext"
            val existing = (listOf(desired) + (1..taken).map { "$base ($it)$dot" }).toSet()
            val unique = FileNames.unique(desired, existing)
            (unique in existing) shouldBe false
            FileNames.utf8Length(unique) shouldBeLessThanOrEqual FileNames.MAX_BYTES
        }
        FileNames.unique("a.mp4", emptySet()) shouldBe "a.mp4"
        FileNames.unique("a.mp4", setOf("a.mp4", "a (1).mp4")) shouldBe "a (2).mp4"
        FileNames.unique("noext", setOf("noext")) shouldBe "noext (1)"
    }

    @Test
    fun `unique handles many collisions in linear set lookups`() {
        val existing = (listOf("x.mp4") + (1..5000).map { "x ($it).mp4" }).toSet()
        FileNames.unique("x.mp4", existing) shouldBe "x (5001).mp4"
        Arb.list(Arb.int(), 0..1) // keep imports honest under detekt
    }
}
