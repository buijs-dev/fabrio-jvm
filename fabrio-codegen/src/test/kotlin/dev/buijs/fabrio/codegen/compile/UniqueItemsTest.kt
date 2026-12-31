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
 * Tests that two elements of a list are equal when their JSON is equal (D3.8).
 *
 * Two entities are equal when their identities are equal.
 */
class UniqueItemsTest : CompileFixture() {
    @Test
    fun `a value that holds itself, directly, in a collection or through another, compares as its JSON at any depth`() {
        // when
        val outcomes =
            outcomes(
                "",
                """
                types:
                  Node:
                    kind: value
                    properties:
                      amount: {type: decimal}
                      next: {type: Node, nullable: true}
                      kids: {type: "list<Node>"}
                      named: {type: "map<string, Node?>"}
                  Left: {kind: value, properties: {right: {type: Right, nullable: true}}}
                  Right: {kind: value, properties: {amount: {type: decimal}, left: {type: Left}}}
                  Bag:
                    kind: value
                    properties:
                      nodes: {type: "list<Node?>", uniqueItems: true}
                      lefts: {type: "list<Left>", uniqueItems: true}
                """,
                listOf(
                    bag("node(\"1\", node(\"1\", node(\"1\")))", "node(\"1\", node(\"1\", node(\"1.0\")))"),
                    bag("node(\"1\", node(\"1\", node(\"1\")))", "node(\"1\", node(\"1\", node(\"2\")))"),
                    bag("node(\"1\", kids = listOf(node(\"5\")))", "node(\"1\", kids = listOf(node(\"5.0\")))"),
                    bag(
                        "node(\"1\", named = mapOf(\"a\" to node(\"5\")))",
                        "node(\"1\", named = mapOf(\"a\" to node(\"5.0\")))",
                    ),
                    bag(
                        "node(\"1\", named = mapOf(\"a\" to node(\"5\")))",
                        "node(\"1\", named = mapOf(\"b\" to node(\"5.0\")))",
                    ),
                    bag("null", "null"),
                    "q.Bag(emptyList(), listOf(q.left(\"1\", \"2\"), q.left(\"1\", \"2.0\")))",
                    "q.Bag(emptyList(), listOf(q.left(\"1\", \"2\"), q.left(\"1\", \"3\"))).lefts.size",
                ),
                authored =
                    """
                    fun node(
                        amount: String,
                        next: Node? = null,
                        kids: List<Node> = emptyList(),
                        named: Map<String, Node?> = emptyMap(),
                    ) = Node(java.math.BigDecimal(amount), next, kids, named)

                    fun left(outer: String, inner: String) =
                        Left(Right(java.math.BigDecimal(outer), Left(Right(java.math.BigDecimal(inner), Left(null)))))
                    """.trimIndent(),
            )

        // then
        val nodes = "ValidationException: Invalid value: nodes: uniqueItems"
        assertThat(outcomes).containsExactly(
            nodes,
            "2",
            nodes,
            nodes,
            "2",
            nodes,
            "ValidationException: Invalid value: lefts: uniqueItems",
            "2",
        )
    }

    @Test
    fun `entities compare by all properties of their identity, each as its JSON`() {
        // when
        val outcomes =
            outcomes(
                "",
                """
                types:
                  Rate: {kind: value, wraps: decimal}
                  Person:
                    kind: entity
                    identity: [country, rate]
                    properties: {country: {type: string}, rate: {type: Rate}, label: {type: string}}
                  Price: {kind: entity, identity: [rate], properties: {rate: {type: Rate}, label: {type: string}}}
                  Team:
                    kind: entity
                    identity: [id]
                    properties:
                      id: {type: uuid}
                      people: {type: "list<Person>", relation: owned, uniqueItems: true}
                      maybe: {type: "list<Person?>", relation: owned, uniqueItems: true}
                      prices: {type: "list<Price>", relation: owned, uniqueItems: true}
                """,
                listOf(
                    "q.team(listOf(q.person(\"nl\", \"1\", \"a\"), q.person(\"nl\", \"1.0\", \"b\")))",
                    "q.team(listOf(q.person(\"nl\", \"1\", \"a\"), q.person(\"be\", \"1\", \"a\"))).people.size",
                    "q.team(maybe = listOf(q.person(\"nl\", \"1\", \"a\"), null)).maybe.size",
                    "q.team(prices = listOf(q.price(\"1\", \"a\"), q.price(\"1.0\", \"b\")))",
                ),
                authored =
                    """
                    fun person(country: String, rate: String, label: String) =
                        Person(country, Rate(java.math.BigDecimal(rate)), label)

                    fun price(rate: String, label: String) = Price(Rate(java.math.BigDecimal(rate)), label)

                    fun team(
                        people: List<Person> = emptyList(),
                        maybe: List<Person?> = emptyList(),
                        prices: List<Price> = emptyList(),
                    ) = Team(java.util.UUID(0, 0), people, maybe, prices)
                    """.trimIndent(),
            )

        // then
        assertThat(outcomes).containsExactly(
            "ValidationException: Invalid value: people: uniqueItems",
            "2",
            "2",
            "ValidationException: Invalid value: prices: uniqueItems",
        )
    }

    @Test
    fun `json and a float64 in a value object compare by the value of their numbers, at any depth`() {
        // when
        val outcomes =
            outcomes(
                "",
                """
                types:
                  Meta: {kind: value, properties: {data: {type: json}}}
                  Wrap: {kind: value, wraps: json}
                  Point: {kind: value, properties: {x: {type: float64}}}
                  Free: {kind: value, properties: {}}
                  Part: {kind: union, discriminator: kind, variants: {point: Point, free: Free}}
                  Holder: {kind: value, properties: {part: {type: Part}}}
                  Bag:
                    kind: value
                    properties:
                      metas: {type: "list<Meta>", uniqueItems: true}
                      wraps: {type: "list<Wrap>", uniqueItems: true}
                      points: {type: "list<Point>", uniqueItems: true}
                      holders: {type: "list<Holder>", uniqueItems: true}
                """,
                listOf(
                    "q.bag(metas = listOf(q.Meta(mapOf(\"p\" to q.one)), q.Meta(mapOf(\"p\" to q.oneToo))))",
                    "q.bag(metas = listOf(q.Meta(listOf(1, q.one)), q.Meta(listOf(1L, q.oneToo))))",
                    "q.bag(metas = listOf(q.Meta(mapOf(\"p\" to 1)), q.Meta(mapOf(\"p\" to 2)))).metas.size",
                    "q.bag(metas = listOf(q.Meta(listOf(1)), q.Meta(listOf(2)))).metas.size",
                    "q.bag(wraps = listOf(q.Wrap(1), q.Wrap(1.0)))",
                    "q.bag(points = listOf(q.Point(0.0), q.Point(-0.0)))",
                    "q.bag(points = listOf(q.Point(0.0), q.Point(0.5))).points.size",
                    "q.bag(holders = listOf(q.Holder(q.Point(1.0)), q.Holder(q.Point(1.0))))",
                    "q.bag(holders = listOf(q.Holder(q.Point(1.0)), q.Holder(q.Free))).holders.size",
                ),
                authored =
                    """
                    val one = java.math.BigDecimal("1")

                    val oneToo = java.math.BigDecimal("1.0")

                    fun bag(
                        metas: List<Meta> = emptyList(),
                        wraps: List<Wrap> = emptyList(),
                        points: List<Point> = emptyList(),
                        holders: List<Holder> = emptyList(),
                    ) = Bag(metas, wraps, points, holders)
                    """.trimIndent(),
            )

        // then
        fun fails(property: String) = "ValidationException: Invalid value: $property: uniqueItems"
        assertThat(outcomes).containsExactly(
            fails("metas"),
            fails("metas"),
            "2",
            "2",
            fails("wraps"),
            fails("points"),
            "2",
            fails("holders"),
            "2",
        )
    }

    @Test
    fun `a variant that declares its discriminator compares without it`() {
        // when
        val outcomes =
            outcomes(
                "",
                """
                types:
                  Price: {kind: value, properties: {kind: {type: string}, amount: {type: decimal}}}
                  Free: {kind: value, properties: {}}
                  Cost: {kind: union, discriminator: kind, variants: {price: Price, free: Free}}
                  Bag: {kind: value, properties: {prices: {type: "list<Price>", uniqueItems: true}}}
                """,
                listOf(
                    "q.Bag(listOf(q.price(\"1\"), q.price(\"1.0\")))",
                    "q.Bag(listOf(q.price(\"1\"), q.price(\"2\"))).prices.size",
                ),
                authored = "fun price(amount: String) = Price(java.math.BigDecimal(amount))",
            )

        // then
        assertThat(outcomes).containsExactly("ValidationException: Invalid value: prices: uniqueItems", "2")
    }

    private fun bag(
        first: String,
        second: String,
    ) = "q.Bag(listOf(${call(first)}, ${call(second)}), emptyList()).nodes.size"

    /** Returns [expression] with the package of the authored code before each call of `node`. */
    private fun call(expression: String) = expression.replace("node(", "q.node(")
}
