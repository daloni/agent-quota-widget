plugins {
    id("aqw.android.library")
    kotlin("plugin.compose")
}

android {
    namespace = "dev.daloni.aqw.widget"
    buildFeatures { compose = true }
}

dependencies {
    api(project(":core:model"))
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.work.runtime.ktx)
    testImplementation(libs.kotlin.test.junit)
}
