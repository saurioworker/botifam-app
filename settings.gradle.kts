rootProject.name = "BotiFam"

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

// Módulos según ADR-006.
include(":dominio")
include(":datos")
include(":ui")
include(":androidApp")
