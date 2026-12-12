// Google's mirror of Maven Central comes first: the same artifacts, without Maven Central's rate
// limits, which fail CI builds when several start at once. Maven Central stays as the fallback for
// anything the mirror hasn't copied yet.
val mavenCentralMirror = "https://maven-central.storage-download.googleapis.com/maven2/"

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // The same mirror as below (this block runs before the rest of the file, so it can't use the val).
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven(mavenCentralMirror) { name = "MavenCentralMirror" }
        mavenCentral()
    }
}

rootProject.name = "pbm"
include(":app")
