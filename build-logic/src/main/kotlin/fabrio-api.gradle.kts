import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

// The public API of a module, kept as small as it is now. It does the same as `rialto-api` of rialto-jvm:
//
// - explicit API mode: every public declaration says so, and nothing becomes public by default;
// - the ABI dump in api/<module>.api: `check` fails when the public API changes and the dump does not
//   (`./gradlew updateKotlinAbi` writes it again, for a change that is meant);
// - checkApiPackages: every public class of the dump is in an `api` package, such as dev.buijs.fabrio.codegen.api.
//
// Apply it after the Kotlin plugin.
configure<KotlinJvmProjectExtension> {
    explicitApi()
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()
}

val checkApiPackages = tasks.register("checkApiPackages") {
    group = "verification"
    description = "Checks that every public class of the ABI dump is in an api package."
    // Local to the task: the configuration cache cannot store a reference to the script.
    val dump = layout.projectDirectory.file("api/${project.name}.api")
    inputs.file(dump).withPropertyName("dump")
    doLast {
        // A type in the dump: `public final class dev/buijs/fabrio/…/Name {`, its members indented below it.
        val declaration = Regex("""^(?:public|protected)\b[^/]*\b(?:class|interface) ((?:[\w$]+/)+[\w$]+)""")
        val misplaced =
            dump.asFile
                .readLines()
                .mapNotNull { declaration.find(it)?.groupValues?.get(1) }
                .filterNot { "/api/" in it }
        check(misplaced.isEmpty()) {
            "Public outside an api package (move it under api, or make it internal): ${misplaced.joinToString()}"
        }
    }
}

tasks.named("check") { dependsOn(checkApiPackages) }
