pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        // Compose Multiplatform depends on AndroidX libraries (collection, lifecycle), published on Google's repository.
        google()
    }
}

rootProject.name = "sepa-ledger"

include(
    ":domain",
    ":application",
    ":infrastructure:persistence",
    ":infrastructure:iso20022",
    ":infrastructure:assistant",
    ":mcp-server",
    ":app",
    ":architecture-tests",
)
