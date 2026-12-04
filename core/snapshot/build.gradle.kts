plugins {
    id("aqw.jvm.library")
    kotlin("plugin.serialization")
}

dependencies {
    api(project(":core:model"))
    api(project(":core:provider-api"))
    testImplementation(project(":core:http"))
    testImplementation(libs.okhttp.mockwebserver3)
    testImplementation("com.networknt:json-schema-validator:1.5.9")
}

tasks.processTestResources {
    from(rootProject.file("docs/snapshot.schema.json"))
}
