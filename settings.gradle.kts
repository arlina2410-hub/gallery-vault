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

rootProject.name = "GalleryVault"

include(
    ":app",
    ":benchmark",
    ":core:model",
    ":core:database",
    ":core:backup",
    ":core:media",
    ":core:designsystem",
    ":feature:gallery",
    ":provider:telegram",
    ":provider:fake",
)
