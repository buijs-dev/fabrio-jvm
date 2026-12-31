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
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import java.time.Duration

/** Tests that a value object, projection or variant of a union gets the values of its mapping (M2.3, M3.10). */
class ValueMappingTest : CompileFixture() {
    @Test
    fun `a projection property may be null when a step of its path may be, also an element of a list or set`() {
        // when
        val outcomes =
            outcomes(
                """"View": {"type": "object", "required": ["name"], "properties": {
                  "name": {"type": "string"}, "city": {"type": ["string", "null"], "format": "date-time"},
                  "stop": {"type": ["string", "null"]}}}""",
                """
                types:
                  Addr: {kind: value, properties: {at: {type: instant}}}
                  Stop: {kind: value, properties: {name: {type: string}}}
                  Trip:
                    kind: value
                    properties:
                      name: {type: string}
                      addr: {type: Addr, nullable: true}
                      stops: {type: "list<Stop?>"}
                      ends: {type: "set<Stop>"}
                  View:
                    kind: projection
                    source: Trip
                    properties: {name: ends.name, city: addr.at, stop: stops.name}
                mappings:
                  - source: api#/components/schemas/View
                    target: View
                    direction: both
                    properties:
                      name: {source: name}
                      city: {source: city}
                      stop: {source: stop}
                """,
                listOf(
                    "api.model.View(\"n\", Presence.of(null), Presence.absent()).toView()",
                    "q.View(\"n\", null, null).toView().run { listOf(name, city.get(), stop.get()) }",
                    "q.View(\"n\", java.time.Instant.EPOCH, \"s\").toView().run { listOf(city.get(), stop.get()) }",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "View(name=n, city=null, stop=null)",
            "[n, null, null]",
            "[1970-01-01T00:00Z, s]",
        )
    }

    @Test
    fun `a projection keeps the constraints of the properties of its source`() {
        // when
        val outcomes =
            outcomes(
                """"View": {"type": "object", "required": ["label"], "properties": {
                  "label": {"type": "string"}, "code": {"type": ["string", "null"]}}}""",
                """
                types:
                  Code: {kind: value, wraps: string}
                  Item:
                    kind: value
                    properties:
                      name: {type: string, minLength: 3, pattern: "^[a-z]+$"}
                      code: {type: Code, maxLength: 2}
                  Box: {kind: value, properties: {item: {type: Item, nullable: true}, name: {type: string, minLength: 3}}}
                  View: {kind: projection, source: Box, properties: {label: name, code: item.code}}
                mappings:
                  - source: api#/components/schemas/View
                    target: View
                    direction: both
                    properties:
                      label: {source: label}
                      code: {source: code}
                """,
                listOf(
                    "api.model.View(\"abc\").toView()",
                    "api.model.View(\"a\").toView()",
                    "api.model.View(\"abc\", Presence.of(\"long\")).toView()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "View(label=abc, code=null)",
            "ValidationException: Invalid value: label: minLength",
            "ValidationException: Invalid value: code: maxLength",
        )
    }

    @Test
    fun `a field the wire lacks is null, and one with a source of its own takes that rather than its namesake`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["name", "alias"], "properties": {
                  "name": {"type": "string"}, "alias": {"type": "string"}}}""",
                """
                types:
                  Doc: {kind: value, properties: {name: {type: string}, note: {type: string, nullable: true}}}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: toTarget
                    properties:
                      name: {source: alias}
                    ignore: [name, note]
                """,
                listOf("api.model.Doc(\"wrong\", \"right\").toDoc()"),
            )

        // then
        assertThat(outcomes).containsExactly("Doc(name=right, note=null)")
    }

    @Test
    fun `a model maps through a converter or as json without a mapping of its own, and to two fields from one`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["addr", "raw", "name"], "properties": {
                    "addr": {"${'$'}ref": "#/components/schemas/Addr"}, "raw": {"${'$'}ref": "#/components/schemas/Addr"},
                    "name": {"type": "string"}}},
                  "Addr": {"type": "object", "required": ["city"], "properties": {"city": {"type": "string"}}}""",
                """
                types:
                  Doc:
                    kind: value
                    properties:
                      addr: {type: string}
                      raw: {type: json}
                      name: {type: string}
                      alias: {type: string}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: toTarget
                    properties:
                      addr: {source: addr, converter: {toTarget: q.City}}
                      raw: {source: raw}
                      name: {source: name}
                      alias: {source: name}
                """,
                listOf("api.model.Doc(api.model.Addr(\"x\"), api.model.Addr(\"y\"), \"n\").toDoc()"),
                authored = "object City { fun convert(value: api.model.Addr): String = value.city.toString() }",
            )

        // then
        assertThat(outcomes).containsExactly("Doc(addr=x, raw=Addr(city=y), name=n, alias=n)")
    }

    @Test
    fun `a variant with an enum of one value as its discriminator has its constant`() {
        // when
        val outcomes =
            outcomes(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                      "big-box": "#/components/schemas/Box"}}},
                  "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string", "enum": ["dot"]}}},
                  "Box": {"type": "object", "required": ["kind"], "properties": {
                    "kind": {"type": "string", "enum": ["big-box"]}}}""",
                """
                types:
                  Dot: {kind: value, properties: {}}
                  Box: {kind: value, properties: {}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}
                mappings:
                  - {source: api#/components/schemas/Shape, target: Shape, direction: both, variants: {dot: dot, big-box: box}}
                  - {source: api#/components/schemas/Dot, target: Dot, direction: both}
                  - {source: api#/components/schemas/Box, target: Box, direction: both}
                """,
                listOf("(q.Box as q.Shape).toShape()", "(q.Dot as q.Shape).toShape()"),
            )

        // then
        assertThat(outcomes).containsExactly("Box(kind=BIG_BOX)", "Dot(kind=DOT)")
    }

    @Test
    fun `a generated variant that declares its discriminator does not have it, and writes its value to the wire`() {
        // when
        val outcomes =
            outcomes(
                SHAPES,
                """
                types:
                  Dot: {kind: value, properties: {kind: {type: string}}}
                  Box: {kind: value, properties: {kind: {type: string}, size: {type: int32}}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, "box${'$'}1": Box}}
                mappings:
                  - {source: api#/components/schemas/Shape, target: Shape, direction: both, variants: {dot: dot, "b${'$'}x": "box${'$'}1"}}
                  - {source: api#/components/schemas/Dot, target: Dot, direction: both}
                  - source: api#/components/schemas/Box
                    target: Box
                    direction: both
                    properties:
                      size: {source: size}
                """,
                listOf(
                    "(api.model.Box(\"any\", 3) as api.model.Shape).toShape()",
                    "(api.model.Dot(\"any\") as api.model.Shape).toShape()",
                    "(q.Box(3) as q.Shape).toShape()",
                    "(q.Dot as q.Shape).toShape()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Box(size=3)", "Dot", "Box(kind=b${'$'}x, size=3)", "Dot(kind=dot)")
    }

    @Test
    fun `a union maps by the schema its field has, when it maps to more than one, also in a list`() {
        // when
        val outcomes =
            outcomes(
                """"H1": {"type": "object", "required": ["shape"], "properties": {
                    "shape": {"${'$'}ref": "#/components/schemas/Shape"}}},
                  "H2": {"type": "object", "required": ["shapes"], "properties": {
                    "shapes": {"type": "array", "items": {"${'$'}ref": "#/components/schemas/Detail"}}}},
                  "Detail": {"oneOf": [{"${'$'}ref": "#/components/schemas/DotDetail"}, {"${'$'}ref": "#/components/schemas/Pin"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/DotDetail",
                      "pin": "#/components/schemas/Pin"}}},
                  "Pin": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
                  "DotDetail": {"type": "object", "required": ["kind", "size"], "properties": {
                    "kind": {"type": "string"}, "size": {"type": "integer"}}},
                  "Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Pin"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                      "pin": "#/components/schemas/Pin"}}},
                  "Dot": {"type": "object", "required": ["kind", "size"], "properties": {
                    "kind": {"type": "string"}, "size": {"type": "integer"}}}""",
                """
                types:
                  Dot: {kind: value, properties: {size: {type: int64}}}
                  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, pin: Pin}}
                  Pin: {kind: value, properties: {}}
                  H1: {kind: value, properties: {shape: {type: Shape}}}
                  H2: {kind: value, properties: {shapes: {type: "list<Shape>"}}}
                mappings:
                  - source: api#/components/schemas/H1
                    target: H1
                    direction: both
                    properties:
                      shape: {source: shape}
                  - source: api#/components/schemas/H2
                    target: H2
                    direction: both
                    properties:
                      shapes: {source: shapes}
                  - {source: api#/components/schemas/Shape, target: Shape, direction: both, variants: {dot: dot, pin: pin}}
                  - source: api#/components/schemas/Dot
                    target: Dot
                    direction: both
                    properties:
                      size: {source: size}
                  - {source: api#/components/schemas/Detail, target: Shape, direction: both, variants: {dot: dot, pin: pin}}
                  - source: api#/components/schemas/DotDetail
                    target: Dot
                    direction: both
                    properties:
                      size: {source: size}
                  - {source: api#/components/schemas/Pin, target: Pin, direction: both}
                """,
                listOf(
                    "api.model.H1(api.model.Dot(\"dot\", 1)).toH1()",
                    "api.model.H2(listOf(api.model.DotDetail(\"dot\", 2))).toH2()",
                    "q.H1(q.Dot(1)).toH1()",
                    "q.H2(listOf(q.Dot(2))).toH2()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "H1(shape=Dot(size=1))",
            "H2(shapes=[Dot(size=2)])",
            "H1(shape=Dot(kind=dot, size=1))",
            "H2(shapes=[DotDetail(kind=dot, size=2)])",
        )
    }

    @Test
    fun `an entity on the wire that Fabrio does not map in the direction of its parent is rejected, not a crash`() {
        // given
        val schemas =
            """"Person": {"type": "object", "required": ["id"], "properties": {
                "id": {"type": "string", "format": "uuid"}}},
              "Item": {"type": "object", "required": ["owner"], "properties": {
                "owner": {"${'$'}ref": "#/components/schemas/Person"}}}"""

        fun sections(
            owner: String,
            direction: String,
        ) = """
            types:
              Person: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
              Item: {kind: value, properties: {owner: {type: Person$owner}}}
            mappings:
              - {source: api#/components/schemas/Item, target: Item, direction: $direction, properties: {owner: {source: owner}}}
              - {source: api#/components/schemas/Person, target: Person, direction: $direction, properties: {id: {source: id}}}
            """

        fun rejected(
            direction: String,
            domainClass: String,
            side: String,
        ) = "RIALTO-G010 Item.owner (mapping $direction) holds the model Person, which Fabrio does not map with " +
            "$domainClass toward the $side yet /mappings/0"

        // expect: an entity toward the domain, and one of which the domain holds the identity in either direction
        val toDomain = "Item -> Item, toTarget"
        assertThat(rejections(schemas, sections("", "toTarget")))
            .containsExactly(rejected(toDomain, "q.Person", "domain"))
        assertThat(rejections(schemas, sections(", relation: reference", "both"))).containsExactly(
            rejected("Item -> Item, toDto", "java.util.UUID", "wire"),
            rejected(toDomain, "java.util.UUID", "domain"),
        )
    }

    @Test
    fun `a long chain of projections takes no more time per projection`() {
        // given
        val chain =
            (1..60).joinToString("\n") { "  P$it: {kind: projection, source: P${it - 1}, properties: [a]}" }

        // expect: twice the work per projection would never end
        assertTimeoutPreemptively(Duration.ofSeconds(30)) {
            val result = generate(Build("", "types:\n  P0: {kind: value, properties: {a: {type: string}}}\n$chain"))
            assertThat(result.diagnostics).isEmpty()
        }
    }

    @Test
    fun `models that hold each other map, and are rejected when one has a mapping of the application`() {
        // given
        val schemas =
            """"Author": {"type": "object", "required": ["name"], "properties": {
                "name": {"type": "string"}, "book": {"${'$'}ref": "#/components/schemas/Book"}}},
              "Book": {"type": "object", "required": ["title"], "properties": {
                "title": {"type": "string"}, "author": {"${'$'}ref": "#/components/schemas/Author"}}},
              "Shop": {"type": "object", "required": ["book"], "properties": {
                "book": {"${'$'}ref": "#/components/schemas/Book"}}}"""

        fun sections(custom: Boolean) =
            """
            types:
              Author: {kind: value, properties: {name: {type: string}, book: {type: Book, nullable: true}}}
              Book: {kind: value, properties: {title: {type: string}, author: {type: Author, nullable: true}}}
              Shop: {kind: value, properties: {book: {type: Book}}}
            mappings:
              - source: api#/components/schemas/Shop
                target: Shop
                direction: both
                properties:
                  book: {source: book}
              - {source: api#/components/schemas/Author, target: Author, direction: both, properties: {name: {custom: $custom}, book: {source: book}}}
              - source: api#/components/schemas/Book
                target: Book
                direction: both
                properties:
                  title: {source: title}
                  author: {source: author}
            """

        // when
        val outcomes =
            outcomes(
                schemas,
                sections(custom = false).replace("custom: false", "source: name"),
                listOf("q.Author(\"a\", q.Book(\"b\", q.Author(\"c\", null))).toAuthor().toAuthor()"),
            )

        // then
        assertThat(outcomes).containsExactly("Author(name=a, book=Book(title=b, author=Author(name=c, book=null)))")
        assertThat(rejections(schemas, sections(custom = true))).containsExactly(
            "RIALTO-G011 The mappings of Author and Book hold each other, and one of them takes a mapping of its own " +
                "(`custom`, a replace or a list of identities): Fabrio does not generate that yet /mappings/1",
        )
    }

    private companion object {
        const val SHAPES = """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
              "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                "b${'$'}x": "#/components/schemas/Box"}}},
              "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
              "Box": {"type": "object", "required": ["kind", "size"], "properties": {
                "kind": {"type": "string"}, "size": {"type": "integer"}}}"""
    }
}
