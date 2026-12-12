import java.io.File
import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// 后端地址与发布签名配置在构建期解析，优先级：
//   Gradle 属性 (-P...) > 环境变量 > android/keystore.properties > android/local.properties
//   ourtrips.apiOrigin / OURTRIPS_API_ORIGIN：正式地址，release 构建使用，必须是 HTTPS
//   ourtrips.apiOrigin.debug / OURTRIPS_API_ORIGIN_DEBUG：可选的调试覆盖，debug 构建使用；不填则沿用正式地址
//   ourtrips.signing.* / OURTRIPS_SIGNING_*：可选的 release 签名配置；全部省略时输出未签名包，缺项时直接报错
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
val keystoreProperties = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
val versionProperties = Properties().apply {
    rootProject.file("version.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}

fun deriveVersionCode(versionName: String): Int? {
    val match = Regex("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$").matchEntire(versionName)
        ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].toIntOrNull() ?: return null
    if (minor >= 100 || patch >= 100) return null
    return (major * 10000 + minor * 100 + patch).coerceAtLeast(1)
}

fun configProperty(name: String, envName: String? = null): String = (
    providers.gradleProperty(name).orNull
        ?: envName?.let { providers.environmentVariable(it).orNull }
        ?: keystoreProperties.getProperty(name)
        ?: localProperties.getProperty(name)
    ).orEmpty().trim()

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

data class ReleaseSigningCredentials(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

fun resolveReleaseSigning(): ReleaseSigningCredentials? {
    val storeFilePath = configProperty("ourtrips.signing.storeFile", "OURTRIPS_SIGNING_STORE_FILE")
    val storePassword = configProperty("ourtrips.signing.storePassword", "OURTRIPS_SIGNING_STORE_PASSWORD")
    val keyAlias = configProperty("ourtrips.signing.keyAlias", "OURTRIPS_SIGNING_KEY_ALIAS")
    val keyPassword = configProperty("ourtrips.signing.keyPassword", "OURTRIPS_SIGNING_KEY_PASSWORD")

    val entries = mapOf(
        "ourtrips.signing.storeFile" to storeFilePath,
        "ourtrips.signing.storePassword" to storePassword,
        "ourtrips.signing.keyAlias" to keyAlias,
        "ourtrips.signing.keyPassword" to keyPassword,
    )
    if (entries.values.all { it.isEmpty() }) {
        return null
    }
    val missing = entries.filterValues { it.isEmpty() }.keys
    if (missing.isNotEmpty()) {
        throw GradleException(
            "Incomplete release signing config; missing: ${missing.joinToString(", ")}. " +
                "Set all four ourtrips.signing.* properties (or OURTRIPS_SIGNING_* env vars), " +
                "or omit all of them to build an unsigned release package.",
        )
    }
    val resolvedStoreFile = File(storeFilePath).let { file ->
        if (file.isAbsolute) file else rootProject.file(storeFilePath)
    }
    if (!resolvedStoreFile.isFile) {
        throw GradleException(
            "Release keystore file not found at ${resolvedStoreFile.path} " +
                "(from ourtrips.signing.storeFile=$storeFilePath).",
        )
    }
    return ReleaseSigningCredentials(
        storeFile = resolvedStoreFile,
        storePassword = storePassword,
        keyAlias = keyAlias,
        keyPassword = keyPassword,
    )
}

val releaseApiOrigin = validateApiOrigin(
    origin = configProperty("ourtrips.apiOrigin", "OURTRIPS_API_ORIGIN"),
    name = "ourtrips.apiOrigin",
    requireHttps = true,
)
val debugApiOrigin = validateApiOrigin(
    origin = configProperty("ourtrips.apiOrigin.debug", "OURTRIPS_API_ORIGIN_DEBUG").ifEmpty { releaseApiOrigin },
    name = "ourtrips.apiOrigin.debug",
    requireHttps = false,
)
val appVersionName = configProperty("ourtrips.versionName", "OURTRIPS_VERSION_NAME")
    .ifEmpty { versionProperties.getProperty("VERSION_NAME").orEmpty().trim() }
    .ifEmpty { "1.0" }
val explicitVersionCode = configProperty("ourtrips.versionCode", "OURTRIPS_VERSION_CODE")
val appVersionCode = if (explicitVersionCode.isNotEmpty()) {
    explicitVersionCode.toIntOrNull()?.takeIf { it > 0 }
        ?: throw GradleException("ourtrips.versionCode must be a positive integer.")
} else {
    deriveVersionCode(appVersionName) ?: 1
}
val releaseSigning = resolveReleaseSigning()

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
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLinkHost"] = appLinkHost
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = releaseSigning.storeFile
                storePassword = releaseSigning.storePassword
                keyAlias = releaseSigning.keyAlias
                keyPassword = releaseSigning.keyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "OURTRIPS_API_ORIGIN", "\"$debugApiOrigin\"")
        }
        release {
            buildConfigField("String", "OURTRIPS_API_ORIGIN", "\"$releaseApiOrigin\"")
            if (releaseSigning != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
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
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui.compose)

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
