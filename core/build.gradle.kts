// The record shared by Library (Android) and PC (JVM): model now, the change log, merge and sync from M1 on.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}
kotlin {
    jvm()
    android {
        namespace = "ua.olex.library.core"
        compileSdk = 37
        minSdk = 35
        withHostTest {}
    }
    sourceSets {
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
