import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// 后端地址在构建期固定，通过 android/local.properties 或 Gradle 属性提供
//   ourtrips.apiOrigin：正式地址，release 构建使用，必须是 HTTPS
//   ourtrips.apiOrigin.debug：可选的调试覆盖，debug 构建使用；不填则沿用正式地址
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}

fun apiOriginProperty(name: String): String =
    (providers.gradleProperty(name).orNull ?: localProperties.getProperty(name)).orEmpty().trim()

fun validateApiOrigin(origin: String, name: String, requireHttps: Boolean): String {
    if (origin.isEmpty()) {
        throw GradleException("Set $name in android/local.properties.")
    }
    // 只接受 origin：不允许携带凭据、路径、查询串或片段。
    val pattern = Regex("^https?://(\\[[0-9a-fA-F:]+]|[a-zA-Z0-9.-]+)(:([0-9]{1,5}))?/?$")
    val match = pattern.matchEntire(origin)
        ?: throw GradleException("$name must be an http(s) origin without credentials, path, query or fragment.")
    val port = match.groupValues[3].toIntOrNull()
    if (port != null && port !in 1..65535) {
        throw GradleException("$name port must be between 1 and 65535.")
    }
    if (requireHttps && !origin.startsWith("https://")) {
        throw GradleException("$name must use HTTPS because release builds use it.")
    }
    return origin
}

val releaseApiOrigin = validateApiOrigin(
    origin = apiOriginProperty("ourtrips.apiOrigin"),
    name = "ourtrips.apiOrigin",
    requireHttps = true,
)
val debugApiOrigin = validateApiOrigin(
    origin = apiOriginProperty("ourtrips.apiOrigin.debug").ifEmpty { releaseApiOrigin },
    name = "ourtrips.apiOrigin.debug",
    requireHttps = false,
)

// 网页深链的 App Links host。
val appLinkHost = URI(releaseApiOrigin).host

android {
    namespace = "cn.yokumi.ourtrips"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "cn.yokumi.ourtrips"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLinkHost"] = appLinkHost
    }

    buildTypes {
        debug {
            buildConfigField("String", "OURTRIPS_API_ORIGIN", "\"$debugApiOrigin\"")
        }
        release {
            buildConfigField("String", "OURTRIPS_API_ORIGIN", "\"$releaseApiOrigin\"")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.collection)
    implementation(libs.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.android)
    implementation(libs.ktor.client.logging)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidsvg)
    implementation(libs.mapbox.maps)
    implementation(libs.mapbox.maps.compose)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    ksp(libs.hilt.compiler)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.ktor.client.mock)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
