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
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.pipeline.Pipeline
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * Tests that an enum maps by the form that the type index gives it.
 *
 * An `enum class` maps by name, and a sealed enum by the class of a member.
 */
class EnumMappingTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `a sealed enum keeps a table of equal names, and maps each value by its class toward the wire`() {
        // when
        val mapper = mapper(OBJECTS, direction = "both", members = "{standard: standard, express: express}")

        // then
        assertThat(mapper).contains(
            ".name) { \"STANDARD\" -> q.Priority.Standard; \"EXPRESS\" -> q.Priority.Express; else -> throw",
            "when (source.priority) { is q.Priority.Standard -> $WIRE.STANDARD; " +
                "is q.Priority.Express -> $WIRE.EXPRESS; else -> throw",
        )
    }

    @Test
    fun `a record of a Java sealed enum is a new instance toward the domain, and matched by its class toward the wire`() {
        // when
        val mapper = mapper(RECORDS, direction = "both", members = "{standard: standard, express: express}")

        // then
        assertThat(mapper).contains(
            "\"STANDARD\" -> q.Priority.Standard()",
            "is q.Priority.Standard -> $WIRE.STANDARD",
        )
    }

    @Test
    fun `an enum class maps a table of other names by the name of its constant toward the wire`() {
        // when
        val mapper = mapper(CONSTANTS, direction = "both", members = "{normal: standard, rush: express}")

        // then
        assertThat(mapper).contains(
            ".name) { \"NORMAL\" -> q.Priority.standard; \"RUSH\" -> q.Priority.express; else -> throw",
            "when (source.priority.name) { \"standard\" -> $WIRE.NORMAL; \"express\" -> $WIRE.RUSH; else -> throw",
        )
    }

    @Test
    fun `an enum class with a table of equal names maps by name`() {
        // when
        val mapper = mapper(CONSTANTS, direction = "toTarget", members = "{standard: standard, express: express}")

        // then
        assertThat(mapper).doesNotContain("when (")
    }

    @Test
    fun `equal names map by their constants when the runtime would not find or tell apart the names`() {
        // given
        fun equal(
            index: String,
            values: String,
            members: String,
        ): String {
            val equal = values.split(", ").joinToString(prefix = "{", postfix = "}") { "$it: $it" }
            return mapper(index, direction = "toTarget", members = equal, priorities = members)
        }

        // when: the runtime compares names without case, and the wire model has no letter outside ASCII
        val cased = equal(CASED, "standard, express", "standard, express, Express")
        val accented = equal(ACCENTED, "standard, exprés", "standard, exprés")

        // then
        assertThat(cased).contains("\"STANDARD\" -> q.Priority.standard; \"EXPRESS\" -> q.Priority.express;")
        assertThat(accented).contains("\"STANDARD\" -> q.Priority.standard; \"EXPR_S\" -> q.Priority.exprés;")
    }

    @Test
    fun `an unknown value is kept in the holder of an extensible enum, in both directions`() {
        // when
        val mapper =
            mapper(
                OBJECTS,
                direction = "both",
                members = "{standard: standard, express: express}",
                open = true,
            )

        // then
        assertThat(mapper).contains(
            "when (val value = dev.buijs.fabrio.mapping.requireMapped(this.priority, \"Money.priority (mapping " +
                "Money -> Money, toTarget)\")) { \"standard\" -> q.Priority.Standard; \"express\" -> " +
                "q.Priority.Express; else -> q.Priority.Other(value) }",
            "when (val value = source.priority) { is q.Priority.Standard -> \"standard\"; " +
                "is q.Priority.Express -> \"express\"; is q.Priority.Other -> value.wire; else -> throw",
        )
    }

    @Test
    fun `a generated enum maps each value to its constant in PascalCase, and keeps an unknown one through other`() {
        // when
        val closed = mapper(null, direction = "both", members = "{standard: standard, express: express}")
        val open = mapper(null, direction = "both", members = "{standard: standard, express: express}", open = true)

        // then
        assertThat(closed).contains(
            ".name) { \"STANDARD\" -> q.generated.Priority.Standard; \"EXPRESS\" -> q.generated.Priority.Express; " +
                "else -> throw",
            "when (source.priority.name) { \"Standard\" -> $WIRE.STANDARD; \"Express\" -> $WIRE.EXPRESS; else -> throw",
        )
        assertThat(open).contains(
            "\"standard\" -> q.generated.Priority.Standard; \"express\" -> q.generated.Priority.Express; " +
                "else -> q.generated.Priority.other(value) }",
            "is q.generated.Priority.Other -> value.wire",
        )
    }

    @TestFactory
    fun `a table of members holds for each element of a collection, and a failure names its index or key`(): List<DynamicTest> =
        listOf(
            Triple("list<Priority>", "mapIndexed { index, it", "index"),
            Triple("set<Priority>", "mapIndexed { index, it", "index"),
            Triple("map<string, Priority>", "mapValues { (key, it)", "key"),
        ).map { (type, each, subscript) ->
            dynamicTest(type) {
                // when
                val mapper =
                    mapper(
                        CONSTANTS,
                        direction = "both",
                        members = "{normal: standard, rush: express}",
                        type = type,
                    )

                // then
                assertThat(mapper).contains(
                    ".$each -> when (it.name) { \"NORMAL\" -> q.Priority.standard; " +
                        "\"RUSH\" -> q.Priority.express; else -> throw",
                    ".$each -> when (it.name) { \"standard\" -> $WIRE.NORMAL; " +
                        "\"express\" -> $WIRE.RUSH; else -> throw",
                    "Money.priority[\$$subscript]",
                )
            }
        }

    /**
     * Returns the mappers of `Money`, with the type index [index] or contract-first without one.
     *
     * [type] is the type of the property, which is `Priority` or a collection of it. [priorities] are the members of
     * the enum in the contract.
     */
    private fun mapper(
        index: String?,
        direction: String,
        members: String,
        open: Boolean = false,
        type: String = "Priority",
        priorities: String = "standard, express",
    ): String {
        // A closed enum on both sides; an open one reads any string, and keeps an unknown one.
        val wire = members.removeSurrounding("{", "}").split(", ").map { it.substringBefore(':') }
        val values = if (open) "" else """, "enum": [${wire.joinToString { "\"$it\"" }}]"""
        val value = """{"type": "string"$values}"""
        val schema =
            when (type.substringBefore('<')) {
                "list", "set" -> """{"type": "array", "items": $value}"""
                "map" -> """{"type": "object", "additionalProperties": $value}"""
                else -> value
            }

        directory.resolve("api.json").writeText(OPENAPI.replace("SCHEMA", schema))
        val indexFile =
            index?.let {
                val file = directory.resolve("contract.jvm.json")
                file.writeText("""{"types" : {"Money" : {"class" : "q.Money"}, "Priority" : $it}, "shapes" : {}}""")
                file
            }

        val unknownKey = if (open) "\n      unknown: keep" else ""
        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(
            """
            |rialto: "1.0.0"
            |info: {name: test, version: 1.0.0}
            |sources:
            |  api: {kind: openapi, path: api.json, version: 1.0.0, status: current}
            |types:
            |  Priority: {kind: enum, members: [$priorities], extensible: $open}
            |  Money:
            |    kind: value
            |    properties:
            |      priority: {type: '$type'}
            |mappings:
            |- source: api#/components/schemas/Money
            |  target: Money
            |  direction: $direction
            |  properties:
            |    priority:
            |      source: priority
            |      members: $members$unknownKey
            |
            """.trimMargin(),
        )
        val options =
            FabrioOptions(
                api = ApiSettings("com.example.api", "com.example.api.model"),
                domainPackage = "q.generated",
                typeIndex = indexFile,
            )
        val result =
            Pipeline(
                passes = listOf(MapperPass(options)),
                emitters = listOf(MapperEmitter),
            ).run(validContract(contract))
        assertThat(result.diagnostics).isEmpty()
        return result.files.single { it.path.endsWith("MoneyMappers.kt") }.content
    }

    private companion object {
        /** The enum of the wire model, with the name that the generator of the OpenAPI models gives it. */
        const val WIRE = "com.example.api.model.Money.PriorityEnum"
        const val MEMBERS = """"members" : {"standard" : "Standard", "express" : "Express"}"""
        const val OBJECTS = """{"class" : "q.Priority", "enum" : "objects", $MEMBERS, "other" : "Other"}"""
        const val RECORDS = """{"class" : "q.Priority", "enum" : "records", $MEMBERS, "other" : "Other"}"""
        const val CONSTANTS =
            """{"class" : "q.Priority", "enum" : "constants", """ +
                """"members" : {"standard" : "standard", "express" : "express"}}"""
        const val CASED =
            """{"class" : "q.Priority", "enum" : "constants", """ +
                """"members" : {"standard" : "standard", "express" : "express", "Express" : "Express"}}"""
        const val ACCENTED =
            """{"class" : "q.Priority", "enum" : "constants", """ +
                """"members" : {"standard" : "standard", "exprés" : "exprés"}}"""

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
                    "required": ["priority"],
                    "properties": {"priority": SCHEMA}
                  }
                }
              }
            }
            """.trimIndent()
    }
}
