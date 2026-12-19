import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// PC: the record, the launcher and the tools on Windows 11 (SPEC.md). Packaged as an MSI with jpackage.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose)
    alias(libs.plugins.jetbrains.compose)
}
// The Library screens are the phone's own (apps/library/src/shared), built here on the kit's PC side.
sourceSets {
    main { kotlin.srcDir("../apps/library/src/shared/kotlin") }
    test { kotlin.srcDir("../apps/library/src/sharedTest/kotlin") }
}
dependencies {
    implementation(project(":core"))
    implementation(project(":family-desktop"))
    implementation(compose.desktop.currentOs)
    // The pairing QR code, and the PC's name on the home network so the phone finds it when its address changes.
    implementation(libs.zxing)
    implementation(libs.desktop.jmdns)
    testImplementation(kotlin("test"))
    testImplementation(compose.desktop.uiTestJUnit4)
}
// The same run number as the APK; an MSI version needs three parts, the last at most 65535.
val code = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt().also { require(it in 1..65535) }
compose.desktop {
    application {
        mainClass = "ua.olex.pc.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            // From :desktop:suggestRuntimeModules; without them the packaged app starts with no window. jdk.crypto.ec is
            // loaded as a security provider, so jdeps does not see it: the PC's certificate and TLS use EC keys.
            modules("java.instrument", "java.sql", "jdk.crypto.ec", "jdk.httpserver", "jdk.unsupported")
            packageName = "PC"
            packageVersion = "1.0.$code"
            description = "Library and launcher"
            vendor = "Olex"
            windows {
                // Fixed for ever: Windows uses it to install a new MSI over the old one.
                upgradeUuid = "5f0d7a52-3c1e-4b8e-9a43-2d6c1f7b9e10"
                perUserInstall = true
                menu = true
                shortcut = true
                menuGroup = "PC"
                iconFile.set(project.file("icons/pc.ico"))
            }
        }
    }
}
