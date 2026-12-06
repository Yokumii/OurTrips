import java.util.Properties

pluginManagement {
    val useAliyunMirrors = System.getenv("CI") != "true"
    repositories {
        if (useAliyunMirrors) {
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/public")
        }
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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

val localProperties = Properties().apply {
    file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
val mapboxDownloadsToken: String = (
    providers.gradleProperty("MAPBOX_DOWNLOADS_TOKEN").orNull
        ?: providers.environmentVariable("MAPBOX_DOWNLOADS_TOKEN").orNull
        ?: localProperties.getProperty("MAPBOX_DOWNLOADS_TOKEN")
    ).orEmpty().trim()

dependencyResolutionManagement {
    val useAliyunMirrors = System.getenv("CI") != "true"
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (useAliyunMirrors) {
            maven("https://maven.aliyun.com/repository/public")
        }
        google()
        mavenCentral()
        maven {
            url = uri("https://api.mapbox.com/downloads/v2/releases/maven")
            credentials {
                username = "mapbox"
                password = mapboxDownloadsToken
            }
            authentication {
                create<BasicAuthentication>("basic")
            }
        }
    }
}

rootProject.name = "OurTrips"
include(":app")
