import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.loadify.android.application)
    alias(libs.plugins.loadify.android.compose)
    alias(libs.plugins.loadify.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// ---------------------------------------------------------------------------------------------
// Versioning. Inputs: version.properties (major line, required) and -PappVersionName=X.Y.Z, which
// CI computes from the release tags. Nothing is hard-coded here; CI's version guard fails the
// build if a literal versionName/versionCode appears in this file.
// versionCode = major * 10000 + minor * 100 + patch (minor and patch are 0..99).
// ---------------------------------------------------------------------------------------------
val majorLine: Int = rootProject.file("version.properties").let { f ->
    check(f.exists()) { "version.properties is missing (required by the versioning policy)" }
    Properties().apply { f.inputStream().use { load(it) } }
        .getProperty("major")?.trim()?.toIntOrNull()?.takeIf { it >= 1 }
        ?: error("version.properties: 'major' must be a positive integer")
}
val appVersionName: String = (findProperty("appVersionName") as String?)?.trim() ?: "$majorLine.0.0-local"
val appVersionCode: Int = run {
    val m = Regex("""(\d+)\.(\d+)\.(\d+)(-[0-9A-Za-z.]+)?""").matchEntire(appVersionName)
        ?: error("appVersionName must be MAJOR.MINOR.PATCH[-suffix], got '$appVersionName'")
    val (maj, min, pat) = m.destructured.toList().take(3).map { it.toInt() }
    check(maj == majorLine) { "Version $appVersionName does not belong to major line $majorLine (version.properties)" }
    check(min in 0..99 && pat in 0..99) { "minor and patch must be 0..99, got $appVersionName" }
    maj * 10000 + min * 100 + pat
}

/** `-Pabi=arm64-v8a` builds one ABI only (CI release matrix, faster local builds). */
val abiOverride: List<String>? = (findProperty("abi") as String?)
    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
    ?.onEach {
        require(it in listOf("arm64-v8a", "armeabi-v7a", "x86_64")) { "Unknown abi '$it'" }
    }

android {
    namespace = "io.loadify.app"

    defaultConfig {
        applicationId = "io.loadify"
        versionCode = appVersionCode
        versionName = appVersionName
        // In-app updates come only from this repository's GitHub Releases (public, not a secret).
        buildConfigField("String", "RELEASES_REPO", "\"PN-Projects/Loadify_android\"")
        testInstrumentationRunner = "io.loadify.app.HiltTestRunner"
        // `-Ploadify.liveSmoke` runs only live end-to-end tests; normal connected runs skip them.
        val live = providers.gradleProperty("loadify.liveSmoke").isPresent
        testInstrumentationRunnerArguments[if (live) "annotation" else "notAnnotation"] = "io.loadify.app.LiveEndToEnd"
    }

    buildFeatures {
        buildConfig = true
    }

    // Per-ABI APKs: the embedded Python/FFmpeg payloads are ~60 MB per ABI, so a
    // universal APK would ship three copies. 32-bit x86 is not shipped.
    splits {
        abi {
            isEnable = true
            reset()
            // Literal default list so lint can verify ChromeOS (x86_64) support.
            if (abiOverride ==
                null
            ) {
                include("arm64-v8a", "armeabi-v7a", "x86_64")
            } else {
                include(*abiOverride.toTypedArray())
            }
            isUniversalApk = false
        }
    }

    packaging {
        // youtubedl-android executes binaries from nativeLibraryDir: they must be extracted.
        jniLibs.useLegacyPackaging = true
    }

    // SECURITY: release signing material is read ONLY from environment variables, which CI injects
    // from encrypted repository secrets and tools/release/build-release.ps1 sets locally from a
    // DPAPI-encrypted store. No keystore, password or alias is ever committed. Without the
    // variables the release APK is left unsigned.
    signingConfigs {
        val keystore = System.getenv("LOADIFY_RELEASE_KEYSTORE")
        if (!keystore.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("LOADIFY_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("LOADIFY_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("LOADIFY_RELEASE_KEY_PASSWORD")
                // minSdk 26: APK Signature Scheme v2/v3 only (v1/JAR signing is weaker and unneeded).
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinking/obfuscation on; never debuggable.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:model"))
    implementation(project(":core:algo"))
    implementation(project(":feature:get"))
    implementation(project(":feature:queue"))
    implementation(project(":feature:history"))
    implementation(project(":feature:settings"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
    implementation(project(":core:update"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing"))
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.kotest.assertions)
}

// ---------------------------------------------------------------------------------------------
// APK hygiene. Run: ./gradlew :app:verifyApkHygieneDebug
// Fails if planning material leaks into an APK or a permission outside the allowed list appears.
// ---------------------------------------------------------------------------------------------
val allowedPermissions = setOf(
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.WAKE_LOCK",
    // Android 8-9 only (maxSdkVersion 28), for the public Movies/Music folders.
    "android.permission.WRITE_EXTERNAL_STORAGE",
    // In-app updates: hand Loadify's own verified update to Android's installer, which still asks
    // the person to allow it for Loadify and to confirm each install.
    "android.permission.REQUEST_INSTALL_PACKAGES",
    // AndroidX internal, signature-level: only this app can hold it.
    "io.loadify.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
)
listOf("Debug", "Release").forEach { variant ->
    tasks.register("verifyApkHygiene$variant") {
        group = "verification"
        description = "Checks the $variant APKs for leaked planning files and unexpected permissions."
        dependsOn("assemble$variant")
        val apkDir = layout.buildDirectory.dir("outputs/apk/${variant.lowercase()}")
        val manifests = layout.buildDirectory.dir("intermediates/merged_manifests/${variant.lowercase()}")
        // Plain local copies: the action must not capture the build script (configuration cache).
        val allowed = allowedPermissions.toSet()
        val name = variant
        doLast {
            val apks = apkDir.get().asFile.walkTopDown().filter { it.extension == "apk" }.toList()
            check(apks.isNotEmpty()) { "No APK found in ${apkDir.get().asFile}" }
            val banned = Regex("""(^|/)(docs|ui-reference)/|\.md$|(^|/)PRD|CLAUDE""", RegexOption.IGNORE_CASE)
            apks.forEach { apk ->
                ZipFile(apk).use { zip ->
                    // Third-party licence notices under META-INF/ are required and stay.
                    val leaked = zip.entries().asSequence().map { it.name }
                        .filter { !it.startsWith("META-INF/") && banned.containsMatchIn(it) }.toList()
                    check(leaked.isEmpty()) { "Planning material found in ${apk.name}: $leaked" }
                }
                println("OK: ${apk.name} contains no planning material")
            }
            val permission = Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
            val declared = manifests.get().asFile.walkTopDown().filter { it.name == "AndroidManifest.xml" }
                .flatMap { f -> permission.findAll(f.readText()).map { it.groupValues[1] } }
                .toSet()
            check(declared.isNotEmpty()) { "No merged manifest found for $name" }
            val unexpected = declared - allowed
            check(unexpected.isEmpty()) { "Permissions outside the allowed list in $name: $unexpected" }
            println("OK: $name permissions are within the allowed list: ${declared.sorted()}")
        }
    }
}
