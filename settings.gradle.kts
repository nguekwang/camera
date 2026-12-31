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
rootProject.name = "fons"
include(":app")
// Promus, the media library (formerly nguekwang/promus), built into the same APK.
include(":promus")
project(":promus").projectDir = file("promus/app")
