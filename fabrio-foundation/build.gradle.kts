plugins {
    id("dev.buijs.conventions.library")
    // explicitApi, the ABI dump and the check that public classes are in an api package.
    id("fabrio-api")
}

description =
    "What the code Fabrio generates needs at runtime and that belongs to no framework: the validation of the " +
    "constraints of the contract in the domain classes"

dependencies {
    testImplementation(libs.bundles.test)
}

// Generated code calls every line of it, so every line and branch is tested.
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
