plugins {
    id("aqw.jvm.library")
    kotlin("plugin.serialization")
}

dependencies {
    api(project(":core:provider-api"))
    testImplementation(testFixtures(project(":core:provider-api")))
}
