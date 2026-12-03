// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.hilt.android) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.spotless)
}

// KtLint 规则
val ktlintOverrides = mapOf(
    "ktlint_code_style" to "android_studio",
    "ktlint_function_naming_ignore_when_annotated_with" to "Composable",
    "ktlint_standard_no-wildcard-imports" to "enabled",
)

spotless {
    kotlin {
        target("app/src/**/*.kt")
        targetExclude("**/build/**/*.kt")
        ktlint("1.8.0")
            .setEditorConfigPath("$projectDir/.editorconfig")
            .editorConfigOverride(ktlintOverrides)
    }
    kotlinGradle {
        target("*.gradle.kts", "app/*.gradle.kts")
        targetExclude("**/build/**/*.gradle.kts")
        ktlint("1.8.0")
            .setEditorConfigPath("$projectDir/.editorconfig")
            .editorConfigOverride(ktlintOverrides)
    }
}
