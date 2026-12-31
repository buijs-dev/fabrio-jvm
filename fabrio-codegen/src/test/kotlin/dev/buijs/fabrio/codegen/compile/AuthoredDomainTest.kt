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

import dev.buijs.fabrio.codegen.api.FabrioOptions
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * Tests that an authored class of a code-first build holds a property as it declares it.
 *
 * A generated class can have another form for the same property.
 */
class AuthoredDomainTest : CompileFixture() {
    @Test
    fun `an authored class that holds the entity sends its identity, or the entity by its own mapping`() {
        // when
        val outcomes =
            outcomes(
                Build(SCHEMAS, sections("toSource"), AUTHORED, codeFirst("Zone", "DepotId", "Depot", "Sheet")),
                listOf(
                    "q.Sheet(q.Zone($ID), listOf(q.Zone($ID)), q.Depot(q.DepotId(\"d\")), q.Zone($ID)).toSheet()",
                    "q.Sheet(q.Zone($ID), listOf(), null, q.Zone($ID)).toSheet().depot.get()",
                ),
            )

        // then
        assertThat(
            outcomes.first(),
        ).startsWith("Sheet(zone=$UUID, zones=[$UUID], depot=").endsWith("whole=Zone(id=$UUID))")
        assertThat(outcomes.last()).isEqualTo("null")
    }

    @Test
    fun `an identity gives no entity, so the mapping toward the domain is rejected unless it converts the property`() {
        // given
        val converter =
            "zone: {source: zone, converter: {toTarget: q.Zones}}, zones: {custom: true}, depot: {source: depot}, whole: {custom: true}"
        val options = codeFirst("Zone", "DepotId", "Depot", "Sheet")

        // expect
        assertThat(rejections(SCHEMAS, sections("toTarget", converter), options))
            .containsExactly(
                "RIALTO-G009 Mapping api#/components/schemas/Sheet to Sheet gives `depot` of Sheet no value: the " +
                    "schema has only the identity of its entity, which gives no entity (M3.13) /mappings/0",
            )
    }

    @Test
    fun `an authored variant that holds its discriminator gets it from the wire, and gives its own value toward the wire`() {
        // when
        val outcomes =
            outcomes(
                Build(
                    """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Box"}, {"${'$'}ref": "#/components/schemas/Dot"}],
                      "discriminator": {"propertyName": "kind", "mapping": {"box": "#/components/schemas/Box",
                        "dot": "#/components/schemas/Dot"}}},
                      "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
                      "Box": {"type": "object", "required": ["kind", "size"], "properties": {"kind": {"type": "string"},
                        "size": {"type": "integer", "format": "int32"}}}""",
                    """
                    types:
                      Dot: {kind: value, properties: {}}
                      Box: {kind: value, properties: {kind: {type: string}, size: {type: int32}}}
                      Shape: {kind: union, discriminator: kind, variants: {box: Box, dot: Dot}}
                    mappings:
                      - {source: api#/components/schemas/Shape, target: Shape, direction: both, variants: {box: box, dot: dot}}
                      - source: api#/components/schemas/Box
                        target: Box
                        direction: both
                        properties:
                          kind: {source: kind}
                          size: {source: size}
                      - {source: api#/components/schemas/Dot, target: Dot, direction: both}
                    """,
                    authored =
                        """
                        sealed interface Shape

                        data class Box(val kind: String, val size: Int) : Shape

                        data object Dot : Shape
                        """.trimIndent(),
                    options = codeFirst("Dot", "Box", "Shape"),
                ),
                listOf(
                    "(api.model.Box(\"sent\", 1) as api.model.Shape).toShape()",
                    "(q.Box(\"own\", 1) as q.Shape).toShape()",
                    "(api.model.Dot(\"dot\") as api.model.Shape).toShape()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Box(kind=sent, size=1)", "Box(kind=box, size=1)", "Dot")
    }

    @Test
    fun `unknown keep sends an authored member that the mapping does not name, which has no text of its own`() {
        // given
        val index =
            write(
                directory.resolve("contract.jvm.json"),
                """{"types": {"Item": {"class": "q.Item"}, "Tag": {"class": "q.Tag", "enum": "objects",
                  "members": {"fresh": "Fresh", "sold-out": "SoldOut"}, "other": "Other"}}, "shapes": {}}""",
            )

        // when
        val outcomes =
            outcomes(
                Build(
                    """"Item": {"type": "object", "required": ["tag"], "properties": {"tag": {"type": "string"}}}""",
                    """
                    types:
                      Tag: {kind: enum, members: [fresh, sold-out], extensible: true}
                      Item: {kind: value, properties: {tag: {type: Tag}}}
                    mappings:
                      - source: api#/components/schemas/Item
                        target: Item
                        direction: both
                        properties:
                          tag: {source: tag, members: {F: fresh}, unknown: keep}
                    """,
                    authored =
                        """
                        sealed interface Tag {
                            data object Fresh : Tag

                            data object SoldOut : Tag

                            data class Other(val wire: String) : Tag
                        }

                        data class Item(val tag: Tag)
                        """.trimIndent(),
                    options = OPTIONS.copy(typeIndex = index),
                ),
                listOf("listOf(q.Tag.Fresh, q.Tag.SoldOut, q.Tag.Other(\"new\")).map { q.Item(it).toItem().tag }"),
            )

        // then
        assertThat(outcomes).containsExactly("[F, sold-out, new]")
    }

    private fun sections(
        direction: String,
        properties: String =
            "zone: {source: zone}, zones: {source: zones}, depot: {source: depot}, whole: {source: whole}",
    ) = """
        types:
          Zone: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
          DepotId: {kind: value, wraps: string}
          Depot: {kind: entity, identity: [id], properties: {id: {type: DepotId}}}
          Sheet:
            kind: value
            properties:
              zone: {type: Zone, relation: reference}
              zones: {type: "list<Zone>", relation: reference}
              depot: {type: Depot, relation: reference, nullable: true}
              whole: {type: Zone, relation: reference}
        mappings:
          - {source: api#/components/schemas/Sheet, target: Sheet, direction: $direction, properties: {$properties}}
          - source: api#/components/schemas/Zone
            target: Zone
            direction: toSource
            properties:
              id: {source: id}
        """

    /** Returns the options of a build with a type index for the authored classes [types] in the package `q`. */
    private fun codeFirst(vararg types: String): FabrioOptions {
        val classes = types.joinToString { """"$it": {"class": "q.$it"}""" }
        val index = write(directory.resolve("contract.jvm.json"), """{"types": {$classes}, "shapes": {}}""")
        return OPTIONS.copy(typeIndex = index)
    }

    private companion object {
        const val UUID = "00000000-0000-0000-0000-000000000001"
        const val ID = "java.util.UUID.fromString(\"$UUID\")"

        const val SCHEMAS =
            """"Sheet": {"type": "object", "required": ["zone", "zones", "whole"], "properties": {
              "zone": {"type": "string", "format": "uuid"},
              "zones": {"type": "array", "items": {"type": "string"}},
              "depot": {"type": ["string", "null"]}, "whole": {"${'$'}ref": "#/components/schemas/Zone"}}},
              "Zone": {"type": "object", "required": ["id"], "properties": {"id": {"type": "string", "format": "uuid"}}}"""

        val AUTHORED =
            """
            data class Zone(val id: java.util.UUID)

            @JvmInline
            value class DepotId(val value: String)

            data class Depot(val id: DepotId)

            data class Sheet(val zone: Zone, val zones: List<Zone>, val depot: Depot?, val whole: Zone)
            """.trimIndent()
    }
}
