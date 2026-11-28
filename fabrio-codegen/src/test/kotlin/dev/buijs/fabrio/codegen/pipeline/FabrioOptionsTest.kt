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

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.nio.file.Path

/** The options of a generation, read as the build writes them. */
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
            )

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.api("any")).isEqualTo(ApiOptions("com.example.api", "com.example.api.model"))
        assertThat(read.apis).isEmpty()
        assertThat(read.contractPackage).isEqualTo("com.example.contract")
        assertThat(read.columnsPackage).isEqualTo("com.example.columns")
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
        val v1 = read.api("v1")
        assertThat(read.api).isNull()
        assertThat(v1).isEqualTo(ApiOptions("com.example.v1", "com.example.model", "V1", "Dto", "/v1"))
        assertThatThrownBy { read.api("v2") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("No options for the API source 'v2': it needs an apiPackage and a modelPackage")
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
    fun `a name suffix or base path for every source needs no packages for every source`() {
        // given
        val options = mapOf("apiNameSuffix" to "Api", "v1.apiPackage" to "com.example.v1", "v1.modelPackage" to "m")

        // when
        val read = FabrioOptions.of(options, base)

        // then
        assertThat(read.api).isNull()
        assertThat(read.api("v1").apiNameSuffix).isEqualTo("Api")
    }

    @Test
    fun `an unknown option, half of the packages or a source without packages fails`() {
        // given
        val typo = mapOf("apiPackge" to "a", "v1.contractPackage" to "b", ".apiPackage" to "c")
        val half = mapOf("apiPackage" to "com.example.api")
        val incomplete = mapOf("v1.basePath" to "/v1")
        val noModel = mapOf("apiPackage" to "com.example.api", "v1.basePath" to "/v1")

        // expect
        assertThatThrownBy { FabrioOptions.of(typo, base) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unknown generator options: .apiPackage, apiPackge, v1.contractPackage")
        assertThatThrownBy { FabrioOptions.of(half, base) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("apiPackage and modelPackage go together when no source has options of its own")
        assertThatThrownBy { FabrioOptions.of(incomplete, base) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("No apiPackage and modelPackage for the API source 'v1'")
        assertThatThrownBy { FabrioOptions.of(noModel, base) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("No modelPackage for the API source 'v1'")
    }
}
