// The kit on the PC: the shared code in ../src/main, built with Compose Multiplatform, and the PC's own way of doing what
// ../src/android does on the phone. Kept apart from the phone's build so the phone stays on the skill's Compose pins.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose)
    alias(libs.plugins.jetbrains.compose)
}
// Outside the kit's folder tree, which check_family.py compares with the skill's copy.
layout.buildDirectory = file("../build/desktop")
sourceSets {
    main {
        kotlin.srcDir("../src/main/kotlin")
        // The same font files as the phone's, at the root of the class path.
        resources.srcDir("../src/main/res/font")
    }
}
dependencies {
    api(compose.desktop.common)
    api(libs.desktop.material3)
    api(libs.desktop.backhandler)
    // Material You roles from a seed (Windows' accent), as Android builds them from the wallpaper.
    implementation(libs.desktop.color.utilities)
    testImplementation(kotlin("test"))
    testImplementation(compose.desktop.currentOs)
    testImplementation(compose.desktop.uiTestJUnit4)
}
