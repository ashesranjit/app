pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal() // No content blocks
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "app project"
include(":app")
