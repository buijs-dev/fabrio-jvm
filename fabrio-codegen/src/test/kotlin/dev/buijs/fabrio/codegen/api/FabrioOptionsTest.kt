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

package dev.buijs.fabrio.codegen.api

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.nio.file.Path

/** Tests how the options of a generation are read from the form in which the build writes them. */
class FabrioOptionsTest {
    private val base = Path.of("/project")

    @Test
    fun `options for every source apply to each API source`() {
        // given
        val options =
            mapOf(
                "apiPackage" to "com.example.api",
                "modelPackage" to "com.example.api.model",
                "contractPackage" to "com.example.contract",
                "columnsPackage" to "com.example.columns",
                "domainPackage" to "com.example.domain",
            )

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.apiFor("any")).isEqualTo(ApiOptions("com.example.api", "com.example.api.model"))
        assertThat(read.apiOverrides).isEmpty()
        assertThat(read.contractPackage).isEqualTo("com.example.contract")
        assertThat(read.columnsPackage).isEqualTo("com.example.columns")
        assertThat(read.domainPackage).isEqualTo("com.example.domain")
        assertThat(read.sources).isEmpty()
    }

    @Test
    fun `an option of one source falls back to the option for every source`() {
        // given
        val options =
            mapOf(
                "modelPackage" to "com.example.model",
                "modelNameSuffix" to "Dto",
                "v1.apiPackage" to "com.example.v1",
                "v1.apiNameSuffix" to "V1",
                "v1.basePath" to "/v1",
            )

        // when
        val read = FabrioOptions.of(options, base)

        // then
        val v1 = read.apiFor("v1")
        assertThat(read.api).isEqualTo(ApiSettings(modelPackage = "com.example.model", modelNameSuffix = "Dto"))
        assertThat(v1).isEqualTo(ApiOptions("com.example.v1", "com.example.model", "V1", "Dto", "/v1"))
        assertThatThrownBy { read.apiFor("v2") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("No apiPackage for the API source 'v2'")
    }

    @TestFactory
    fun `each option that a source sets replaces only that option`(): List<DynamicTest> {
        val api = ApiSettings("com.example.api", "com.example.model", "Api", "Dto", "/api")
        val merged = ApiOptions("com.example.api", "com.example.model", "Api", "Dto", "/api")
        return listOf(
            Triple("nothing", ApiSettings(), merged),
            Triple("apiPackage", ApiSettings(apiPackage = "v1"), merged.copy(apiPackage = "v1")),
            Triple("modelPackage", ApiSettings(modelPackage = "v1"), merged.copy(modelPackage = "v1")),
            Triple("apiNameSuffix", ApiSettings(apiNameSuffix = "V1"), merged.copy(apiNameSuffix = "V1")),
            Triple("modelNameSuffix", ApiSettings(modelNameSuffix = "V1"), merged.copy(modelNameSuffix = "V1")),
            Triple("basePath", ApiSettings(basePath = "/v1"), merged.copy(basePath = "/v1")),
            Triple(
                "propertyNaming",
                ApiSettings(propertyNaming = PropertyNaming.ORIGINAL),
                merged.copy(propertyNaming = PropertyNaming.ORIGINAL),
            ),
            Triple(
                "nameMappings",
                ApiSettings(nameMappings = mapOf("a" to "b")),
                merged.copy(nameMappings = mapOf("a" to "b")),
            ),
            Triple("an empty suffix", ApiSettings(modelNameSuffix = ""), merged.copy(modelNameSuffix = "")),
        ).map { (name, override, expected) ->
            dynamicTest(name) {
                val options = FabrioOptions(api = api, apiOverrides = mapOf("v1" to override))
                assertThat(options.apiFor("v1")).isEqualTo(expected)
            }
        }
    }

    @TestFactory
    fun `options made without a build fail for missing packages too`(): List<DynamicTest> =
        listOf<Triple<String, () -> FabrioOptions, String>>(
            Triple(
                "half of the packages",
                { FabrioOptions(api = ApiSettings(apiPackage = "com.example.api")) },
                "apiPackage and modelPackage go together when no source has options of its own",
            ),
            Triple(
                "a source without packages",
                { FabrioOptions(apiOverrides = mapOf("v1" to ApiSettings(basePath = "/v1"))) },
                "No apiPackage and modelPackage for the API source 'v1'",
            ),
        ).map { (name, create, message) ->
            dynamicTest(name) {
                assertThatThrownBy { create() }
                    .isInstanceOf(IllegalArgumentException::class.java)
                    .hasMessage(message)
            }
        }

    @Test
    fun `the authored sources are a list relative to the base`() {
        // given
        val options = mapOf("sources" to " src/main/kotlin, ,src/main/resources ")

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.sources).containsExactly(base.resolve("src/main/kotlin"), base.resolve("src/main/resources"))
    }

    @Test
    fun `the type index is relative to the base, and absent when the build sets none`() {
        // given
        val options = mapOf("domainPackage" to "q.domain", "typeIndex" to "build/rialto/contract.jvm.json")

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.typeIndex).isEqualTo(base.resolve("build/rialto/contract.jvm.json"))
        assertThat(FabrioOptions.of(emptyMap(), base).typeIndex).isNull()
    }

    @TestFactory
    fun `the type index needs a domain package`(): List<DynamicTest> =
        listOf<Pair<String, () -> FabrioOptions>>(
            "in the options of a build" to { FabrioOptions.of(mapOf("typeIndex" to "contract.jvm.json"), base) },
            "in options made without a build" to { FabrioOptions(typeIndex = base) },
        ).map { (name, create) ->
            dynamicTest(name) {
                assertThatThrownBy { create() }
                    .isInstanceOf(IllegalArgumentException::class.java)
                    .hasMessage("typeIndex needs a domainPackage, the package of the domain code Fabrio generates")
            }
        }

    @Test
    fun `the names of properties are read for every source and for one`() {
        // given
        val options =
            mapOf(
                "propertyNaming" to "snake_case",
                "nameMappings" to "\$type=kind, a=b=c",
                "v1.apiPackage" to "a",
                "v1.modelPackage" to "m",
                "v1.nameMappings" to "",
            )

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.api.propertyNaming).isEqualTo(PropertyNaming.SNAKE_CASE)
        assertThat(read.api.nameMappings).isEqualTo(mapOf("\$type" to "kind", "a=b" to "c"))
        assertThat(read.apiFor("v1").propertyNaming).isEqualTo(PropertyNaming.SNAKE_CASE)
        assertThat(read.apiFor("v1").nameMappings).isEmpty()
    }

    @Test
    fun `a name suffix or base path for every source needs no packages for every source`() {
        // given
        val options = mapOf("apiNameSuffix" to "Api", "v1.apiPackage" to "com.example.v1", "v1.modelPackage" to "m")

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.api).isEqualTo(ApiSettings(apiNameSuffix = "Api"))
        assertThat(read.apiFor("v1").apiNameSuffix).isEqualTo("Api")
    }

    @TestFactory
    fun `an unknown option, half of the packages or a source without packages fails`(): List<DynamicTest> =
        listOf(
            Triple(
                "unknown options",
                mapOf("apiPackge" to "a", "v1.contractPackage" to "b", ".apiPackage" to "c"),
                "Unknown generator options: .apiPackage, apiPackge, v1.contractPackage",
            ),
            Triple(
                "a naming strategy that does not exist",
                mapOf("v1.propertyNaming" to "camel"),
                "The option v1.propertyNaming has the unknown value 'camel'; choose one of: camelCase, snake_case, original",
            ),
            Triple(
                "a name mapping without a name in the schema",
                mapOf("nameMappings" to "a=b,=c"),
                "The option nameMappings has '=c', which is not of the form <name in the schema>=<name in Kotlin>",
            ),
            Triple(
                "a name mapping without a name in Kotlin",
                mapOf("nameMappings" to "a="),
                "The option nameMappings has 'a=', which is not of the form <name in the schema>=<name in Kotlin>",
            ),
            Triple(
                "a naming strategy that does not exist",
                mapOf("v1.propertyNaming" to "camel"),
                "The option v1.propertyNaming has the unknown value 'camel'; choose one of: camelCase, snake_case, original",
            ),
            Triple(
                "a name mapping without a name in the schema",
                mapOf("nameMappings" to "a=b,=c"),
                "The option nameMappings has '=c', which is not of the form <name in the schema>=<name in Kotlin>",
            ),
            Triple(
                "a name mapping without a name in Kotlin",
                mapOf("nameMappings" to "a="),
                "The option nameMappings has 'a=', which is not of the form <name in the schema>=<name in Kotlin>",
            ),
            Triple(
                "half of the packages",
                mapOf("apiPackage" to "com.example.api"),
                "apiPackage and modelPackage go together when no source has options of its own",
            ),
            Triple(
                "a source without packages",
                mapOf("v1.basePath" to "/v1"),
                "No apiPackage and modelPackage for the API source 'v1'",
            ),
            Triple(
                "a source without the modelPackage that every source lacks",
                mapOf("apiPackage" to "com.example.api", "v1.basePath" to "/v1"),
                "No modelPackage for the API source 'v1'",
            ),
            Triple(
                "a source with only an apiPackage of its own",
                mapOf("v1.apiPackage" to "com.example.api"),
                "No modelPackage for the API source 'v1'",
            ),
        ).map { (name, options, message) ->
            dynamicTest(name) {
                assertThatThrownBy { FabrioOptions.of(options, base) }
                    .isInstanceOf(IllegalArgumentException::class.java)
                    .hasMessage(message)
            }
        }
}
