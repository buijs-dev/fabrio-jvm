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
