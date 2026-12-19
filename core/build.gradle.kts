// The record shared by Library on Android and Library for Windows (JVM): model, change log, merge, storage and JSON export.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}
kotlin {
    // javaMain: what the JVM and Android share beyond common Kotlin (java.net, javax.net.ssl, java.security).
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("java") {
                withJvm()
                // The Android KMP library target is not an androidTarget(); pick its compilations by platform.
                withCompilations { it.target.platformType == org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.androidJvm }
            }
        }
    }
    jvm()
    android {
        namespace = "ua.olex.library.core"
        compileSdk = 37
        minSdk = 35
        withHostTest { isIncludeAndroidResources = true }
    }
    sourceSets {
        commonMain.dependencies { implementation(libs.serialization.json) }
        androidMain.dependencies { implementation(libs.sqldelight.android) }
        jvmMain.dependencies { implementation(libs.sqldelight.jdbc) }
        commonTest.dependencies { implementation(kotlin("test")) }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.robolectric)
        }
    }
}
sqldelight {
    databases {
        create("LibraryDb") {
            packageName.set("ua.olex.library.core.db")
            // Every schema version is a migration file, starting with the first, so every install upgrades in place.
            deriveSchemaFromMigrations.set(true)
            verifyMigrations.set(true)
        }
    }
}
