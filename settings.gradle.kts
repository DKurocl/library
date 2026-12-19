pluginManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        google()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        google()
    }
}
rootProject.name = "library-pc"
// The shared record (M1) and the Windows app (PC).
include(":core", ":desktop")
// The shared look of every owner app (assets/family-kit), copied in by new_app.py.
if (file("family/build.gradle.kts").isFile) include(":family")
// The same kit on the PC (family/desktop), when the kit has it.
if (file("family/desktop/build.gradle.kts").isFile) {
    include(":family-desktop")
    project(":family-desktop").projectDir = file("family/desktop")
}
file("apps").listFiles()?.filter { it.resolve("build.gradle.kts").isFile }?.sortedBy { it.name }?.forEach {
    include(":apps:" + it.name)
}


if (providers.gradleProperty("measureApp").isPresent) include(":benchmark", ":performance-gallery")
