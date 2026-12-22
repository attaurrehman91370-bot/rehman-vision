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
        // Use regional Maven Central mirrors first to reduce transient Central 429 failures.
        maven {
            name = "GoogleMavenCentralAsiaMirror"
            url = uri("https://maven-central-asia.storage-download.googleapis.com/maven2/")
        }
        maven {
            name = "GoogleMavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
}

rootProject.name = "Vision Craft Studio"
include(":app")
