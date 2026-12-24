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
package dev.buijs.fabrio.codegen.domain

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.PipelineResult
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.pipeline.Pipeline
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** Tests that a union of value objects needs a Kotlin type, for which the build needs the option `domainPackage`. */
class UnionTypeCheckTest {
    @TempDir
    lateinit var directory: Path

    private val api = ApiSettings("com.example.api", "com.example.api.model")

    @Test
    fun `a union of value objects without a domain package is rejected`() {
        // when
        val result = run(FabrioOptions(api = api))

        // then
        assertThat(result.rejected).isTrue()
        assertThat(result.diagnostics.map { "${it.severity} ${it.id} ${it.message} ${it.location?.pointer}" })
            .containsExactly("ERROR RIALTO-G006 Union Payment has no authored Kotlin type /types/Payment")
        assertThat(result.diagnostics.single().reporter).isEqualTo("domain.union-type")
    }

    @Test
    fun `a union of value objects has its Kotlin type in the domain package`() {
        // when
        val result = run(FabrioOptions(api = api, domainPackage = "com.example.domain"))

        // then
        assertThat(result.diagnostics).isEmpty()
    }

    @Test
    fun `a union of entities needs no authored type`() {
        // when
        val result = run(FabrioOptions(api = api), entities = true)

        // then
        assertThat(result.diagnostics).isEmpty()
    }

    private fun run(
        options: FabrioOptions,
        entities: Boolean = false,
    ): PipelineResult {
        val kind = if (entities) "kind: entity, identity: [id]" else "kind: value"
        val id = if (entities) "id: {type: uuid}, " else ""

        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(
            """
            |rialto: "1.0.0"
            |info: {name: test, version: 1.0.0}
            |types:
            |  Card: {$kind, properties: {${id}method: {type: string}}}
            |  Invoice: {$kind, properties: {${id}method: {type: string}}}
            |  Payment:
            |    kind: union
            |    discriminator: method
            |    variants: {card: Card, invoice: Invoice}
            |
            """.trimMargin(),
        )
        return Pipeline(checks = listOf(UnionTypeCheck(options))).run(validContract(contract))
    }
}
