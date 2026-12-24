// Code coverage with Kover on the JaCoCo engine: `check` writes build/reports/kover/report.xml
// (JaCoCo XML) and build/reports/kover/html. The root applies it too, with
// `dependencies { kover(project(":module")) }`, for one report over all modules.
plugins {
    base
    id("org.jetbrains.kotlinx.kover")
}

val jacoco =
    extensions
        .getByType<VersionCatalogsExtension>()
        .named("libs")
        .findVersion("jacoco")
        .get()
        .requiredVersion

// IntelliJ sets this property on every Gradle build that it starts. A terminal and CI do not have it.
val startedByIntelliJ =
    providers
        .systemProperty("idea.active")
        .map(String::toBoolean)
        .getOrElse(false)

kover {
    useJacoco(jacoco)

    // "Run with Coverage" in IntelliJ adds a coverage agent of its own, and a JVM with two JaCoCo agents crashes.
    // As a result, `koverVerify` has no measurements in a build that IntelliJ starts. Run `check` in a terminal instead.
    if (startedByIntelliJ) {
        currentProject { instrumentation { disabledForTestTasks.add("test") } }
    }

    reports {
        filters { excludes { annotatedBy("*Generated*") } }

        total {
            xml { onCheck = true }

            html { onCheck = true }
        }
    }
}
