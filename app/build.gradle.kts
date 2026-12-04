plugins {
    id("aqw.android.application")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

fun releaseSetting(name: String): String? =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull?.takeIf { it.isNotBlank() }

val releaseVersion = releaseSetting("AQW_VERSION")
val releaseVersionCode = releaseVersion?.let { version ->
    require(version.matches(Regex("(0|[1-9][0-9]*)[.](0|[1-9][0-9]?)[.](0|[1-9][0-9]?)"))) {
        "Use X.Y.Z with minor and patch in 0..99."
    }
    val (major, minor, patch) = version.split('.').map(String::toLong)
    require(major <= 210_000)
    (major * 10_000 + minor * 100 + patch).also { require(it in 1..2_100_000_000) }.toInt()
}
val releaseSigning = listOf("AQW_KEYSTORE_FILE", "AQW_KEYSTORE_PASSWORD", "AQW_KEY_ALIAS", "AQW_KEY_PASSWORD")
    .map(::releaseSetting)

android {
    namespace = "dev.daloni.aqw.app"
    defaultConfig {
        applicationId = "dev.daloni.aqw"
        versionCode = releaseVersionCode ?: 1
        versionName = releaseVersion ?: "0.1.0"
    }
    buildFeatures { compose = true }
    val releaseKey = if (releaseSigning.all { it != null }) signingConfigs.create("release") {
        storeFile = file(checkNotNull(releaseSigning[0]))
        storePassword = releaseSigning[1]
        keyAlias = releaseSigning[2]
        keyPassword = releaseSigning[3]
        storeType = "PKCS12"
    } else null
    buildTypes {
        release {
            signingConfig = releaseKey
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

dependencies {
    implementation(project(":datasource:direct"))
    implementation(project(":datasource:remote"))
    implementation(project(":widget"))
    implementation(project(":providers:bundle"))
    implementation(project(":core:http"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.glance.appwidget)
    implementation(libs.google.code.scanner)
    implementation(libs.work.runtime.ktx)
    implementation(libs.datastore)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.work.testing)
}
