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
package dev.buijs.fabrio.codegen.pipeline

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.compile.GenerationFixture
import dev.buijs.fabrio.codegen.frontend.validContract
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Tests that a mistake in the options of the build is an error of the run (`RIALTO-G014`), and no exception. */
class OptionsCheckTest : GenerationFixture() {
    @Test
    fun `options for a source that the contract does not have are rejected, with the sources it has`() {
        // given
        val settings = ApiSettings("a", "b")
        val options = OPTIONS.copy(apiOverrides = mapOf("shipmnt" to settings, "ordr" to settings))

        // expect
        assertThat(errors(options)).containsExactly(
            "RIALTO-G014 Options for ordr, which the contract has no API source for; its API sources: api",
            "RIALTO-G014 Options for shipmnt, which the contract has no API source for; its API sources: api",
        )
    }

    @Test
    fun `options for a source are rejected when the contract has no API source at all`() {
        // given
        val options = OPTIONS.copy(apiOverrides = mapOf("shipmnt" to ApiSettings("a", "b")))
        val contract =
            write(
                directory.resolve("alone.rialto.yaml"),
                "rialto: \"1.0.0\"\ninfo: {name: a, version: 1.0.0}\ntypes: {}\n",
            )

        // when
        val result = FabrioPipeline(options).run(validContract(contract))

        // then
        assertThat(result.diagnostics.map { it.toString() }).containsExactly(
            "RIALTO-G014 Options for shipmnt, which the contract has no API source for; its API sources: none",
        )
    }

    @Test
    fun `an OpenAPI source without packages is rejected`() {
        // expect
        assertThat(errors(FabrioOptions(domainPackage = "q"))).containsExactly(
            "RIALTO-G014 No apiPackage and modelPackage for the API source 'api'",
        )
    }

    @TestFactory
    fun `a package that is no valid name is rejected`(): List<DynamicTest> =
        listOf(
            Triple("apiPackage", "com..example", OPTIONS.copy(api = ApiSettings("com..example", MODEL))),
            Triple("modelPackage", "/model", OPTIONS.copy(api = ApiSettings("api", "/model"))),
            Triple("api.modelPackage", "m.", OPTIONS.copy(apiOverrides = mapOf("api" to ApiSettings("a", "m.")))),
            Triple("contractPackage", ".c", OPTIONS.copy(contractPackage = ".c")),
            Triple("columnsPackage", "a/b", OPTIONS.copy(columnsPackage = "a/b")),
            Triple("domainPackage", " ", OPTIONS.copy(domainPackage = " ")),
        ).map { (option, name, options) ->
            dynamicTest("$option '$name'") {
                assertThat(errors(options)).containsExactly(
                    "RIALTO-G014 The option $option is no valid package name: '$name'",
                )
            }
        }

    @Test
    fun `a name mapping of a property that no schema has is rejected`() {
        // given
        val names = mapOf("id" to "key", "idd" to "key")

        // expect
        assertThat(errors(OPTIONS.copy(api = OPTIONS.api.copy(nameMappings = names)))).containsExactly(
            "RIALTO-G014 The option nameMappings names 'idd', which is no property of a schema",
        )
        assertThat(
            errors(OPTIONS.copy(apiOverrides = mapOf("api" to ApiSettings(nameMappings = names)))),
        ).containsExactly(
            "RIALTO-G014 The option api.nameMappings names 'idd', which is no property of a schema",
        )
        assertThat(errors(OPTIONS.copy(apiOverrides = mapOf("api" to ApiSettings(basePath = "/v1"))))).isEmpty()
    }

    @Test
    fun `the root package is a valid package`() {
        // expect
        assertThat(errors(OPTIONS.copy(domainPackage = ""))).isEmpty()
    }

    @Test
    fun `a type index that does not exist is rejected`() {
        // given
        val index = directory.resolve("missing.jvm.json")

        // when
        val error = errors(OPTIONS.copy(typeIndex = index)).single()

        // then
        assertThat(error).startsWith("RIALTO-G014 Cannot read the type index $index: ")
    }

    @Test
    fun `a type index without its sections is rejected`() {
        // given
        val index = write(directory.resolve("contract.jvm.json"), "{}")

        // expect
        assertThat(errors(OPTIONS.copy(typeIndex = index))).containsExactly(
            "RIALTO-G014 The type index $index has no object 'types'",
        )
    }

    @Test
    fun `an error in the options has no location, and the errors in the contract are reported too`() {
        // given
        val schemas = """"order-item": {"type": "object"}, "order_item": {"type": "object"}"""
        val options = OPTIONS.copy(apiOverrides = mapOf("shipmnt" to ApiSettings("a", "b")))

        // when
        val result = generate(Build(schemas, TYPES, options = options))

        // then
        val (option, name) = result.diagnostics
        assertThat(result.diagnostics.map { it.id }).containsExactly("RIALTO-G014", "RIALTO-G012")
        assertThat(option.location).isNull()
        assertThat(option.reporter).isEqualTo("options")
        assertThat(name.location?.pointer).isEqualTo("/sources/api")
        assertThat(result.rejected).isTrue()
        assertThat(result.files).isEmpty()
    }

    private fun errors(options: FabrioOptions): List<String> =
        generate(Build(SCHEMAS, TYPES, options = options)).diagnostics.map { it.toString() }

    private companion object {
        const val SCHEMAS = """"Note": {"type": "object", "properties": {"id": {"type": "string"}}}"""

        const val TYPES = "types:\n  Doc: {kind: value, properties: {}}"
    }
}
