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
        // Respaldo oficial de Maven Central para el SDK de Robolectric.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content {
                includeGroupByRegex("org\\.robolectric.*")
            }
        }
    }
}

rootProject.name = "Arete_Social"
include(":app")
 