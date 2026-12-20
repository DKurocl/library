import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Omni, the Windows 11 multitool; the library and game launcher are its first part (SPEC.md). Packaged as an MSI with jpackage.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.serialization)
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
    // The games found on this PC, their tools' state and the upscaler versions list are kept as JSON.
    implementation(libs.serialization.json)
    testImplementation(kotlin("test"))
    testImplementation(compose.desktop.uiTestJUnit4)
}
// The same run number as the APK; an MSI version needs three parts, the last at most 65535.
// A build installed by hand on the owner's PC sets OMNI_BUILD one higher each time, so Windows installs it over the last.
val code = (System.getenv("OMNI_BUILD") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt().also { require(it in 1..65535) }
compose.desktop {
    application {
        mainClass = "ua.olex.library.windows.MainKt"
        // Windows 11 x64 on current hardware only: generational ZGC keeps pauses out of frames, the class archive made on
        // first start (beside the app, which a per-user install may write) cuts later starts, and Skia draws with Direct3D 12.
        // In the tray it should cost little: ZGC aims for a small heap and gives unused memory back after 30 s.
        jvmArgs("-XX:+UseZGC", "-XX:+ZGenerational", "-XX:SoftMaxHeapSize=256m", "-XX:ZUncommitDelay=30", "-XX:+AutoCreateSharedArchive", "-XX:SharedArchiveFile=\$APPDIR/library.jsa",
            "-Dskiko.renderApi=DIRECT3D")
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            // From :desktop:suggestRuntimeModules; without them the packaged app starts with no window. jdk.crypto.ec is
            // loaded as a security provider, so jdeps does not see it: the PC's certificate and TLS use EC keys.
            modules("java.instrument", "java.sql", "jdk.crypto.ec", "jdk.httpserver", "jdk.unsupported")
            packageName = "Omni"
            packageVersion = "1.0.$code"
            description = "Omni: your games, your library and this PC"
            vendor = "Olex"
            windows {
                // Fixed for ever: Windows uses it to install a new MSI over the old one (also over the builds named Library).
                upgradeUuid = "a18956e5-8869-4dce-a71c-9fe61627afb3"
                perUserInstall = true
                menu = true
                shortcut = true
                menuGroup = "Omni"
                iconFile.set(project.file("icons/omni.ico"))
            }
        }
    }
}
