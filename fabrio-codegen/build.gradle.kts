plugins {
    id("fabrio.library")
}

description =
    "The Fabrio code generator: the contract IR built from a Rialto contract, the passes per " +
    "profile and the emitters of the generated files"

dependencies {
    api(libs.rialto.core)

    testImplementation(libs.bundles.test)
    testRuntimeOnly(libs.bundles.test.runtime)
}

// The reference output of the safety net (src/test/resources/reference) is an input of the tests:
// a change to it reruns them rather than taking them from the build cache. It is under resources,
// so Gradle tracks it already; the report of its coverage is an output.
tasks.test {
    val report = layout.buildDirectory.file("reports/reference/coverage.txt")
    outputs.file(report).withPropertyName("referenceCoverage")
    systemProperty("fabrio.referenceReport", report.get().asFile.absolutePath)
}
