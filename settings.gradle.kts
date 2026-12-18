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
        // Respaldo oficial de Maven Central por si falla el primer repositorio.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Respaldo oficial de Maven Central.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

rootProject.name = "Arete_Social"
include(":app")
include(":core:domain")
include(":core:data")
include(":feature:chat")
include(":feature:juegos")
include(":feature:ahorcado")
include(":feature:miausnake")
