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

rootProject.name = "HeadScroll"

// Logique de détection en Kotlin pur : build indépendant, testable sans SDK Android
// (cd core && ./gradlew test, ou ./gradlew :core:test depuis ici via le build inclus).
includeBuild("core")
include(":app")
