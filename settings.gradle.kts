pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PhotoBench"

// One module per task (architecture.md §3.2, plans/T00-foundation.md §4.1).
include(":app")
include(":core:model")
include(":core:geometry")
include(":core:meta")
include(":core:join")
include(":contracts")
include(":testing")
include(":ui:common")
include(":testing-ui")
include(":imaging")
include(":feature:editor")
include(":feature:markup")
include(":feature:join")
include(":feature:save")
include(":feature:clean")
include(":feature:gallery")
include(":feature:blur")
