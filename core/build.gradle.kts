// The record shared by Library (Android) and PC (JVM): model, change log, merge, storage and JSON export.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}
kotlin {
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
