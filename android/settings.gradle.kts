// Google keeps a copy of Maven Central, asked first: Central itself often tells GitHub's machines "too many requests",
// and then a version couldn't be published (twice on 26 Dec 2026).
pluginManagement {
    // R8 is the step that shrinks the finished app. The one that comes with the Android plugin 9.5.3 (R8 9.5.29) wrote code
    // that phones refuse to run: 1.0.209 closed by itself on everyone. The same code made with 9.6.3 is fine (tried both, Dec 2026).
    // Once the plugin itself brings 9.6.3 or newer, these lines can go.
    buildscript {
        repositories {
            google()
            maven("https://maven-central.storage-download.googleapis.com/maven2")
            mavenCentral()
        }
        dependencies { classpath("com.android.tools:r8:9.6.3") }
    }
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}
rootProject.name = "Porch"
include(":app")
