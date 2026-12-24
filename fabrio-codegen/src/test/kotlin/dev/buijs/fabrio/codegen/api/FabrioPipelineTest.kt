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

import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.reference.Reference
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Tests which features Fabrio puts together, on the backend test contract of rialto-spec. */
class FabrioPipelineTest {
    private val contract = Reference.root.resolve("inputs/contracts/valid/backend.yaml")

    private val options = FabrioOptions(api = ApiSettings("com.example.api", "com.example.api.model"))

    @Test
    fun `Fabrio runs the checks, passes and emitters of the profiles so far`() {
        // given
        val fabrio = FabrioPipeline(options)

        // when
        val result = fabrio.run(validContract(contract))

        // then
        assertThat(
            fabrio.pipeline.checks.map { it.name },
        ).containsExactly(
            "options",
            "domain.union-type",
            "domain.support",
            "mapping.capabilities",
            "mapping.names",
            "mapping.support",
        )
        assertThat(fabrio.pipeline.passes.map { it.name })
            .containsExactly("domain.types", "mapping.property-constants", "mapping.mappers")
        assertThat(fabrio.pipeline.emitters.map { it.name })
            .containsExactly("domain.types", "mapping.property-constants", "mapping.mappers", "mapping.mappings")
        assertThat(result.files.map { it.path }).contains("com/example/api/model/properties/OrderProperties.kt")
        assertThat(result.diagnostics).isEmpty()
    }

    @Test
    fun `Fabrio has the capabilities of the profiles so far`() {
        // expect
        assertThat(FabrioPipeline(options).pipeline.capabilities).containsExactly(
            "domain.entity",
            "domain.projection",
            "domain.relationship",
            "domain.union",
            "domain.value-object",
            "mapping.collection",
            "mapping.collection.set",
            "mapping.converter.external",
            "mapping.custom",
            "mapping.direction.reverse",
            "mapping.enum",
            "mapping.nested",
            "mapping.partial",
            "mapping.union",
            "mapping.wrapper",
        )
    }
}
