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
 * Tests that each variant of a union keeps the value and type that its mapping declares (M3.10).
 *
 * A mapping that cannot do so is rejected.
 */
class UnionMappingTest : CompileFixture() {
    @Test
    fun `two schemas toward one variant of the domain each map, as each value of the wire is declared`() {
        // when
        val outcomes =
            outcomes(
                """${union("Item", "dot" to "Dot", "spot" to "Spot", "box" to "Box")},
                  "Dot": $VARIANT, "Spot": $VARIANT, "Box": $VARIANT""",
                """
                $TYPES
                mappings:
                  - source: api#/components/schemas/Item
                    target: Shape
                    direction: toTarget
                    variants: {dot: dot, spot: dot, box: box}
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: toTarget
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Spot
                    target: Dot
                    direction: toTarget
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Box
                    target: Box
                    direction: toTarget
                    properties:
                      size: {source: size}
                """,
                listOf(
                    "(api.model.Dot(\"dot\", \"1\") as api.model.Item).toShape()",
                    "(api.model.Spot(\"spot\", \"2\") as api.model.Item).toShape()",
                    "(api.model.Box(\"box\", \"3\") as api.model.Item).toShape()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(size=1)", "Dot(size=2)", "Box(size=3)")
    }

    @Test
    fun `two values of one schema toward one variant give one branch`() {
        // given
        val build =
            Build(
                """${union("Item", "dot" to "Dot", "point" to "Dot", "box" to "Box")},
                  "Dot": $VARIANT, "Box": $VARIANT""",
                """
                $TYPES
                mappings:
                  - source: api#/components/schemas/Item
                    target: Shape
                    direction: toTarget
                    variants: {dot: dot, point: dot, box: box}
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: toTarget
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Box
                    target: Box
                    direction: toTarget
                    properties:
                      size: {source: size}
                """,
            )

        // when
        val result = generate(build)

        // then
        assertThat(result.diagnostics).isEmpty()
        assertThat(result.files.single { it.path.endsWith("/ItemMappers.kt") }.content)
            .containsOnlyOnce("is api.model.Dot -> this.toDot()\n")
    }

    @Test
    fun `two values of one schema toward two variants are rejected, as the class of the model does not tell which`() {
        // expect
        assertThat(
            rejections(
                """${union("Item", "dot" to "Dot", "spot" to "Dot", "box" to "Box")},
                  "Dot": $VARIANT, "Box": $VARIANT""",
                """
                types:
                  Dot: {kind: value, properties: {size: {type: string}}}
                  Spot: {kind: value, properties: {size: {type: string}}}
                  Box: {kind: value, properties: {size: {type: string}}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, spot: Spot, box: Box}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Shape
                    direction: both
                    variants: {dot: dot, spot: spot, box: box}
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: both
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Dot
                    target: Spot
                    direction: both
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Box
                    target: Box
                    direction: both
                    properties:
                      size: {source: size}
                """,
            ),
        ).containsExactly(
            "RIALTO-G013 The values 'dot' and 'spot' of the union Item have one schema, Dot, but the variants Dot " +
                "and Spot, which its mapper cannot tell apart yet /mappings/0",
        )
    }

    @Test
    fun `a variant of two unions with another value on the wire is rejected, in either order`() {
        // given
        val item = shape("Item", "both", "{dot: dot, box: box}")
        val other = shape("Other", "both", "{pt: dot, box: box}")

        // expect
        assertThat(rejections(TWO_UNIONS, mappings(item, other))).containsExactly(
            "RIALTO-G013 The mapper of the schema Dot writes 'dot' to `kind` for the union Item and 'pt' for the " +
                "union Other, which it cannot tell apart yet /mappings/1",
        )
        assertThat(rejections(TWO_UNIONS, mappings(other, item))).containsExactly(
            "RIALTO-G013 The mapper of the schema Dot writes 'pt' to `kind` for the union Other and 'dot' for the " +
                "union Item, which it cannot tell apart yet /mappings/1",
        )
    }

    @Test
    fun `a union that maps toward the domain only leaves the value that another writes`() {
        // when
        val outcomes =
            outcomes(
                TWO_UNIONS,
                mappings(
                    shape("Item", "both", "{dot: dot, box: box}"),
                    shape("Other", "toTarget", "{pt: dot, box: box}"),
                ),
                listOf(
                    "(q.Dot(\"1\") as q.Shape).toItem()",
                    "q.Dot(\"1\").toDot()",
                    "(api.model.Dot(\"pt\", \"1\") as api.model.Other).toShape()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(kind=dot, size=1)", "Dot(kind=dot, size=1)", "Dot(size=1)")
    }

    @Test
    fun `a variant of two unions with one value on the wire maps for both`() {
        // when
        val outcomes =
            outcomes(
                """${union("Item", "dot" to "Dot", "box" to "Box")}, ${union("Other", "dot" to "Dot", "box" to "Box")},
                  "Dot": $VARIANT, "Box": $VARIANT""",
                mappings(
                    shape("Item", "both", "{dot: dot, box: box}"),
                    shape("Other", "both", "{dot: dot, box: box}"),
                ),
                listOf("(q.Dot(\"1\") as q.Shape).toItem()", "(q.Box(\"1\") as q.Shape).toOther()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(kind=dot, size=1)", "Box(kind=box, size=1)")
    }

    @Test
    fun `a variant writes its discriminator also when its union maps toward the domain only`() {
        // when
        val outcomes =
            outcomes(
                """${union("Item", "dot" to "Dot", "spot" to "Spot", "box" to "Box")},
                  "Dot": $VARIANT, "Spot": $VARIANT, "Box": $VARIANT""",
                """
                $TYPES
                mappings:
                  - source: api#/components/schemas/Item
                    target: Shape
                    direction: toTarget
                    variants: {dot: dot, spot: dot, box: box}
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: both
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Spot
                    target: Dot
                    direction: toTarget
                    properties:
                      size: {source: size}
                  - source: api#/components/schemas/Box
                    target: Box
                    direction: both
                    properties:
                      size: {source: size}
                """,
                listOf("q.Dot(\"1\").toDot()", "q.Box(\"1\").toBox()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(kind=dot, size=1)", "Box(kind=box, size=1)")
    }

    @Test
    fun `a variant writes the discriminator that the document gives it when no mapping names its union`() {
        // given
        val references = listOf("Dot", "Box").joinToString { """{"${'$'}ref": "#/components/schemas/$it"}""" }
        val leads = { base: String -> """"allOf": [{"${'$'}ref": "#/components/schemas/$base"}]""" }
        val size = """"type": "object", "required": ["size"], "properties": {"size": {"type": "string"}}"""
        val mappings =
            """
            $TYPES
            mappings:
              - source: api#/components/schemas/Dot
                target: Dot
                direction: both
                properties:
                  size: {source: size}
              - source: api#/components/schemas/Box
                target: Box
                direction: both
                properties:
                  size: {source: size}
            """
        val calls = listOf("q.Dot(\"1\").toDot()", "q.Box(\"1\").toBox()")

        // when
        val named = outcomes(TWO_NAMES, mappings, calls)
        val pointed =
            outcomes(
                """"Item": {"oneOf": [$references], "discriminator": {"propertyName": "kind"}},
                  "Dot": $VARIANT, "Box": $VARIANT""",
                mappings,
                calls,
            )
        val inherited =
            outcomes(
                """"Base": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}},
                  "discriminator": {"propertyName": "kind"}}, "Middle": {${leads("Base")}},
                  "Dot": {${leads("Base")}, $size}, "Box": {${leads("Middle")}, $size}""",
                mappings,
                calls,
            )

        // then
        assertThat(named).containsExactly("Dot(kind=dot, size=1)", "Box(kind=box, size=1)")
        assertThat(pointed).containsExactly("Dot(kind=Dot, size=1)", "Box(kind=Box, size=1)")
        assertThat(inherited).containsExactly("Dot(size=1, kind=Dot)", "Box(size=1, kind=Box)")
    }

    @Test
    fun `a variant that maps the discriminator itself, without a mapping of its union, keeps its value`() {
        // when
        val outcomes =
            outcomes(
                TWO_NAMES,
                """
                types:
                  Dot: {kind: value, properties: {kind: {type: string}, size: {type: string}}}
                mappings:
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: both
                    properties:
                      kind: {source: kind}
                      size: {source: size}
                """,
                listOf("q.Dot(\"own\", \"1\").toDot()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(kind=own, size=1)")
    }

    @Test
    fun `a mapping that names the discriminator of the contract writes the value of the variant`() {
        // when
        val outcomes =
            outcomes(
                PLAIN_DOT,
                """
                types:
                  Dot: {kind: value, properties: {kind: {type: string}, size: {type: string}}}
                  Box: {kind: value, properties: {}}
                  Shape: {kind: union, discriminator: kind, variants: {"d${'$'}t": Dot, box: Box}}
                mappings:
                  - source: Dot
                    target: api#/components/schemas/Dot
                    direction: both
                    properties:
                      type: {source: kind}
                      size: {source: size}
                """,
                listOf("q.Dot(\"1\").toDot()", "api.model.Dot(\"any\", \"2\").toDot()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(type=d${'$'}t, size=1)", "Dot(size=2)")
    }

    @Test
    fun `a mapping that names a discriminator of the contract with two values is rejected, unless it is custom`() {
        // given
        val types =
            """
            types:
              Dot: {kind: value, properties: {kind: {type: string}, size: {type: string}}}
              Box: {kind: value, properties: {}}
              Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}
              Form: {kind: union, discriminator: kind, variants: {point: Dot, box: Box}}
            mappings:
              - source: Dot
                target: api#/components/schemas/Dot
                direction: toTarget
                properties:
                  size: {source: size}
            """.trimIndent()

        // expect
        assertThat(rejections(PLAIN_DOT, "$types\n      type: {source: kind}")).containsExactly(
            "RIALTO-G013 The mapper of the schema Dot writes `type`, for which its unions give 'dot' and 'point', " +
                "and no mapping of a union toward the wire says which /mappings/0",
        )
        assertThat(
            rejections(
                PLAIN_DOT.replace("\"type\": {", "\"kind\": {").replace("[\"type\"", "[\"kind\""),
                "$types\n      kind: {custom: true}",
            ),
        ).isEmpty()
    }

    @Test
    fun `a variant that lacks the property of the discriminator needs no value for it`() {
        // given
        val plain =
            """{"type": "object", "required": ["size"], "properties": {"size": {"type": "string"}}}"""

        // when
        val outcomes =
            outcomes(
                """${union("Item", "dot" to "Dot", "pt" to "Dot")}, "Dot": $plain""",
                """
                types:
                  Dot: {kind: value, properties: {size: {type: string}}}
                mappings:
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: both
                    properties:
                      size: {source: size}
                """,
                listOf("q.Dot(\"1\").toDot()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(size=1)")
    }

    @Test
    fun `a variant toward the wire without one value for its discriminator is rejected`() {
        // given
        val message =
            "RIALTO-G013 The mapper of the schema Dot writes `kind`, for which its unions give 'dot' and 'pt', and " +
                "no mapping of a union toward the wire says which"

        // expect: two unions toward the domain, two values of one union, and no mapping of a union at all
        assertThat(
            rejections(
                TWO_UNIONS,
                mappings(
                    shape("Item", "toTarget", "{dot: dot, box: box}"),
                    shape("Other", "toTarget", "{pt: dot, box: box}"),
                ),
            ),
        ).containsExactly("$message /mappings/2")
        assertThat(
            rejections(
                """${union("Item", "dot" to "Dot", "pt" to "Dot", "box" to "Box")},
                  "Dot": $VARIANT, "Box": $VARIANT""",
                mappings(shape("Item", "toTarget", "{dot: dot, pt: dot, box: box}")),
            ),
        ).containsExactly("$message /mappings/1")
        assertThat(
            rejections(
                TWO_UNIONS,
                """
                $TYPES
                mappings:
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: both
                    properties:
                      size: {source: size}
                """,
            ),
        ).containsExactly("$message /mappings/0")
    }

    @Test
    fun `a discriminator with a name that only a schema can have maps, with its inline enum`() {
        // given
        val variant = { value: String ->
            $$"""{"type": "object", "required": ["$type"], "properties": {
              "$type": {"type": "string", "enum": ["$$value"]}}}"""
        }

        // when
        val outcomes =
            outcomes(
                $$"""
                "Shape": {"oneOf": [{"$ref": "#/components/schemas/Dot"}, {"$ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "$type", "mapping": {
                    "dot": "#/components/schemas/Dot", "box": "#/components/schemas/Box"}}},
                "Dot": $${variant("dot")}, "Box": $${variant("box")}
                """,
                """
                types:
                  Dot: {kind: value, properties: {}}
                  Box: {kind: value, properties: {}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}
                mappings:
                  - source: api#/components/schemas/Shape
                    target: Shape
                    direction: both
                    variants: {dot: dot, box: box}
                  - {source: api#/components/schemas/Dot, target: Dot, direction: both}
                  - {source: api#/components/schemas/Box, target: Box, direction: both}
                """,
                listOf("(q.Dot as q.Shape).toShape()", "(q.Box as q.Shape).toShape().toShape()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(dollarType=DOT)", "Box")
    }

    private fun mappings(vararg unions: String) =
        """
        $TYPES
        mappings:
          - ${unions.joinToString("\n          - ")}
          - {source: api#/components/schemas/Dot, target: Dot, direction: both, properties: {size: {source: size}}}
          - {source: api#/components/schemas/Box, target: Box, direction: both, properties: {size: {source: size}}}
        """

    private fun shape(
        schema: String,
        direction: String,
        variants: String,
    ) = "{source: api#/components/schemas/$schema, target: Shape, direction: $direction, variants: $variants}"

    private companion object {
        const val VARIANT =
            """{"type": "object", "required": ["kind", "size"], "properties": {
              "kind": {"type": "string"}, "size": {"type": "string"}}}"""

        /** A `Dot` that is no variant in the document, and has the name of its class as `type`. */
        const val PLAIN_DOT =
            """"Dot": {"type": "object", "required": ["type", "size"], "properties": {
              "type": {"type": "string"}, "size": {"type": "string"}}}"""

        const val TYPES = """types:
                  Dot: {kind: value, properties: {size: {type: string}}}
                  Box: {kind: value, properties: {size: {type: string}}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}"""

        /** The unions `Item` and `Other` with the same two variants, but with another value for `Dot`. */
        val TWO_UNIONS =
            """${union("Item", "dot" to "Dot", "box" to "Box")}, ${union("Other", "pt" to "Dot", "box" to "Box")},
              "Dot": $VARIANT, "Box": $VARIANT"""

        /** The union `Item` with its variants, which no mapping names. */
        val TWO_NAMES =
            """${union("Item", "dot" to "Dot", "box" to "Box")}, "Dot": $VARIANT, "Box": $VARIANT"""

        /**
         * Returns the schema of the union [name], with the schema of the variant for each value of its discriminator.
         */
        fun union(
            name: String,
            vararg variants: Pair<String, String>,
        ): String {
            val schemas = variants.map { it.second }.distinct()
            val references = schemas.joinToString { """{"${'$'}ref": "#/components/schemas/$it"}""" }
            val mapping = variants.joinToString { (value, schema) -> """"$value": "#/components/schemas/$schema"""" }
            return """"$name": {"oneOf": [$references],
              "discriminator": {"propertyName": "kind", "mapping": {$mapping}}}"""
        }
    }
}
