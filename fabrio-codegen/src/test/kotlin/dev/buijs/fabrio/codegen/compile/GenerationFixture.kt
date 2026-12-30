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

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.api.PipelineResult
import dev.buijs.fabrio.codegen.frontend.validContract
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Generates a small contract as a build does.
 *
 * The build is contract-first into the package `q`, unless its options say otherwise.
 */
abstract class GenerationFixture {
    @TempDir
    lateinit var directory: Path

    /** Runs the pipeline on the contract of [build]. */
    protected fun generate(build: Build): PipelineResult =
        FabrioPipeline(build.options).run(validContract(contract(build)))

    /** Returns the errors of a contract that Fabrio rejects, in the form `<id> <message> <pointer>`. */
    protected fun rejections(
        schemas: String,
        sections: String,
        options: FabrioOptions = OPTIONS,
    ): List<String> =
        generate(Build(schemas, sections, options = options))
            .diagnostics
            .map { "${it.id} ${it.message} ${it.location?.pointer}" }

    /** Writes the contract of [build] with its OpenAPI document, and returns the file of the contract. */
    protected fun contract(build: Build): Path {
        write(
            directory.resolve("api.json"),
            """{"openapi": "3.1.0", "info": {"title": "test", "version": "1.0.0"}, "paths": {},
              "components": {"schemas": {${build.schemas}}}}""",
        )
        return write(
            directory.resolve("test.rialto.yaml"),
            "rialto: \"1.0.0\"\ninfo: {name: test, version: 1.0.0}\n" +
                "sources:\n  api: {kind: openapi, path: api.json, version: 1.0.0, status: current}\n" +
                build.sections.trimIndent() + "\n",
        )
    }

    /**
     * A contract for a test, with the [options] that it is generated with.
     *
     * The contract has [sections] after its `sources`, and its OpenAPI document has [schemas]. The [authored] sources
     * stand beside the generated files.
     */
    protected class Build(
        val schemas: String,
        val sections: String,
        val authored: String = "",
        val options: FabrioOptions = OPTIONS,
    )

    protected companion object {
        const val MODEL = "api.model"

        val OPTIONS = FabrioOptions(api = ApiSettings("api", MODEL), domainPackage = "q")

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
