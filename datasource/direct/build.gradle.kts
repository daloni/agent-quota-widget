plugins {
    id("aqw.android.library")
    kotlin("plugin.serialization")
}

android { namespace = "dev.daloni.aqw.datasource.direct" }

dependencies {
    api(project(":core:provider-api"))
    implementation(libs.tink.android)
    implementation(libs.datastore)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
