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

import dev.buijs.fabrio.codegen.fabrio
import dev.buijs.fabrio.codegen.pipeline.ApiOptions
import dev.buijs.fabrio.codegen.pipeline.FabrioOptions
import dev.buijs.fabrio.codegen.pipeline.Pipeline
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * Tests that every name of a contract or OpenAPI document compiles as a Kotlin name, or is rejected (`RIALTO-G012`).
 */
class NamesTest : CompileFixture() {
    @Test
    fun `a property named after a package or a keyword, or with other characters, maps`() {
        // given
        val names = listOf("dev", "api", "q", "java", "in", "kotlin")
        val wire = names.joinToString { """"$it": {"type": "string"}""" }

        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": [${names.joinToString {
                    "\"$it\""
                }}, "tags"], "properties": {$wire,
                    "${'$'}schema": {"type": "string"}, "a-b": {"type": "string"},
                    "tags": {"type": "array", "items": {"${'$'}ref": "#/components/schemas/Mark"}},
                    "at": {"type": "string", "format": "date-time"}, "size": {"type": "string"},
                    "status": {"type": "string", "enum": ["on"]}}},
                  "Mark": {"type": "object", "required": ["q"], "properties": {"q": {"type": "string"}}}""",
                """
                types:
                  Status: {kind: enum, members: [on, "off"]}
                  Mark: {kind: value, properties: {q: {type: Status}}}
                  Doc:
                    kind: value
                    invariant: in
                    properties:
                      dev: {type: string, minLength: 1}
                      api: {type: string, pattern: "^a"}
                      q: {type: string}
                      java: {type: string}
                      in: {type: string}
                      kotlin: {type: string}
                      tags: {type: list<Mark>, uniqueItems: true}
                      at: {type: instant, nullable: true}
                      size: {type: "decimal(4,2)", nullable: true}
                      status: {type: Status, nullable: true}
                mappings:
                  - {source: api#/components/schemas/Mark, target: Mark, direction: toTarget, properties: {q: {members: {"on": "on"}, fallback: "on"}}}
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: toTarget
                    properties:
                      status: {members: {"on": "on"}, fallback: "on"}
                """,
                listOf(
                    "api.model.Doc(\"d\", \"a\", \"q\", \"j\", \"i\", \"k\", tags = listOf(api.model.Mark(\"on\"))).toDoc()",
                    "api.model.Doc(\"\", \"a\", \"q\", \"j\", \"i\", \"k\", tags = listOf()).toDoc()",
                    "api.model.Doc(\"d\", \"a\", \"\", \"j\", \"i\", \"k\", tags = listOf()).toDoc()",
                ),
                authored = "object DocInvariants { fun `in`(doc: Doc) = require(doc.q.isNotEmpty()) { \"no q\" } }",
            )

        // then
        assertThat(outcomes).containsExactly(
            "Doc(dev=d, api=a, q=q, java=j, in=i, kotlin=k, tags=[Mark(q=On)], at=null, size=null, status=null)",
            "ValidationException: Invalid value: dev: minLength",
            "IllegalArgumentException: no q",
        )
    }

    @Test
    fun `two properties with one constant for their pattern each have their own`() {
        // when
        val outcomes =
            outcomes(
                NOTE,
                """
                types:
                  Doc:
                    kind: value
                    properties:
                      order_id: {type: string, pattern: "^a"}
                      orderId: {type: string, pattern: "^b"}
                """,
                listOf("q.Doc(\"a\", \"b\")", "q.Doc(\"a\", \"a\")"),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Doc(order_id=a, orderId=b)",
            "ValidationException: Invalid value: orderId: pattern",
        )
    }

    @Test
    fun `two different constraints with one constant each have their own`() {
        // when
        val outcomes =
            outcomes(
                NOTE,
                """
                types:
                  Doc:
                    kind: value
                    properties:
                      count: {type: int32, exclusiveMinimum: 0}
                      countExclusive: {type: int32, minimum: 5}
                """,
                listOf("q.Doc(1, 5)", "q.Doc(0, 5)", "q.Doc(1, 4)"),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Doc(count=1, countExclusive=5)",
            "ValidationException: Invalid value: count: exclusiveMinimum",
            "ValidationException: Invalid value: countExclusive: minimum",
        )
    }

    @Test
    fun `an invariant that is no name of a function is rejected`() {
        // expect
        assertThat(
            rejections(
                NOTE,
                "types:\n  Doc: {kind: value, invariant: com.example.Check, properties: {a: {type: string}}}",
            ),
        ).containsExactly(
            "RIALTO-G007 Doc: the invariant 'com.example.Check' is no name of a Kotlin function in contract-first " +
                "/types/Doc/invariant",
        )
    }

    @Test
    fun `names of a document that give one Kotlin name, or none, are rejected`() {
        // given
        val text = """{"type": "string"}"""
        val schemas =
            """"order-item": {"type": "object", "properties": {"id": $text}},
              "order_item": {"type": "object", "properties": {"id": $text}},
              "1thing": {"type": "object", "properties": {"id": $text}},
              "Unmapped": {"type": "object", "properties": {"line1": $text, "line_1": $text}},
              "Doc": {"type": "object", "properties": {"line1": $text, "line_1": $text, "statusCode": $text,
                "status_code": $text, "a/b": $text, "state": {"type": "string", "enum": ["in-review", "in_review", "x"]}}}"""

        // expect
        assertThat(rejections(schemas, "types:\n  Doc: {kind: value, properties: {}}\n$MAPPINGS")).containsExactly(
            "RIALTO-G012 The schemas `order-item` of api and `order_item` of api give one Kotlin class, " +
                "OrderItem /sources/api",
            "RIALTO-G012 The schema `1thing` gives the class 1thing, which is no name in Kotlin /sources/api",
            "RIALTO-G012 The properties `statusCode` and `status_code` of the schema `Doc` give one constant, " +
                "STATUS_CODE /sources/api",
            "RIALTO-G012 The properties `line1` and `line_1` of the schema `Doc` give one Kotlin name, line1 /sources/api",
            "RIALTO-G012 The properties `statusCode` and `status_code` of the schema `Doc` give one Kotlin name, " +
                "statusCode /sources/api",
            "RIALTO-G012 The property `a/b` of the schema `Doc` gives no name in Kotlin /sources/api",
            "RIALTO-G012 The values of `state` `in-review` and `in_review` of the schema `Doc` give one constant, " +
                "IN_REVIEW /sources/api",
        )
    }

    @Test
    fun `a property or enum value without a letter or digit of a constant is a name between backticks`() {
        // given
        val names = listOf("-", "_", "é", "日本", "+")
        val unmapped =
            names.withIndex().joinToString { (index, name) ->
                """"Other$index": {"type": "object", "properties": {"$name": {"type": "string"}}}"""
            }

        val states =
            names.withIndex().joinToString { (index, name) ->
                """"s$index": {"type": "string", "enum": ["$name", "OK"]}"""
            }

        val required = names.indices.joinToString { "\"s$it\"" }
        val fields = names.indices.joinToString { "s$it: {type: Status}" }
        val members =
            names.withIndex().joinToString { (index, name) -> "s$index: {members: {\"$name\": pending, OK: done}}" }
        val constants = names.indices.joinToString { "api.model.properties.Other${it}Properties.`_`" }
        val pending = names.joinToString { "q.Status.Pending" }

        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": [$required], "properties": {
                  "-": {"type": "string"}, $states}}, $unmapped""",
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
                    "listOf($constants)",
                    "q.Item($pending).toItem().let { listOf(it.s0!!.value, it.s1!!.value, it.s2!!.value, it.s3!!.value) }",
                    "q.Item($pending).toItem().toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "[-, _, é, 日本, +]",
            "[-, _, é, 日本]",
            "Item(s0=Pending, s1=Pending, s2=Pending, s3=Pending, s4=Pending)",
        )
    }

    @Test
    fun `two values without a letter or digit still give one constant`() {
        // expect
        assertThat(
            rejections(
                """"Doc": {"type": "object", "properties": {"-": {"type": "string"}, "+": {"type": "string"}}}""",
                "types: {}",
            ),
        ).containsExactly(
            "RIALTO-G012 The properties `-` and `+` of the schema `Doc` give one constant, _ /sources/api",
        )
    }

    @Test
    fun `options for a source that the contract does not have fail, with the ones it has`() {
        // given
        val options = OPTIONS.copy(apis = mapOf("shipmnt" to ApiOptions("a", "b")))

        // expect
        assertThatThrownBy { generate(Build(NOTE, "types:\n  Doc: {kind: value, properties: {}}", options = options)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Options for shipmnt, which the contract has no API source for; its API sources: api")
    }

    @Test
    fun `options for a source fail when the contract has no API source at all`() {
        // given
        val options = OPTIONS.copy(apis = mapOf("shipmnt" to ApiOptions("a", "b")))
        val contract =
            write(
                directory.resolve("alone.rialto.yaml"),
                "rialto: \"1.0.0\"\ninfo: {name: a, version: 1.0.0}\ntypes: {}\n",
            )

        // expect
        assertThatThrownBy { Pipeline.fabrio(options).run(contract) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Options for shipmnt, which the contract has no API source for; its API sources: none")
    }

    @Test
    fun `an exported class without a package is rejected`() {
        // given
        val index =
            write(directory.resolve("contract.jvm.json"), """{"types": {"Doc": {"class": "Doc"}}, "shapes": {}}""")
        val options: FabrioOptions = OPTIONS.copy(typeIndex = index)

        // expect
        assertThat(
            rejections(NOTE, "types:\n  Doc: {kind: value, properties: {id: {type: string}}}\n$MAPPINGS", options),
        ).containsExactly(
            "RIALTO-G006 Type Doc has the class Doc without a package, which generated code cannot name /types/Doc",
        )
    }

    @Test
    fun `a wire property that is not mapped, or is ignored, does not hide a package`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["name"], "properties": {
                  "name": {"type": "string"}, "dev": {"type": "string"}, "q": {"type": "string"}}}""",
                """
                types:
                  Item: {kind: value, properties: {name: {type: string}}}
                mappings:
                  - {source: api#/components/schemas/Item, target: Item, direction: toTarget, ignore: [q]}
                """,
                listOf("api.model.Item(\"n\").toItem()"),
            )

        // then
        assertThat(outcomes).containsExactly("Item(name=n)")
    }

    @Test
    fun `a discriminator, or a property of a variant on the wire, does not hide a package`() {
        // when
        val outcomes =
            outcomes(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                    "discriminator": {"propertyName": "dev", "mapping": {"dot": "#/components/schemas/Dot",
                      "box": "#/components/schemas/Box"}}},
                  "Dot": {"type": "object", "required": ["dev"], "properties": {
                    "dev": {"type": "string"}, "q": {"type": "string"}}},
                  "Box": {"type": "object", "required": ["dev", "size"], "properties": {
                    "dev": {"type": "string"}, "size": {"type": "string", "format": "uuid"}}}""",
                """
                types:
                  Dot: {kind: value, properties: {}}
                  Box: {kind: value, properties: {size: {type: string}}}
                  Shape: {kind: union, discriminator: dev, variants: {dot: Dot, box: Box}}
                mappings:
                  - source: api#/components/schemas/Shape
                    target: Shape
                    direction: both
                    variants: {dot: dot, box: box}
                  - {source: api#/components/schemas/Dot, target: Dot, direction: both, ignore: [q]}
                  - {source: api#/components/schemas/Box, target: Box, direction: both}
                """,
                listOf(
                    "(api.model.Dot(\"dot\") as api.model.Shape).toShape()",
                    "(q.Box(java.util.UUID(0, 1).toString()) as q.Shape).toShape()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Dot", "Box(dev=box, size=00000000-0000-0000-0000-000000000001)")
    }

    // The constant of the discriminator is a property of the class, though no field of the mapping.
    @Test
    fun `a discriminator of the domain that the wire does not have does not hide a package`() {
        // when
        val outcomes =
            outcomes(
                """"Dot": {"type": "object", "required": ["size"], "properties": {
                  "size": {"type": "string", "format": "uuid"}}}""",
                """
                types:
                  Dot: {kind: value, properties: {size: {type: string}}}
                  Box: {kind: value, properties: {}}
                  Shape: {kind: union, discriminator: dev, variants: {dot: Dot, box: Box}}
                mappings:
                  - {source: Dot, target: api#/components/schemas/Dot, direction: toTarget}
                """,
                listOf("q.Dot(java.util.UUID(0, 1).toString()).toDot()"),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(size=00000000-0000-0000-0000-000000000001)")
    }

    @Test
    fun `a domain package named after the parameter of a union mapper is not hidden by it`() {
        // given
        val references = listOf("Dot", "Box").joinToString { $$"""{"$ref": "#/components/schemas/$$it"}""" }
        val build =
            Build(
                """
                "Shape": {"oneOf": [$references], "discriminator": {"propertyName": "kind", "mapping": {
                  "dot": "#/components/schemas/Dot", "box": "#/components/schemas/Box"}}},
                "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
                "Box": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}}
                """,
                """
                types:
                  Dot: {kind: value, properties: {size: {type: string}}}
                  Box: {kind: value, properties: {}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}
                mappings:
                  - source: api#/components/schemas/Shape
                    target: Shape
                    direction: toTarget
                    variants: {dot: dot, box: box}
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: toTarget
                    properties: {size: {custom: true}}
                  - {source: api#/components/schemas/Box, target: Box, direction: toTarget}
                """,
                options = OPTIONS.copy(domainPackage = "mapping"),
            )
        val custom = "object : ShapeMapping { override fun sizeToTarget(source: api.model.Dot): String = \"1\" }"

        // when
        val outcomes =
            outcomes(
                build,
                listOf(
                    "(api.model.Dot(\"dot\") as api.model.Shape).toShape($custom)",
                    "(api.model.Box(\"box\") as api.model.Shape).toShape($custom)",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Dot(size=1)", "Box")
    }

    @ParameterizedTest
    @ValueSource(strings = ["index", "index2", "key3", "index4"])
    fun `a package named after the index or key of a nested collection is not hidden by it`(root: String) {
        // given
        val state = """{"type": "string", "enum": ["A", "B"]}"""
        val lists = """{"type": "array", "items": {"type": "array", "items": $state}}"""
        val maps = """{"type": "object", "additionalProperties": $lists}"""
        val build =
            Build(
                """"Item": {"type": "object", "required": ["state"], "properties": {
                  "state": {"type": "array", "items": {"type": "array", "items": $maps}}}}""",
                """
                types:
                  Item: {kind: value, properties: {state: {type: json}}}
                mappings:
                  - {source: api#/components/schemas/Item, target: Item, direction: both}
                """,
                options = OPTIONS.copy(api = ApiOptions("$root.api", "$root.model")),
            )

        // when
        val outcomes =
            outcomes(
                build,
                listOf("q.Item(listOf(listOf(mapOf(\"k\" to listOf(listOf(\"A\", \"B\")))))).toItem()"),
            )

        // then
        assertThat(outcomes).containsExactly("Item(state=[[{k=[[A, B]]}]])")
    }

    @ParameterizedTest
    @ValueSource(strings = ["index2", "key3"])
    fun `a property with the name of an import alias does not hide the class of that import`(root: String) {
        // given
        val alias = "${root}_model_Item_StateEnum"
        val build =
            Build(
                """"Item": {"type": "object", "required": ["state"], "properties": {
                  "state": {"type": "string", "enum": ["A", "B"]}}}""",
                """
                types:
                  Status: {kind: enum, members: [first, second]}
                  Item: {kind: value, properties: {state: {type: Status}, $alias: {type: string, nullable: true}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties: {state: {members: {A: first, B: second}}}
                """,
                options = OPTIONS.copy(api = ApiOptions("$root.api", "$root.model")),
            )

        // expect
        assertThat(outcomes(build, listOf("q.Item(q.Status.Second, null).toItem()"))).containsExactly("Item(state=B)")
    }

    @Test
    fun `an empty enum value has a constant of its own`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["state"], "properties": {
                  "state": {"type": "string", "enum": ["", "B"]}}}""",
                """
                types:
                  Status: {kind: enum, members: [none, b]}
                  Item: {kind: value, properties: {state: {type: Status}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties: {state: {members: {'': none, B: b}}}
                """,
                listOf(
                    "q.Item(q.Status.None).toItem()",
                    "\"<\" + q.Item(q.Status.None).toItem().state!!.value + \">\"",
                    "q.Item(q.Status.None).toItem().toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Item(state=_)", "<>", "Item(state=None)")
    }

    private companion object {
        const val NOTE = """"Doc": {"type": "object", "required": ["id"], "properties": {"id": {"type": "string"}}}"""

        const val MAPPINGS = "mappings:\n  - {source: api#/components/schemas/Doc, target: Doc, direction: both}"
    }
}
