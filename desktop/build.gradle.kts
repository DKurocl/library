import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// PC: the record, the launcher and the tools on Windows 11 (SPEC.md). Packaged as an MSI with jpackage.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose)
    alias(libs.plugins.jetbrains.compose)
}
dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(libs.desktop.material3)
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
            // From :desktop:suggestRuntimeModules; without them the packaged app starts with no window.
            modules("java.instrument", "jdk.unsupported")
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
