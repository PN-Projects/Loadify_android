package io.loadify.core.update.internal

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import io.loadify.core.model.AppError
import java.io.File
import java.security.MessageDigest

/**
 * Identity of an APK or the installed app.
 *
 * @property signers SHA-256 of every signing certificate, including rotated-away past ones.
 * @property currentSigners SHA-256 of the certificates the package is signed with now.
 */
internal data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val signers: Set<String>,
    val currentSigners: Set<String>,
)

/** Reads package identity. Fakeable for tests. */
internal interface ApkInspector {
    /** The identity inside [apk], or null if Android can't parse it. */
    fun inspect(apk: File): ApkIdentity?

    /** The running app's identity, or null if it can't be read. */
    fun installed(): ApkIdentity?
}

/**
 * The checks an APK must pass before it reaches the installer. Android enforces the signature
 * itself, but checking first turns "signed differently" into a clear message instead of an
 * opaque installer failure, and refuses wrong packages or versions outright. O(s) in signers.
 *
 * Signer rule: every certificate the installed app is signed with now must appear in the
 * update's signers (current or past), which is exactly what allows key rotation.
 */
internal object ApkVerification {
    fun check(apk: ApkIdentity?, installed: ApkIdentity?, packageName: String, versionCode: Int): AppError? = when {
        apk == null -> AppError.UpdateVerifyFailed(detail = "not a readable APK")

        apk.packageName != packageName -> AppError.UpdateVerifyFailed(detail = "package ${apk.packageName}")

        apk.versionCode != versionCode.toLong() -> AppError.UpdateVerifyFailed(
            detail = "versionCode ${apk.versionCode}",
        )

        installed == null || installed.currentSigners.isEmpty() ->
            AppError.UpdateVerifyFailed(detail = "installed signature unreadable")

        apk.currentSigners.isEmpty() -> AppError.UpdateVerifyFailed(detail = "update is unsigned")

        // Not a bad download: the release is fine, this copy is not an official build. Retrying
        // can't help, so it gets its own, non-retryable error that points to a reinstall.
        !apk.signers.containsAll(installed.currentSigners) ->
            AppError.UpdateKeyMismatch(detail = "signed with a different key than this copy of Loadify")

        else -> null
    }
}

/** [ApkInspector] over [PackageManager]. */
internal class AndroidApkInspector(
    private val packageManager: PackageManager,
    private val packageName: String,
) : ApkInspector {

    override fun inspect(apk: File): ApkIdentity? = runCatching {
        archiveInfo(apk.absolutePath)?.let(::identityOf)
    }.getOrNull()

    override fun installed(): ApkIdentity? = runCatching {
        identityOf(installedInfo())
    }.getOrNull()

    private fun archiveInfo(path: String): PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(signingFlag().toLong()))
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageArchiveInfo(path, signingFlag())
    }

    private fun installedInfo(): PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(signingFlag().toLong()))
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, signingFlag())
    }

    @Suppress("DEPRECATION")
    private fun signingFlag(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        PackageManager.GET_SIGNATURES
    }

    private fun identityOf(info: PackageInfo): ApkIdentity {
        val (all, current) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo
            when {
                signing == null -> emptyList<Signature>() to emptyList()

                signing.hasMultipleSigners() -> signing.apkContentsSigners.toList().let { it to it }

                // History runs from the original certificate to the current one (last).
                else -> signing.signingCertificateHistory.toList()
                    .let { it to listOfNotNull(it.lastOrNull()) }
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures.orEmpty().toList().let { it to it }
        }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return ApkIdentity(info.packageName, versionCode, all.map(::sha256).toSet(), current.map(::sha256).toSet())
    }

    private fun sha256(signature: Signature): String =
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
}
