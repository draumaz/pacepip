import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}

// Both applications must use one certificate for the Wear Data Layer.
val signingProperties = Properties().apply {
    val source = rootProject.file("keystore.properties")
    if (source.isFile) source.inputStream().use { load(it) }
}

fun signingValue(property: String, suffix: String): String? =
    signingProperties.getProperty(property) ?: System.getenv("PACEPIP_$suffix")

subprojects {
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<ApplicationExtension> {
            dependenciesInfo {
                includeInApk = false
                includeInBundle = false
            }
            // Without credentials, contributors can still build unsigned releases.
            signingValue("storeFile", "STORE_FILE")?.let { path ->
                val releaseKey = signingConfigs.create("release") {
                    storeFile = rootProject.file(path)
                    storePassword = requireNotNull(signingValue("storePassword", "STORE_PASSWORD"))
                    keyAlias = requireNotNull(signingValue("keyAlias", "KEY_ALIAS"))
                    keyPassword = requireNotNull(signingValue("keyPassword", "KEY_PASSWORD"))
                }
                buildTypes.named("release") { signingConfig = releaseKey }
            }
        }
    }
}
