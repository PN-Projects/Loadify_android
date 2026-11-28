package io.loadify.app

import io.kotest.matchers.shouldBe
import org.junit.Test

class IncomingLinksTest {
    private fun send(text: String?) = IncomingLinks.route(IncomingLinks.ACTION_SEND, "text/plain", text, null, null)

    @Test
    fun `shared text with one link opens Analyzing`() {
        send("Watch this! https://youtu.be/Ab3kQ9?si=xyz.") shouldBe Incoming.Analyze("https://youtu.be/Ab3kQ9?si=xyz")
    }

    @Test
    fun `shared text with several links opens batch review`() {
        (send("https://a.example/1 and https://b.example/2") as Incoming.Batch).urls.size shouldBe 2
    }

    @Test
    fun `shared text without a link says so`() {
        send("just words") shouldBe Incoming.NoLink
        send(null) shouldBe Incoming.NoLink
    }

    @Test
    fun `only http and https views are accepted`() {
        IncomingLinks.route(IncomingLinks.ACTION_VIEW, null, null, "https://vimeo.com/1", null) shouldBe
            Incoming.Analyze("https://vimeo.com/1")
        IncomingLinks.route(IncomingLinks.ACTION_VIEW, null, null, "javascript:alert(1)", null) shouldBe null
        IncomingLinks.route(IncomingLinks.ACTION_VIEW, null, null, "file:///sdcard/x.mp4", null) shouldBe null
        IncomingLinks.route(IncomingLinks.ACTION_SEND, "image/png", "https://x.example", null, null) shouldBe null
    }

    @Test
    fun `failed-job notification wins and needs a positive id`() {
        IncomingLinks.route("android.intent.action.MAIN", null, null, null, 7) shouldBe Incoming.FailedJob(7)
        IncomingLinks.route("android.intent.action.MAIN", null, null, null, 0) shouldBe null
    }
}
