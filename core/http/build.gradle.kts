plugins { id("aqw.jvm.library") }

dependencies {
    api(project(":core:provider-api"))
    implementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver3)
}
