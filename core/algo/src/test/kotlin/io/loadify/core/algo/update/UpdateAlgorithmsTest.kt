package io.loadify.core.algo.update

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.subsequence
import io.kotest.property.checkAll
import io.loadify.core.algo.url.GitHubHosts
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class UpdateAlgorithmsTest {

    private val arbVersion = io.kotest.property.arbitrary.arbitrary {
        ReleaseVersion(Arb.int(0..30).bind(), Arb.int(0..99).bind(), Arb.int(0..99).bind())
    }

    // --- ReleaseVersion ---

    @Test
    fun `parses release tags and rejects everything else`() {
        ReleaseVersion.parseTag("v1.4.2") shouldBe ReleaseVersion(1, 4, 2)
        ReleaseVersion.parseTag("1.0.0") shouldBe ReleaseVersion(1, 0, 0)
        ReleaseVersion.parseTag(" v2.10.99 ") shouldBe ReleaseVersion(2, 10, 99)
        listOf("", "v", "1.0", "1.0.0.0", "1.0.0-local", "v1.0.0-rc1", "1.100.0", "1.0.100", "x1.0.0", "v-1.0.0")
            .forEach { ReleaseVersion.parseTag(it).shouldBeNull() }
    }

    @Test
    fun `version code order equals lexicographic part order`() = runTest {
        checkAll(2_000, arbVersion, arbVersion) { a, b ->
            val oracle = compareValuesBy(a, b, { it.major }, { it.minor }, { it.patch })
            Integer.signum(a.compareTo(b)) shouldBe Integer.signum(oracle)
            ReleaseVersion.parseTag("v$a") shouldBe a
        }
    }

    @Test
    fun `version code matches the build rule`() {
        ReleaseVersion(1, 0, 1).versionCode shouldBe 10001
        ReleaseVersion(2, 3, 4).versionCode shouldBe 20304
    }

    // --- ReleaseAssets.pickApk ---

    @Test
    fun `picks the first supported abi the release ships`() = runTest {
        val all = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        checkAll(1_000, arbVersion, Arb.subsequence(all), Arb.subsequence(all), Arb.boolean()) {
                v,
                shipped,
                device,
                noise,
            ->
            val assets = shipped.map { ReleaseAssets.apkName(v, it) } +
                (if (noise) listOf(ReleaseAssets.CHECKSUMS, "Loadify-9.9.9-arm64-v8a.apk") else emptyList())
            val oracle = device.firstOrNull { it in shipped }?.let { ReleaseAssets.apkName(v, it) }
            ReleaseAssets.pickApk(assets, v, device) shouldBe oracle
        }
    }

    // --- ReleaseAssets.parseChecksums ---

    private val hexA = "a".repeat(64)
    private val hexB = "B".repeat(64)

    @Test
    fun `parses sha256sum output in text and binary mode`() {
        val text = "$hexA  Loadify-1.0.1-x86.apk\n$hexB *Loadify-1.0.1-x86_64.apk\r\n\n"
        ReleaseAssets.parseChecksums(text) shouldBe mapOf(
            "Loadify-1.0.1-x86.apk" to hexA,
            "Loadify-1.0.1-x86_64.apk" to hexB.lowercase(),
        )
    }

    @Test
    fun `skips malformed lines and drops conflicting entries`() {
        val text = """
            nothex  a.apk
            ${"a".repeat(63)}  short.apk
            $hexA
            $hexA  dup.apk
            $hexB  dup.apk
            $hexA  same.apk
            $hexA  same.apk
        """.trimIndent()
        ReleaseAssets.parseChecksums(text) shouldBe mapOf("same.apk" to hexA)
    }

    @Test
    fun `normalises github digests`() {
        ReleaseAssets.digestSha256("sha256:$hexB") shouldBe hexB.lowercase()
        ReleaseAssets.digestSha256(hexA).shouldBeNull()
        ReleaseAssets.digestSha256("sha512:$hexA").shouldBeNull()
        ReleaseAssets.digestSha256("sha256:xyz").shouldBeNull()
        ReleaseAssets.digestSha256(null).shouldBeNull()
    }

    // --- UpdatePolicy ---

    @Test
    fun `check is due once per interval and never stuck on a backwards clock`() = runTest {
        checkAll(2_000, Arb.long(0L..10_000L), Arb.long(0L..10_000L), Arb.long(1L..5_000L)) { now, last, interval ->
            val oracle = last == 0L || now < last || now - last >= interval
            UpdatePolicy.isCheckDue(now, last, interval) shouldBe oracle
        }
        UpdatePolicy.isCheckDue(nowMs = 1_000, lastCheckMs = 0) shouldBe true
        UpdatePolicy.isCheckDue(nowMs = UpdatePolicy.CHECK_INTERVAL_MS, lastCheckMs = 1) shouldBe false
        UpdatePolicy.isCheckDue(nowMs = UpdatePolicy.CHECK_INTERVAL_MS + 1, lastCheckMs = 1) shouldBe true
    }

    @Test
    fun `snooze applies only to the snoozed version until it expires`() {
        UpdatePolicy.isSnoozed("1.2.0", "1.2.0", snoozedUntilMs = 100, nowMs = 99) shouldBe true
        UpdatePolicy.isSnoozed("1.2.0", "1.2.0", snoozedUntilMs = 100, nowMs = 100) shouldBe false
        UpdatePolicy.isSnoozed("1.3.0", "1.2.0", snoozedUntilMs = 100, nowMs = 0) shouldBe false
    }

    // --- GitHubHosts ---

    @Test
    fun `release host allow-list is exact`() {
        listOf(
            "github.com",
            "api.github.com",
            "GitHub.com",
            "github.com.",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        ).forEach { GitHubHosts.isReleaseHost(it) shouldBe true }
        listOf(
            "evilgithub.com",
            "github.com.attacker.net",
            "githubusercontent.com",
            ".githubusercontent.com",
            "evilgithubusercontent.com",
            "gist.github.com",
            "",
            "api.github.co",
        ).forEach { GitHubHosts.isReleaseHost(it) shouldBe false }
    }

    @Test
    fun `random lists never break the picker`() = runTest {
        checkAll(500, arbVersion, Arb.list(Arb.int(0..3), 0..6)) { v, picks ->
            val abis = picks.map { listOf("a", "b", "c", "d")[it] }
            ReleaseAssets.pickApk(emptyList(), v, abis).shouldBeNull()
        }
    }

    // --- ReleaseNotes ---

    @Test
    fun `release notes become plain change lines`() {
        val notes = """
            ## Loadify v1.0.1

            | File | For |
            |---|---|
            | `Loadify-1.0.1-arm64-v8a.apk` | Almost all phones |

            ## What's Changed
            * feat(ui): redesign app for easy reading by @xditya in https://github.com/o/r/pull/1
            * fix!: keep partial downloads by @dependabot[bot] in https://github.com/o/r/pull/2
            - plain item
            *   
            ## New Contributors
            * @xditya made their first contribution in https://github.com/o/r/pull/1

            **Full Changelog**: https://github.com/o/r/compare/v1.0.0...v1.0.1
        """.trimIndent()
        ReleaseNotes.highlights(notes) shouldBe
            listOf("Redesign app for easy reading", "Keep partial downloads", "Plain item")
        ReleaseNotes.highlights(notes, max = 1) shouldBe listOf("Redesign app for easy reading")
        ReleaseNotes.highlights("") shouldBe emptyList()
    }
}
