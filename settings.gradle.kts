pluginManagement {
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
        // Google's copy of Maven Central, which itself often refuses files this large to the machines of GitHub. Only the tests
        // get anything from here, and app/build.gradle.kts has the address once more.
        maven("https://maven-central.storage-download.googleapis.com/maven2") {
            content { includeGroupAndSubgroups("org.robolectric") }
        }
        mavenCentral()
    }
}
rootProject.name = "lockfolio"
include(":core", ":app")
