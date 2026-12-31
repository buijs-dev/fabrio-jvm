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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * Tests that an enum maps to a `string` with a `format` (M3.13).
 *
 * The wire models hold such a string in a class of its own.
 */
class EnumFormatTest : CompileFixture() {
    @Test
    fun `an enum maps to each format of the wire that has a class, in both directions`() {
        // given
        val formats = FORMATS.keys.toList()
        val properties = formats.withIndex().joinToString { (index, format) -> "\"s$index\": ${text(format)}" }
        val required = formats.indices.joinToString { "\"s$it\"" }
        val fields = formats.indices.joinToString { "s$it: {type: Status}" }
        val members =
            FORMATS.values.withIndex().joinToString { (index, value) ->
                "s$index: {source: s$index, members: {'${value.first}': pending, '${value.second}': done}, fallback: pending}"
            }

        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": [$required], "properties": {$properties}}""",
                """
                types:
                  Status: {kind: enum, members: [pending, done]}
                  Item: {kind: value, properties: {$fields}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties: {$members}
                """,
                listOf(
                    "q.Item(${formats.joinToString { "q.Status.Done" }}).toItem()",
                    "q.Item(${formats.joinToString { "q.Status.Done" }}).toItem().toItem()",
                    "api.model.Item(${FORMATS.values.joinToString { it.third }}).toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Item(s0=00000000-0000-0000-0000-000000000002, s1=2026-02-01T00:00Z, s2=2026-02-01, s3=11:00, " +
                "s4=2026-02-01T00:00, s5=https://example.com/done)",
            "Item(s0=Done, s1=Done, s2=Done, s3=Done, s4=Done, s5=Done)",
            "Item(s0=Pending, s1=Pending, s2=Pending, s3=Pending, s4=Pending, s5=Pending)",
        )
    }

    @Test
    fun `an element with a format maps by its value, and a failure names its place`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["each", "named"], "properties": {
                  "each": {"type": "array", "items": ${text("date")}},
                  "named": {"type": "object", "additionalProperties": ${text("date")}}}}""",
                """
                types:
                  Tag: {kind: enum, members: [fresh], extensible: true}
                  Item: {kind: value, properties: {each: {type: "list<Tag>"}, named: {type: "map<string, Tag>"}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      each: {source: each, members: {'2026-01-01': fresh}, unknown: keep}
                      named: {source: named, members: {'2026-01-01': fresh}, unknown: keep}
                """,
                listOf(
                    "listOf(\"2026-01-01\", \"2026-03-01\").map(java.time.LocalDate::parse)" +
                        ".let { api.model.Item(it, mapOf(\"a\" to it.last())).toItem() }",
                    "q.Item(listOf(q.Tag.Fresh, q.Tag.of(\"2026-03-01\")), mapOf(\"a\" to q.Tag.Fresh)).toItem()",
                    "q.Item(listOf(q.Tag.Fresh, q.Tag.of(\"new\")), mapOf()).toItem()",
                    "q.Item(listOf(), mapOf(\"a\" to q.Tag.of(\"new\"))).toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Item(each=[Fresh, Other(wire=2026-03-01)], named={a=Other(wire=2026-03-01)})",
            "Item(each=[2026-01-01, 2026-03-01], named={a=2026-01-01})",
            "MappingException: Item.each[1] (mapping Item -> Item, toDto)",
            "MappingException: Item.named[a] (mapping Item -> Item, toDto)",
        )
    }

    @Test
    fun `toward the wire only, a member outside the mapping is sent as the fallback`() {
        // when
        val outcomes =
            outcomes(
                item("date"),
                toWire("{source: state, members: {pending: '2026-01-01'}, fallback: '2026-02-01'}"),
                listOf("q.Status.entries.map { q.Item(it).toItem() }"),
            )

        // then
        assertThat(outcomes).containsExactly("[Item(state=2026-01-01), Item(state=2026-02-01)]")
    }

    @Test
    fun `a converter maps the value itself, so the texts of the enum are not checked`() {
        // expect
        assertThat(
            rejections(item("date"), toDomain("{source: state, converter: {toTarget: q.StatusConverter}}")),
        ).isEmpty()
    }

    @Test
    fun `a text that does not have the format of the schema is rejected`() {
        // expect
        assertThat(
            rejections(
                item("date"),
                toDomain("{source: state, members: {WAIT: pending, '2026-02-01': done}, fallback: done}"),
            ),
        ).containsExactly("${rejected("api#/components/schemas/Item to Item")} `WAIT`, which is no `date` $RULE")
        assertThat(rejections(item("uuid"), toWire("{source: state, members: {pending: WAIT}, fallback: OK}")))
            .containsExactly(
                "${rejected("Item to api#/components/schemas/Item")} `WAIT`, which is no `uuid` $RULE",
                "${rejected("Item to api#/components/schemas/Item")} `OK`, which is no `uuid` $RULE",
            )
    }

    @Test
    fun `a member that unknown keep would send as a text without the format is rejected once`() {
        // expect
        assertThat(
            rejections(
                item("date"),
                """
                types:
                  Status: {kind: enum, members: [pending, done], extensible: true}
                  Item: {kind: value, properties: {state: {type: Status}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      state: {source: state, members: {'2026-01-01': pending}, unknown: keep}
                """,
            ),
        ).containsExactly("${rejected("api#/components/schemas/Item to Item")} `done`, which is no `date` $RULE")
    }

    @Test
    fun `two texts of one value that give two members are rejected, and one member takes both`() {
        // given
        val first = "'2026-01-01T00:00Z': pending"

        // expect
        assertThat(
            rejections(
                item("date-time"),
                toDomain("{source: state, members: {$first, '2026-01-01T00:00:00Z': done}, fallback: done}"),
            ),
        ).containsExactly(
            "RIALTO-G009 Mapping api#/components/schemas/Item to Item reads `2026-01-01T00:00Z` and " +
                "`2026-01-01T00:00:00Z` of `state` as different members, but they are one `date-time` (M3.5) /mappings/0",
        )
        assertThat(
            rejections(
                item("date-time"),
                toDomain("{source: state, members: {$first, '2026-01-01T00:00:00Z': pending}, fallback: done}"),
            ),
        ).isEmpty()
    }

    @Test
    fun `a kept member that the mapping reads as another member by its value is rejected once`() {
        // given
        val texts =
            mapOf(
                "uuid" to ("abcdef00-0000-0000-0000-000000000001" to "ABCDEF00-0000-0000-0000-000000000001"),
                "uri" to ("https://example.com/test" to "https://EXAMPLE.com/test"),
            )

        // expect
        assertThat(texts).allSatisfy { format, (declared, kept) ->
            val types =
                """
                types:
                  Status: {kind: enum, members: [pending, '$kept'], extensible: true}
                  Item: {kind: value, properties: {state: {type: Status}}}
                mappings:
                """.trimIndent()
            val read = "properties: {state: {source: state, members: {'$declared': pending}, unknown: keep}}"
            val written = "properties: {state: {source: state, members: {pending: '$declared'}, unknown: keep}}"
            val toDomain = "$types\n  - {source: $WIRE, target: Item, $read"
            val toWire = "$types\n  - {source: Item, target: $WIRE, $written"

            assertThat(rejections(item(format), "$toDomain, direction: both}")).containsExactly(
                "RIALTO-G009 Mapping $WIRE to Item keeps the member `$kept` of `state` as its text, which `members` " +
                    "reads as `pending`: name `$kept` in `members` too $RULE_MEMBERS",
            )
            assertThat(rejections(item(format), "$toDomain, direction: toTarget}")).isEmpty()
            assertThat(rejections(item(format), "$toWire, direction: toTarget}")).isEmpty()
        }
    }

    @Test
    fun `a text that is no whole uuid is rejected, and one in capitals is not`() {
        // given
        val whole = "'ABCDEF00-0000-0000-0000-000000000001': done"
        val short = "100000000-0-0-0-0: pending, 1-2-3-4-5: pending"
        val rejected = rejected("api#/components/schemas/Item to Item")

        // expect
        assertThat(
            rejections(item("uuid"), toDomain("{source: state, members: {$short, $whole}, fallback: done}")),
        ).containsExactly(
            "$rejected `100000000-0-0-0-0`, which is no `uuid` $RULE",
            "$rejected `1-2-3-4-5`, which is no `uuid` $RULE",
        )
        assertThat(
            rejections(item("uuid"), toDomain("{source: state, members: {$whole}, fallback: pending}")),
        ).isEmpty()
    }

    @Test
    fun `an unknown value that is no whole uuid fails toward the wire`() {
        // when
        val outcomes =
            outcomes(
                item("uuid"),
                """
                types:
                  Status: {kind: enum, members: [pending], extensible: true}
                  Item: {kind: value, properties: {state: {type: Status}}}
                mappings:
                  - source: Item
                    target: api#/components/schemas/Item
                    direction: toTarget
                    properties:
                      state: {source: state, members: {pending: 00000000-0000-0000-0000-000000000001}, unknown: keep}
                """,
                listOf(
                    "q.Item(q.Status.of(\"100000000-0-0-0-0\")).toItem()",
                    "q.Item(q.Status.of(\"ABCDEF00-0000-0000-0000-000000000001\")).toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "MappingException: Item.state (mapping Item -> Item, toDto)",
            "Item(state=abcdef00-0000-0000-0000-000000000001)",
        )
    }

    @Test
    fun `a text without a scheme is no uri and is rejected, and a url and a urn are not`() {
        // given
        val absolute = "'https://example.com/done': done, 'urn:status:open': pending"
        val relative = "../pending: pending, '': pending"
        val rejected = rejected("api#/components/schemas/Item to Item")

        // when
        val rejections =
            rejections(item("uri"), toDomain("{source: state, members: {$relative, $absolute}, fallback: done}"))

        // then
        assertThat(rejections).containsExactly(
            "$rejected `../pending`, which is no `uri` $RULE",
            "$rejected ``, which is no `uri` $RULE",
        )
        assertThat(
            rejections(item("uri"), toDomain("{source: state, members: {$absolute}, fallback: pending}")),
        ).isEmpty()
    }

    @Test
    fun `an unknown value without a scheme fails toward a uri on the wire`() {
        // when
        val outcomes =
            outcomes(
                item("uri"),
                """
                types:
                  Status: {kind: enum, members: [pending], extensible: true}
                  Item: {kind: value, properties: {state: {type: Status}}}
                mappings:
                  - source: Item
                    target: api#/components/schemas/Item
                    direction: toTarget
                    properties:
                      state: {source: state, members: {pending: 'urn:status:pending'}, unknown: keep}
                """,
                listOf("../test", "", "https://example.com/test", "urn:status:test").map { text ->
                    "q.Item(q.Status.of(\"$text\")).toItem()"
                },
            )

        // then
        assertThat(outcomes).containsExactly(
            "MappingException: Item.state (mapping Item -> Item, toDto)",
            "MappingException: Item.state (mapping Item -> Item, toDto)",
            "Item(state=https://example.com/test)",
            "Item(state=urn:status:test)",
        )
    }

    @Test
    fun `a variant writes a discriminator with a format as a value of its class`() {
        // when
        val outcomes =
            outcomes(
                shape("https://example.com/dot"),
                shapes("https://example.com/dot"),
                listOf("(q.Dot(\"1\") as q.Shape).toShape()", "(q.Dot(\"1\") as q.Shape).toShape().toShape()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(kind=https://example.com/dot, size=1)", "Dot(size=1)")
    }

    @Test
    fun `a discriminator value that does not have the format of the schema is rejected`() {
        // expect
        assertThat(rejections(shape("a dot"), shapes("a dot"))).containsExactly(
            "RIALTO-G009 Mapping api#/components/schemas/Dot to Dot gives `kind` the text `a dot`, which is no `uri` " +
                "(M3.3) /mappings/1",
        )
        assertThat(rejections(shape("dot"), shapes("dot"))).containsExactly(
            "RIALTO-G009 Mapping api#/components/schemas/Dot to Dot gives `kind` the text `dot`, which is no `uri` " +
                "(M3.3) /mappings/1",
        )
    }

    private fun toDomain(state: String) = mapping("api#/components/schemas/Item", "Item", state)

    private fun toWire(state: String) = mapping("Item", "api#/components/schemas/Item", state)

    private fun mapping(
        source: String,
        target: String,
        state: String,
    ) = """
        types:
          Status: {kind: enum, members: [pending, done]}
          Item: {kind: value, properties: {state: {type: Status}}}
        mappings:
          - source: $source
            target: $target
            direction: toTarget
            properties: {state: $state}
        """

    private fun rejected(mapping: String) = "RIALTO-G009 Mapping $mapping gives `state` the text"

    private fun item(format: String) =
        """"Item": {"type": "object", "required": ["state"], "properties": {"state": ${text(format)}}}"""

    private fun text(format: String) = """{"type": "string", "format": "$format"}"""

    /** Returns the union `Shape` of `Dot` and `Box`, whose discriminator is a `uri` and names `Dot` by [dot]. */
    private fun shape(dot: String) =
        $$"""
        "Shape": {"oneOf": [{"$ref": "#/components/schemas/Dot"}, {"$ref": "#/components/schemas/Box"}],
          "discriminator": {"propertyName": "kind", "mapping": {
            "$$dot": "#/components/schemas/Dot", "https://example.com/box": "#/components/schemas/Box"}}},
        "Dot": {"type": "object", "required": ["kind", "size"], "properties": {
          "kind": {"type": "string", "format": "uri"}, "size": {"type": "string"}}},
        "Box": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string", "format": "uri"}}}
        """

    private fun shapes(dot: String) =
        """
        types:
          Dot: {kind: value, properties: {size: {type: string}}}
          Box: {kind: value, properties: {}}
          Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}
        mappings:
          - source: api#/components/schemas/Shape
            target: Shape
            direction: both
            variants: {"$dot": dot, "https://example.com/box": box}
          - source: api#/components/schemas/Dot
            target: Dot
            direction: both
            properties:
              size: {source: size}
          - {source: api#/components/schemas/Box, target: Box, direction: both}
        """

    private companion object {
        const val RULE = "(M3.3) /mappings/0"

        const val RULE_MEMBERS = "(M3.3, M3.5) /mappings/0"

        const val WIRE = "api#/components/schemas/Item"

        /** The text of `pending` and of `done` in each format, with an expression for the value of `pending`. */
        val FORMATS =
            mapOf(
                "uuid" to
                    Triple(
                        "00000000-0000-0000-0000-00000000000A",
                        "00000000-0000-0000-0000-000000000002",
                        "java.util.UUID(0, 10)",
                    ),
                "date-time" to
                    Triple(
                        "2026-01-01T00:00:00Z",
                        "2026-02-01T00:00:00Z",
                        "java.time.OffsetDateTime.parse(\"2026-01-01T00:00Z\")",
                    ),
                "date" to Triple("2026-01-01", "2026-02-01", "java.time.LocalDate.of(2026, 1, 1)"),
                "time-local" to Triple("10:00:00", "11:00:00", "java.time.LocalTime.of(10, 0)"),
                "date-time-local" to
                    Triple(
                        "2026-01-01T00:00:00",
                        "2026-02-01T00:00:00",
                        "java.time.LocalDateTime.of(2026, 1, 1, 0, 0)",
                    ),
                "uri" to
                    Triple(
                        "https://example.com/pending",
                        "https://example.com/done",
                        "java.net.URI(\"https://example.com/pending\")",
                    ),
            )
    }
}
