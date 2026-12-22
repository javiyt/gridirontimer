pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "GridironTimer"
include(":app")
// Shared match-history data contract and totals logic (#88): used by the Wear OS watch app and the
// Android phone companion so both sides parse and reconcile identical records.
include(":shared")
// Phone companion app (#88): read-only mirror of the watch match history over the Wear OS data
// layer. Optional — the watch app stays fully standalone.
include(":mobile")
 