pluginManagement {
    // The fabrio.* convention plugins.
    includeBuild("build-logic")

    // Also resolves what build-logic depends on, such as the kotlin-style plugin from Repsy.
    repositories {
        gradlePluginPortal()
        mavenCentral()
        mavenLocal()
        maven("https://repo.repsy.io/mvn/buijs-dev/maven")
    }
}

// Every module resolves from here; snapshots of dev.buijs artifacts (kotlin-style, Rialto) and
// the dev.buijs build tooling come from Repsy or Maven Local.
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        mavenLocal()
        maven("https://repo.repsy.io/mvn/buijs-dev/maven")
    }
}

rootProject.name = "fabrio-jvm"

// Code generation: the contract IR, the passes and the emitters. The runtime modules come with
// the slice that needs them (see README.md).
include(":fabrio-codegen")

// Alignment for consumers
include(":fabrio-bom")
