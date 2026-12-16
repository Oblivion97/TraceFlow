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

rootProject.name = "TraceFlow"
include(":app")
include(":core:domain")
include(":core:engine")
include(":core:data")
include(":core:ui")
include(":core:testing")
include(":feature:canvas")
include(":feature:gallery")
include(":feature:settings")
