plugins {
    id("aqw.jvm.library")
    kotlin("plugin.serialization")
    application
    alias(libs.plugins.shadow)
}

dependencies {
    implementation(project(":providers:bundle"))
    implementation(project(":core:http"))
    implementation(project(":core:snapshot"))
    implementation(libs.clikt)
    implementation(libs.qrcode)
}

application { mainClass = "dev.daloni.aqw.collector.MainKt" }

tasks.shadowJar {
    archiveFileName = "aqw-collector-all.jar"
    filesMatching(listOf("META-INF/services/**", "META-INF/*.kotlin_module")) {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()
}
