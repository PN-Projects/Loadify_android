import com.android.build.api.dsl.ApplicationExtension
import io.loadify.buildlogic.LoadifySdk
import io.loadify.buildlogic.configureAndroidCommon
import io.loadify.buildlogic.configureQuality
import io.loadify.buildlogic.enforceModuleGraph
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** `:app` module: Android application with shared SDK, lint, Kotlin and quality settings. */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")
            extensions.configure<ApplicationExtension> {
                configureAndroidCommon(this)
                defaultConfig.targetSdk = LoadifySdk.TARGET
            }
            configureQuality()
            enforceModuleGraph()
        }
    }
}
