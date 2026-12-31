pluginManagement {
    includeBuild("build-logic")
    repositories {
        mavenLocal()
        maven("https://repo.repsy.io/mvn/buijs-dev/maven")
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("dev.buijs.conventions.settings") version "1.1.0"
}

include(":fabrio-codegen")
include(":fabrio-foundation")
include(":fabrio-bom")

// Gradle looks for a newer snapshot once a day by default. CI restores the dependency cache of an earlier build, so it
// kept testing against an old rialto-core after a new one was published. Now every build looks for the newest snapshot.
gradle.lifecycle.beforeProject {
    configurations.configureEach {
        resolutionStrategy.cacheChangingModulesFor(0, "seconds")
    }
}
