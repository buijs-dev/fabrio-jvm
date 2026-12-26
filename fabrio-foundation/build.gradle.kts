plugins {
    id("fabrio.library")
}

description =
    "What the code Fabrio generates needs at runtime and that belongs to no framework: the validation of the " +
    "constraints of the contract in the domain classes"

dependencies {
    testImplementation(libs.bundles.test)
    testRuntimeOnly(libs.bundles.test.runtime)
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
