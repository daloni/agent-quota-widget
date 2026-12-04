pluginManagement {
    includeBuild("build-logic")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "agent-quota-widget"
include(
    ":core:model", ":core:provider-api", ":core:http", ":core:snapshot",
    ":providers:claude", ":providers:codex", ":providers:bundle",
    ":datasource:direct", ":datasource:remote",
    ":widget", ":app", ":collector",
)
