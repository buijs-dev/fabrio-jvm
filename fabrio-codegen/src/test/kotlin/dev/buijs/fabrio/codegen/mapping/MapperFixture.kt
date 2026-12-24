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
package dev.buijs.fabrio.codegen.mapping

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.PipelineResult
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.pipeline.Pipeline
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** Generates the mappers of a small contract, in a contract-first build into the package `q`. */
abstract class MapperFixture {
    @TempDir
    lateinit var directory: Path

    /** Returns the generated files by name, for a contract with [types] and [mappings] and the OpenAPI [schemas]. */
    protected fun mappers(
        schemas: String,
        types: String,
        mappings: String,
    ): Map<String, String> {
        val result = run(schemas, types, mappings)
        assertThat(result.diagnostics).isEmpty()
        return result.files.associate { it.path.substringAfterLast('/') to it.content }
    }

    protected fun run(
        schemas: String,
        types: String,
        mappings: String,
    ): PipelineResult {
        directory.resolve("api.json").writeText(
            """{"openapi": "3.1.0", "info": {"title": "test", "version": "1.0.0"}, "paths": {},
              "components": {"schemas": {$schemas}}}""",
        )
        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(
            "rialto: \"1.0.0\"\ninfo: {name: test, version: 1.0.0}\n" +
                "sources:\n  api: {kind: openapi, path: api.json, version: 1.0.0, status: current}\n" +
                "types:\n$types\nmappings:\n$mappings\n",
        )
        val options = FabrioOptions(api = ApiSettings("com.example.api", MODEL), domainPackage = "q")
        val pipeline = Pipeline(passes = listOf(MapperPass(options)), emitters = listOf(MapperEmitter, MappingsEmitter))
        return pipeline.run(validContract(contract))
    }

    protected companion object {
        const val MODEL = "com.example.api.model"
        const val CONVERTERS = "dev.buijs.fabrio.mapping.Converters"
        const val REQUIRE_MAPPED = "dev.buijs.fabrio.mapping.requireMapped"
        const val PATCH_FIELD = "dev.buijs.fabrio.entity.core.api.PatchField"
        const val REQUIRE_DISTINCT = "dev.buijs.fabrio.mapping.requireDistinct"
        const val REQUIRE_DISTINCT_KEYS = "dev.buijs.fabrio.mapping.requireDistinctKeys"

        /** The variants of [SHAPE] on the wire, where `Dot` only has its discriminator and `Box` also has a size. */
        const val DOT_BOX = """
              "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
              "Box": {"type": "object", "required": ["kind", "size"], "properties": {"kind": {"type": "string"},
                "size": {"type": "integer", "format": "int32"}}}"""

        /** A union of a value without properties and a value with a size. */
        const val SHAPE =
            "  Dot: {kind: value, properties: {}}\n  Box: {kind: value, properties: {size: {type: int32}}}\n" +
                "  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}"
    }
}
