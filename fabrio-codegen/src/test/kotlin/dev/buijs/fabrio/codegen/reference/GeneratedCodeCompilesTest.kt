/**
 * Copyright (c) 2021 - 2026 Buijs Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 */

package dev.buijs.fabrio.codegen.reference

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.compile.KotlinCompiler
import dev.buijs.fabrio.codegen.frontend.validContract
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.io.path.writeText

/**
 * Tests that the files that the pipeline generates for a case compile with the Kotlin compiler.
 *
 * **Other files.** The files compile together with what they refer to and Fabrio does not generate yet. These are files
 * of the reference, such as the wire models, and the authored code of the example application.
 *
 * **Class path.** It has `fabrio-foundation`, the jakarta APIs, and stubs of the runtime modules of later slices. The
 * stubs in `src/test/resources/compile/stubs` only declare what the generated code calls.
 *
 * **Annotations.** The authored code still uses annotations of the previous generator that rialto-annotations does not
 * have. The test leaves them out, because they change nothing that the generated code calls.
 */
class GeneratedCodeCompilesTest {
    @TempDir
    lateinit var directory: Path

    @TestFactory
    fun `the generated files of a case compile`(): List<DynamicTest> =
        CASES.map { name ->
            DynamicTest.dynamicTest(name) {
                val case = Reference.cases.single { it.name == name }
                val files = FabrioPipeline(case.options).run(validContract(case.contract)).files
                assertThat(files).isNotEmpty()

                val root = directory.resolve(name)
                val generated = files.map { file -> write(root.resolve("generated/${file.path}"), file.content) }
                val sources =
                    generated + needed(case, files.map { it.path }.toSet(), generated, root) + KotlinCompiler.stubs()
                assertThat(KotlinCompiler.compile(sources, root.resolve("classes"))).isEmpty()
            }
        }

    @Test
    fun `every pair of the table of M3_13 compiles in both directions`() {
        // expect
        assertThat(compileContract(CONVERSIONS, "Reading.kt")).isEmpty()
    }

    @Test
    fun `an external converter is called by its null and scope policy, in both directions`() {
        // expect
        assertThat(compileContract(CONVERTERS, "Stamp.kt", "PatchNote.kt", "UpdateNote.kt", "Converters.kt")).isEmpty()
    }

    @Test
    fun `names that are keywords, and texts with quotes, dollars, line breaks and comment marks compile`() {
        // expect
        assertThat(compileContract(NAMES, "Box.kt", "Pin.kt")).isEmpty()
    }

    @Test
    fun `a union whose variant has custom mappings, held by a model, and a variant without properties compile`() {
        // expect
        assertThat(compileContract(UNIONS, "Shape.kt")).isEmpty()
    }

    @Test
    fun `maps with each kind of key, values that convert, may be null or are models, compile in both directions`() {
        // expect
        assertThat(compileContract(MAPS, "Tally.kt")).isEmpty()
    }

    @Test
    fun `members of the elements of a list and a set, and of the values of a map, compile in both directions`() {
        // expect
        assertThat(compileContract(MEMBERS, "Shelf.kt")).isEmpty()
    }

    @Test
    fun `an OpenAPI 3_0 nullable reference, an allOf of one schema with nullable, maps as nullable and compiles`() {
        // expect
        assertThat(compileContract(NULLABLE_REF, "Holder.kt")).isEmpty()
    }

    @Test
    fun `the keys of unique value objects with a decimal or bytes compile`() {
        // expect
        assertThat(compileContract(UNIQUE)).isEmpty()
    }

    /**
     * Returns the errors of compiling what the pipeline generates for the contract [resource], which has no reference.
     *
     * The [authored] files compile with it, such as the wire models that Fabrio does not generate yet.
     */
    private fun compileContract(
        resource: String,
        vararg authored: String,
    ): List<String> {
        val contract = Path.of(requireNotNull(javaClass.getResource(resource)).toURI())
        val options =
            FabrioOptions(api = ApiSettings("com.example.api", "com.example.api.model"), domainPackage = "q")
        val result = FabrioPipeline(options).run(validContract(contract))
        assertThat(result.diagnostics).isEmpty()

        val root = directory.resolve(contract.fileName.toString())
        val generated = result.files.map { file -> write(root.resolve("generated/${file.path}"), file.content) }
        val sources = generated + authored.map(contract::resolveSibling) + KotlinCompiler.stubs()
        return KotlinCompiler.compile(sources, root.resolve("classes"))
    }

    /** Returns the files of the reference and the authored code that [generated] needs, directly or through others. */
    private fun needed(
        case: Reference.Case,
        paths: Set<String>,
        generated: List<Path>,
        root: Path,
    ): List<Path> {
        val authored =
            case.contract.parent.parent.parent
                .resolve("src/main/kotlin")
        val candidates =
            case.expected.filterKeys { it !in paths }.values +
                if (authored.exists()) authored.walk().filter { it.extension == "kt" }.toList() else emptyList()
        val index = Declarations(generated + candidates)

        val needed = linkedSetOf<Path>()
        val open = ArrayDeque(generated)
        while (open.isNotEmpty()) {
            index.references(open.removeFirst()).filter { it !in generated && needed.add(it) }.forEach(open::add)
        }

        return needed.map { file ->
            val text = if (file.startsWith(authored)) withoutRialtoAnnotations(file.readText()) else file.readText()
            write(root.resolve("needed/${needed.indexOf(file)}/${file.fileName}"), text)
        }
    }

    /** Finds the file of each declared class, to follow the references of a file. */
    private class Declarations(
        files: List<Path>,
    ) {
        private val packages =
            files.associateWith {
                PACKAGE
                    .find(it.readText())
                    ?.groupValues
                    ?.get(1)
                    .orEmpty()
            }

        private val classes =
            files
                .flatMap { file ->
                    DECLARATION.findAll(file.readText()).map { declaration ->
                        val name = declaration.groupValues[1].ifEmpty { declaration.groupValues[2] }
                        "${packages.getValue(file)}.$name" to file
                    }
                }.reversed()
                .toMap()

        /**
         * Returns the files of the classes and functions that [file] names.
         *
         * A name can be qualified, imported, or the simple name of something in the same package.
         */
        fun references(file: Path): List<Path> {
            val text = file.readText()
            val qualified = QUALIFIED.findAll(text).map { it.value }
            val imported = IMPORT.findAll(text).map { it.groupValues[1] }
            val local = SIMPLE.findAll(text).map { "${packages[file]}.${it.value}" }
            return (qualified + imported + local).mapNotNull(classes::get).distinct().toList()
        }
    }

    private companion object {
        /** The cases whose generated files are compiled. */
        val CASES = listOf("contract-domain", "example-shipment", "example-shipment-rabbitmq")

        /**
         * A contract without a reference that maps every pair of the table of M3.13.
         *
         * Fabrio generates everything that this contract needs.
         */
        const val CONVERSIONS = "/compile/conversions/conversions.rialto.yaml"

        /** A contract with its converters, which has an external converter for each null and scope policy (M3.9). */
        const val CONVERTERS = "/compile/converters/converters.rialto.yaml"

        /** A contract with names that Kotlin only takes between backticks, and with texts that need escapes. */
        const val NAMES = "/compile/names/names.rialto.yaml"
        const val UNIONS = "/compile/unions/unions.rialto.yaml"
        const val MAPS = "/compile/maps/maps.rialto.yaml"
        const val MEMBERS = "/compile/members/members.rialto.yaml"
        const val UNIQUE = "/compile/unique/unique.rialto.yaml"
        const val NULLABLE_REF = "/compile/nullable-ref/nullable-ref.rialto.yaml"

        val PACKAGE = Regex("^package (\\S+)", RegexOption.MULTILINE)
        val IMPORT = Regex("^import (\\S+)", RegexOption.MULTILINE)
        val QUALIFIED = Regex("\\b(?:[a-z][a-z0-9_]*\\.)+[A-Z]\\w*")
        val SIMPLE = Regex("\\b[A-Za-z]\\w*")

        /** Matches a class, interface, object, type alias or function that is declared at the top level of a file. */
        val DECLARATION =
            Regex(
                "^(?:@\\S+\\s+)*(?:(?:internal|public|private) )?" +
                    "(?:(?:data|sealed|enum|value|abstract|open|annotation|inline) )*" +
                    "(?:(?:class|interface|object|typealias) (\\w+)|fun (?:<[^>]*> )?(?:[\\w.<>?, ]+\\.)?(\\w+)\\()",
                RegexOption.MULTILINE,
            )

        /** Matches the import of an annotation of the previous generator, from `dev.buijs.rialto.annotations`. */
        val RIALTO_IMPORT = Regex("^import dev\\.buijs\\.rialto\\.annotations\\.\\S+\\n", RegexOption.MULTILINE)
        val ANNOTATION = Regex("@(?!Jvm|file:)[A-Z]\\w*(?:\\((?:[^()\"]|\"[^\"]*\"|\\([^()]*\\))*\\))?\\s*")

        fun withoutRialtoAnnotations(text: String): String =
            if (RIALTO_IMPORT.containsMatchIn(text)) text.replace(RIALTO_IMPORT, "").replace(ANNOTATION, "") else text

        fun write(
            file: Path,
            text: String,
        ): Path {
            file.parent.createDirectories()
            file.writeText(text)
            return file
        }
    }
}
