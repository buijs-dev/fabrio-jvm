plugins {
    id("dev.buijs.conventions.library")
    // explicitApi, the ABI dump and the check that public classes are in an api package.
    id("fabrio-api")
}

description =
    "The Fabrio code generator: the contract IR built from a Rialto contract, the passes per " +
    "profile and the emitters of the generated files"

dependencies {
    api(local.rialto.core)

    testImplementation(libs.bundles.test)

    // The compile test: the generated code compiles against fabrio-foundation, the APIs it annotates with and
    // stubs of the runtime modules that later slices bring.
    testImplementation(project(":fabrio-foundation"))
    testImplementation(libs.kotlin.compiler)
    testImplementation(local.jakarta.inject)
    testImplementation(local.jakarta.validation)
}

// The reference output of the safety net (src/test/resources/reference) is an input of the tests:
// a change to it reruns them rather than taking them from the build cache. It is under resources,
// so Gradle tracks it already; the report of its coverage is an output.
tasks.test {
    val report = layout.buildDirectory.file("reports/reference/coverage.txt")
    outputs.file(report).withPropertyName("referenceCoverage")
    systemProperty("fabrio.referenceReport", report.get().asFile.absolutePath)
}

// Every line and branch of the generator is tested: one no test reaches is a path whose output nobody has seen compile.
kover {
    reports {
        verify {
            rule {
                minBound(100, kotlinx.kover.gradle.plugin.dsl.CoverageUnit.LINE)
                minBound(100, kotlinx.kover.gradle.plugin.dsl.CoverageUnit.BRANCH)
            }
        }
    }
}
