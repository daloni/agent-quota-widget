plugins { id("aqw.android.library") }

android { namespace = "dev.daloni.aqw.datasource.remote" }

dependencies {
    api(project(":core:snapshot"))
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
