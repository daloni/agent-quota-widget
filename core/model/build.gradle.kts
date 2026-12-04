plugins {
    id("aqw.jvm.library")
    kotlin("plugin.serialization")
}

dependencies { api(libs.kotlinx.serialization.json) }
