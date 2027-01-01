plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.hilt.android) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

// CI and TESTING.md run `testDebugUnitTest`; give the pure Kotlin modules that
// task too so their tests are not silently skipped.
subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        tasks.register("testDebugUnitTest") {
            group = "verification"
            dependsOn("test")
        }
    }
}

apply(from = "gradle/architecture.gradle.kts")
