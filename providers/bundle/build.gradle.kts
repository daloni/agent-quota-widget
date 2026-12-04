plugins { id("aqw.jvm.library") }

dependencies {
    api(project(":core:provider-api"))
    api(project(":providers:claude"))
    api(project(":providers:codex"))
}
