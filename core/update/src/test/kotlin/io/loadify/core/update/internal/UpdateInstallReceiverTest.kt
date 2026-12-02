package io.loadify.core.update.internal

import android.content.Intent
import android.content.pm.PackageInstaller
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Installer status extras map to the statuses the pipeline understands. */
@RunWith(RobolectricTestRunner::class)
class UpdateInstallReceiverTest {
    private fun status(code: Int, extra: Intent.() -> Unit = {}) =
        UpdateInstallReceiver.statusOf(Intent().putExtra(PackageInstaller.EXTRA_STATUS, code).apply(extra))

    @Test
    fun `pending user action carries the confirmation screen`() {
        val confirm = Intent("android.content.pm.action.CONFIRM_INSTALL")
        status(PackageInstaller.STATUS_PENDING_USER_ACTION) { putExtra(Intent.EXTRA_INTENT, confirm) }
            .shouldBeInstanceOf<InstallStatus.NeedsConfirmation>().confirm.action shouldBe confirm.action
    }

    @Test
    fun `pending user action without a screen is a failure`() {
        status(PackageInstaller.STATUS_PENDING_USER_ACTION).shouldBeInstanceOf<InstallStatus.Failure>()
    }

    @Test
    fun `success, abort and failures`() {
        status(PackageInstaller.STATUS_SUCCESS) shouldBe InstallStatus.Success
        status(PackageInstaller.STATUS_FAILURE_ABORTED) shouldBe InstallStatus.Aborted
        status(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
            putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "INSTALL_FAILED_UPDATE_INCOMPATIBLE")
        } shouldBe
            InstallStatus.Failure(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, "INSTALL_FAILED_UPDATE_INCOMPATIBLE")
        UpdateInstallReceiver.statusOf(Intent()).shouldBeInstanceOf<InstallStatus.Failure>()
    }
}
