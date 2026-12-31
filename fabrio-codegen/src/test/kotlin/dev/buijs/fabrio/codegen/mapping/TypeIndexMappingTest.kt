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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * Tests that the mappers of a code-first build use the class names of the type index.
 *
 * A class that the index does not have is rejected.
 */
class TypeIndexMappingTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `the mapper names the class and the record of each member as the type index has them`() {
        // when
        val result = run(MONEY + PRIORITY)

        // then
        assertThat(result.diagnostics).isEmpty()
        val mapper = result.files.single { it.path.endsWith("MoneyMappers.kt") }.content
        assertThat(mapper).contains(
            "fun com.example.api.model.Money.toMoney(): q.Money",
            "\"NORMAL\" -> q.Priority.Standard()",
            "\"RUSH\" -> q.Priority.Express()",
        )
    }

    @Test
    fun `a type the type index lacks is RIALTO-G006`() {
        // when
        val result = run(PRIORITY.removePrefix(", "))

        // then
        assertThat(result.rejected).isTrue()
        assertThat(result.diagnostics.map { "${it.id} ${it.message} ${it.location?.pointer}" }).containsExactly(
            "RIALTO-G006 Type Money has no class in the type index: export it from the authored code /types/Money",
        )
        assertThat(result.diagnostics.single().reporter).isEqualTo("mapping.mappers")
    }

    @Test
    fun `an enum member the type index lacks is RIALTO-G006`() {
        // when
        val result = run(MONEY + """, "Priority" : {"class" : "q.Priority", "enum" : "records", "members" : {}}""")

        // then
        assertThat(result.diagnostics.map { "${it.id} ${it.message} ${it.location?.pointer}" }).containsExactly(
            "RIALTO-G006 Enum Priority has no constant for 'express' in the type index: export it from the authored " +
                "code /types/Priority",
        )
    }

    @Test
    fun `a shape the type index lacks is RIALTO-G006`() {
        // when
        val result = run(MONEY + PRIORITY, SHAPE)

        // then
        assertThat(result.diagnostics.map { "${it.id} ${it.message} ${it.location?.pointer}" }).containsExactly(
            "RIALTO-G006 Shape MoneyAmount has no class in the type index: export it from the authored code " +
                "/shapes/MoneyAmount",
        )
    }

    private fun run(
        types: String,
        sections: String = "",
    ): PipelineResult {
        directory.resolve("api.json").writeText(OPENAPI)
        val index = directory.resolve("contract.jvm.json")
        index.writeText("""{"types" : {$types}, "shapes" : {}}""")
        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(CONTRACT + sections)
        val options =
            FabrioOptions(
                api = ApiSettings("com.example.api", "com.example.api.model"),
                domainPackage = "q.generated",
                typeIndex = index,
            )
        return Pipeline(
            passes = listOf(MapperPass(options)),
            emitters = listOf(MapperEmitter),
        ).run(validContract(contract))
    }

    private companion object {
        const val MONEY = """"Money" : {"class" : "q.Money"}"""

        /** A shape of `Money` that is also mapped from the schema `Money`. */
        val SHAPE =
            """
            - source: api#/components/schemas/Money
              target: MoneyAmount
              direction: toTarget
              properties:
                amount: {source: amount}
              ignore: [priority]
            shapes:
              MoneyAmount: {source: Money, properties: {amount: {role: caller}}}
            """.trimIndent() + "\n"
        const val PRIORITY =
            """, "Priority" : {"class" : "q.Priority", "enum" : "records", """ +
                """"members" : {"standard" : "Standard", "express" : "Express"}}"""

        val CONTRACT =
            """
            rialto: "1.0.0"
            info: {name: test, version: 1.0.0}
            sources:
              api: {kind: openapi, path: api.json, version: 1.0.0, status: current}
            types:
              Priority: {kind: enum, members: [standard, express], extensible: true}
              Money:
                kind: value
                properties:
                  amount: {type: int64}
                  priority: {type: Priority}
            mappings:
            - source: api#/components/schemas/Money
              target: Money
              direction: toTarget
              properties:
                amount: {source: amount}
                priority:
                  source: priority
                  members: {NORMAL: standard, RUSH: express}
            """.trimIndent() + "\n"

        val OPENAPI =
            """
            {
              "openapi": "3.1.0",
              "info": {"title": "test", "version": "1.0.0"},
              "paths": {},
              "components": {
                "schemas": {
                  "Money": {
                    "type": "object",
                    "required": ["amount", "priority"],
                    "properties": {
                      "amount": {"type": "integer", "format": "int64"},
                      "priority": {"type": "string", "enum": ["NORMAL", "RUSH"]}
                    }
                  }
                }
              }
            }
            """.trimIndent()
    }
}
