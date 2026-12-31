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
package dev.buijs.fabrio.codegen.compile

import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.api.PipelineResult
import dev.buijs.fabrio.codegen.frontend.ContractFrontend
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.ir.SourceIr
import org.assertj.core.api.Assertions.assertThat
import java.net.URLClassLoader

/**
 * Compiles the generated files of a small contract and runs expressions against them.
 *
 * The files compile together with the wire models of the OpenAPI document ([WireModelSource]). A test can therefore
 * check what a mapper does with a value, instead of how the mapper is written.
 */
abstract class CompileFixture : GenerationFixture() {
    /**
     * Returns the outcome of each of [expressions], with the mappers imported.
     *
     * An outcome is the value as text, or the simple name and message of the exception that the expression throws.
     *
     * [authored] are the authored sources beside the generated files. Examples are a converter, or a command that
     * Fabrio does not generate yet.
     */
    protected fun outcomes(
        schemas: String,
        sections: String,
        expressions: List<String>,
        authored: String = "",
    ): List<String> = outcomes(Build(schemas, sections, authored), expressions)

    /** Returns the outcome of each of [expressions], against the code of [build]. */
    protected fun outcomes(
        build: Build,
        expressions: List<String>,
    ): List<String> {
        val ir = ContractFrontend.build(validContract(contract(build)))
        val result = FabrioPipeline(build.options).run(ir)
        assertThat(result.diagnostics).isEmpty()

        val modelPackage = build.options.api.modelPackage!!
        val models =
            ir.sources.values
                .filterIsInstance<SourceIr.Document>()
                .map { WireModelSource(it, build.options.apiFor(it.name)).render() }
        val root = directory.resolve("generated")
        val sources =
            result.files.map { write(root.resolve(it.path), it.content) } +
                models.mapIndexed { index, text -> write(root.resolve("Wire$index.kt"), text) } +
                listOf(
                    write(root.resolve("PatchFieldSupport.kt"), PATCH_FIELD_SUPPORT),
                    write(root.resolve("Authored.kt"), "package q\n\n${build.authored}"),
                    write(root.resolve("Main.kt"), main(expressions, result, "$modelPackage.mapper")),
                )

        val classes = directory.resolve("classes")
        assertThat(KotlinCompiler.compile(sources + KotlinCompiler.stubs(), classes)).isEmpty()
        return URLClassLoader(arrayOf(classes.toUri().toURL()), javaClass.classLoader).use { loader ->
            val outcomes = loader.loadClass("run.MainKt").getMethod("run").invoke(null) as List<*>
            outcomes.map { it.toString() }
        }
    }

    /**
     * Returns the program that evaluates [expressions].
     *
     * The program only imports [mapperPackage] when [result] has files in it.
     */
    private fun main(
        expressions: List<String>,
        result: PipelineResult,
        mapperPackage: String,
    ): String {
        val mapper =
            if (result.files.any { it.path.startsWith(mapperPackage.replace('.', '/')) }) {
                "import $mapperPackage.*\n|"
            } else {
                ""
            }

        return """
            |package run
            |
            |${mapper}import dev.buijs.fabrio.http.wire.Presence
            |
            |private fun outcome(expression: () -> Any?): String =
            |    try {
            |        expression().toString()
            |    } catch (e: Exception) {
            |        e.javaClass.simpleName + ": " + e.message
            |    }
            |
            |fun run(): List<String> =
            |    listOf(
            |${expressions.joinToString("\n") { "        outcome { $it }," }}
            |    )
            |
            """.trimMargin()
    }

    private companion object {
        /** The functions that a later slice generates next to the mappings of commands, as the reference has them. */
        val PATCH_FIELD_SUPPORT =
            """
            package q

            import dev.buijs.fabrio.entity.core.api.PatchField
            import dev.buijs.fabrio.http.wire.Presence

            internal fun <T, R> Presence<T>.toPatchField(mapper: (T) -> R?): PatchField<R> =
                if (isPresent) PatchField.Value(mapper(get())) else PatchField.Unset

            internal fun <T> Presence<T?>?.replaceValue(): T? = this?.orElse(null)

            internal fun <T> T?.replaceValue(): T? = this
            """.trimIndent()
    }
}
