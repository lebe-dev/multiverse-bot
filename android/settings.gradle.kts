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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "multiverse-android"

include(":app")
include(":core:domain")
include(":core:usecase")
include(":core:network")
include(":core:database")
include(":core:datastore")
include(":feature:downloader")
include(":feature:library")
include(":feature:watchers")
include(":feature:settings")
include(":feature:updater")
