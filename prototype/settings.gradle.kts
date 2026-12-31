pluginManagement {
    includeBuild("di")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "prototype"

includeBuild("di")

include(":api", ":data", ":wiring", ":feature", ":profile", ":compose", ":network", ":routes", ":users", ":details", ":posts", ":app")
include(":kmp-data", ":kmp-shared", ":kmp-desktop", ":cmp-details")
