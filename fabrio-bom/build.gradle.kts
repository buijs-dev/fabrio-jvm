import com.vanniktech.maven.publish.JavaPlatform

plugins {
    `java-platform`
    id("dev.buijs.conventions.publishing")
}

description = "The versions of every Fabrio JVM module, to import as a platform"

mavenPublishing { configure(JavaPlatform()) }

dependencies {
    constraints {
        api(project(":fabrio-codegen"))
        api(project(":fabrio-foundation"))
    }
}
