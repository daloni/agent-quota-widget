plugins {
    id("aqw.jvm.library")
    id("java-test-fixtures")
}

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)
}
