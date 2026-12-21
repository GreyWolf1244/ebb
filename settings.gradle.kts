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
rootProject.name = "Ebb"
include(":app")
// Supply Drop (in-app updates), a copy of Daniel's shared library module (source of truth lives with Wisp)
include(":supplydrop")
