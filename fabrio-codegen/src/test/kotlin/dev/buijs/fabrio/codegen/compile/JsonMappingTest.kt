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
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * Tests that a value without a type on the wire is checked where it is read (M3.13, M4.4).
 *
 * A check at the place where the value is used would be too late.
 */
class JsonMappingTest : CompileFixture() {
    @Test
    fun `a list, set or map without a type is checked element by element and key by key`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["list", "set", "map"], "properties": {
                  "list": {}, "set": {}, "map": {}}}""",
                """
                types:
                  Doc:
                    kind: value
                    properties:
                      list: {type: "list<string>"}
                      set: {type: "set<string?>"}
                      map: {type: "map<int32, boolean?>"}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: both
                    properties:
                      list: {source: list}
                      set: {source: set}
                      map: {source: map}
                """,
                listOf(
                    doc("listOf(\"a\")", "listOf(\"b\", null)", "mapOf(\"1\" to true, \"2\" to null)"),
                    doc("listOf(\"a\", 123)", "listOf(\"b\")", "mapOf(\"1\" to true)"),
                    doc("listOf(\"a\", null)", "listOf(\"b\")", "mapOf(\"1\" to true)"),
                    doc("listOf(\"a\")", "listOf(\"b\", 5)", "mapOf(\"1\" to true)"),
                    doc("listOf(\"a\")", "listOf(\"b\", \"b\")", "mapOf(\"1\" to true)"),
                    doc("listOf(\"a\")", "listOf(\"b\")", "mapOf(\"1\" to 3)"),
                    doc("listOf(\"a\")", "listOf(\"b\")", "mapOf(1 to true)"),
                    doc("\"a\"", "listOf(\"b\")", "mapOf(\"1\" to true)"),
                    doc("listOf(\"a\")", "listOf(\"b\")", "listOf(1)"),
                    "q.Doc(listOf(\"a\"), setOf(\"b\", null), mapOf(1 to true)).toDoc()",
                ),
            )

        // then
        fun fails(at: String) = "MappingException: Doc.$at (mapping Doc -> Doc, toTarget)"
        assertThat(outcomes).containsExactly(
            "Doc(list=[a], set=[b, null], map={1=true, 2=null})",
            fails("list[1]"),
            fails("list[1]"),
            fails("set[1]"),
            fails("set"),
            fails("map[1]"),
            fails("map[1]"),
            fails("list"),
            fails("map"),
            "Doc(list=[a], set=[b, null], map={1=true})",
        )
    }

    @Test
    fun `a converter of each element holds for json and for a wire property without a type, in both directions`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["tags", "named", "list", "set", "map"], "properties": {
                  "tags": {"type": "array", "items": {"type": "string"}},
                  "named": {"type": "object", "additionalProperties": {"type": "string"}},
                  "list": {"type": "array", "items": {}}, "set": {}, "map": {}}}""",
                """
                types:
                  Item:
                    kind: value
                    properties:
                      tags: {type: "list<json>"}
                      named: {type: "map<string, json>"}
                      list: {type: "list<int32>"}
                      set: {type: "set<int32>"}
                      map: {type: "map<int32, int32>"}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      tags: {source: tags, converter: {toTarget: q.Parse, toSource: q.Format, scope: element}}
                      named: {source: named, converter: {toTarget: q.Parse, toSource: q.Format}}
                      list: {source: list, converter: {toTarget: q.Read, toSource: q.Write}}
                      set: {source: set, converter: {toTarget: q.Read, toSource: q.Write}}
                      map: {source: map, converter: {toTarget: q.Read, toSource: q.Write}}
                """,
                listOf(
                    "api.model.Item(listOf(\"23\"), mapOf(\"a\" to \"4\"), listOf(\"n5\"), listOf(\"n6\"), " +
                        "mapOf(\"7\" to \"n8\")).toItem()" +
                        ".run { listOf(tags.single() is Int, named[\"a\"] is Int, list, set, map) }",
                    "q.Item(listOf(23), mapOf(\"a\" to 4), listOf(5), setOf(6), mapOf(7 to 8)).toItem()",
                ),
                authored =
                    """
                    object Parse { fun convert(value: String): Any = value.toInt() }

                    object Format { fun convert(value: Any): String = value.toString() }

                    object Read { fun convert(value: Any): Int = value.toString().removePrefix("n").toInt() }

                    object Write { fun convert(value: Int): Any = "n" + value }
                    """.trimIndent(),
            )

        // then
        assertThat(outcomes).containsExactly(
            "[true, true, [5], [6], {7=8}]",
            "Item(tags=[23], named={a=4}, list=[n5], set=[n6], map={7=n8})",
        )
    }

    @Test
    fun `a converter between a list and one value on the wire takes each as a whole`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["tags"], "properties": {"tags": {"type": "string"}}}""",
                """
                types:
                  Item: {kind: value, properties: {tags: {type: "list<string>"}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      tags: {source: tags, converter: {toTarget: q.Split, toSource: q.Join}}
                """,
                listOf("api.model.Item(\"a,b\").toItem()", "q.Item(listOf(\"a\", \"b\")).toItem()"),
                authored =
                    """
                    object Split { fun convert(value: String): List<String> = value.split(",") }

                    object Join { fun convert(value: List<String>): String = value.joinToString(",") }
                    """.trimIndent(),
            )

        // then
        assertThat(outcomes).containsExactly("Item(tags=[a, b])", "Item(tags=a,b)")
    }

    @Test
    fun `a value class and the keys of a map are their text on a wire without a type`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["code", "codes", "named"], "properties": {
                  "code": {}, "codes": {}, "named": {}}}""",
                """
                types:
                  Status: {kind: enum, members: [in-review]}
                  Code: {kind: value, wraps: string}
                  Item:
                    kind: value
                    properties:
                      code: {type: Code}
                      codes: {type: "list<Code>"}
                      named: {type: "map<Status, string>"}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      code: {source: code}
                      codes: {source: codes}
                      named: {source: named}
                """,
                listOf(
                    "q.Item(q.Code(\"a\"), listOf(q.Code(\"b\")), mapOf(q.Status.InReview to \"c\")).toItem()",
                    "api.model.Item(\"a\", listOf(\"b\"), mapOf(\"in-review\" to \"c\")).toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Item(code=a, codes=[b], named={in-review=c})",
            "Item(code=Code(value=a), codes=[Code(value=b)], named={InReview=c})",
        )
    }

    @TestFactory
    fun `a converter of each element between a list and a map is rejected, declared or by default`(): List<DynamicTest> =
        listOf("by default" to "", "declared" to ", scope: element").flatMap { (name, scope) ->
            listOf(
                Triple(MAP, "list<string>", perElement("a map", "a list")),
                Triple(MAP, "set<string>", perElement("a map", "a list")),
                Triple(LIST, "map<string, string>", perElement("a list", "a map")),
            ).map { (wire, type, rejection) ->
                dynamicTest("$type, $name") {
                    assertThat(rejections(tags(wire), converted(type, scope))).containsExactly(rejection)
                }
            }
        }

    @TestFactory
    fun `a converter of each element is rejected where a side has one value, or both take any`(): List<DynamicTest> =
        listOf(
            Triple(TEXT, "list<string>", "one value" to "a list"),
            Triple(LIST, "string", "a list" to "one value"),
            Triple(TEXT, "string", "one value" to "one value"),
            Triple("{}", "json", "any value" to "any value"),
        ).map { (schema, type, sides) ->
            val (wire, domain) = sides
            dynamicTest("$wire on the wire, $domain in the domain") {
                assertThat(rejections(tags(schema), converted(type, ", scope: element")))
                    .containsExactly(perElement(wire, domain))
            }
        }

    @Test
    fun `a converter of the whole value takes a list to a map, and a list to text, in both directions`() {
        // when
        val mapped =
            outcomes(
                tags(MAP),
                converted("list<string>", ", scope: whole"),
                listOf("api.model.Item(mapOf(\"a\" to \"1\")).toItem()", "q.Item(listOf(\"a:1\")).toItem()"),
                authored =
                    """
                    object Parse { fun convert(value: Map<String, String>) = value.map { (key, it) -> key + ":" + it } }

                    object Format { fun convert(value: List<String>) = value.associate { it.first().toString() to it.drop(2) } }
                    """.trimIndent(),
            )
        val joined =
            outcomes(
                tags(TEXT),
                converted("list<string>", ", scope: whole"),
                listOf("api.model.Item(\"a,b\").toItem()", "q.Item(listOf(\"a\", \"b\")).toItem()"),
                authored =
                    """
                    object Parse { fun convert(value: String): List<String> = value.split(",") }

                    object Format { fun convert(value: List<String>): String = "joined:" + value.joinToString(",") }
                    """.trimIndent(),
            )

        // then
        assertThat(mapped).containsExactly("Item(tags=[a:1])", "Item(tags={a=1})")
        assertThat(joined).containsExactly("Item(tags=[a, b])", "Item(tags=joined:a,b)")
    }

    @Test
    fun `a converter of json takes each element of a list or map on the wire only when its scope says so`() {
        // given
        val each =
            """
            object Parse { fun convert(value: String): Any = value.toInt() }

            object Format { fun convert(value: Any): String = "n" + value }
            """.trimIndent()
        val whole =
            """
            object Parse { fun convert(value: List<String>): Any = value.size }

            object Format { fun convert(value: Any): List<String> = listOf("n" + value) }
            """.trimIndent()

        // when
        val listed =
            outcomes(
                tags(LIST),
                converted("json", ", scope: element"),
                listOf("api.model.Item(listOf(\"1\")).toItem()", "q.Item(listOf(1, 2)).toItem()"),
                each,
            )
        val named =
            outcomes(
                tags(MAP),
                converted("json", ", scope: element"),
                listOf("api.model.Item(mapOf(\"a\" to \"1\")).toItem()", "q.Item(mapOf(\"a\" to 1)).toItem()"),
                each,
            )
        val once =
            outcomes(
                tags(LIST),
                converted("json", ""),
                listOf("api.model.Item(listOf(\"1\")).toItem()", "q.Item(1).toItem()"),
                whole,
            )

        // then
        assertThat(listed).containsExactly("Item(tags=[1])", "Item(tags=[n1, n2])")
        assertThat(named).containsExactly("Item(tags={a=1})", "Item(tags={a=n1})")
        assertThat(once).containsExactly("Item(tags=1)", "Item(tags=[n1])")
    }

    @Test
    fun `json holds a list or map of the wire at any depth, a failure naming the whole path`() {
        // given
        fun item(
            maps: String = "listOf()",
            lists: String = "listOf()",
            set: String = "setOf()",
            named: String = "mapOf()",
            one: String = "listOf<Any>()",
            states: String = "listOf()",
        ) = "q.Item($maps, $lists, $set, $named, $one, $states).toItem()"

        // when
        val outcomes =
            outcomes(
                NESTED,
                """
                types:
                  Item:
                    kind: value
                    properties:
                      maps: {type: "list<json>"}
                      lists: {type: "list<json>"}
                      set: {type: "set<json>"}
                      named: {type: "map<string, json>"}
                      one: {type: json}
                      states: {type: "list<json>"}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      maps: {source: maps}
                      lists: {source: lists}
                      set: {source: set}
                      named: {source: named}
                      one: {source: one}
                      states: {source: states}
                """,
                listOf(
                    "q.Item(listOf(mapOf(\"a\" to \"b\")), listOf(listOf(\"c\")), setOf(listOf(\"d\")), " +
                        "mapOf(\"k\" to mapOf(\"e\" to \"f\")), listOf(mapOf(\"g\" to listOf(\"h\"))), " +
                        "listOf(listOf(\"OK\"))).toItem().let { listOf(it, it.toItem()) }",
                    item(maps = "listOf(3)"),
                    item(maps = "listOf(mapOf(\"a\" to \"b\"), mapOf(\"a\" to 3))"),
                    item(maps = "listOf(mapOf(1 to \"b\"))"),
                    item(lists = "listOf(listOf(\"a\"), listOf(\"a\"), listOf(\"a\", 3))"),
                    item(set = "setOf(listOf(null))"),
                    item(named = "mapOf(\"k\" to mapOf(\"a\" to 3))"),
                    item(one = "listOf(mapOf(\"a\" to listOf(\"b\", 3)))"),
                    item(states = "listOf(listOf(\"WAIT\", \"no\"))"),
                ),
            )

        // then
        fun fails(at: String) = "MappingException: Item.$at (mapping Item -> Item, toDto)"
        assertThat(outcomes).containsExactly(
            "[Item(maps=[{a=b}], lists=[[c]], set=[[d]], named={k={e=f}}, one=[{g=[h]}], states=[[OK]]), " +
                "Item(maps=[{a=b}], lists=[[c]], set=[[d]], named={k={e=f}}, one=[{g=[h]}], states=[[OK]])]",
            fails("maps[0]"),
            fails("maps[1][a]"),
            fails("maps[0][1]"),
            fails("lists[2][1]"),
            fails("set[0][0]"),
            fails("named[k][a]"),
            fails("one[0][a][1]"),
            fails("states[0][1]") + ": unknown enum member",
        )
    }

    @Test
    fun `a value class of json holds a model of the wire as json does, itself and in a list`() {
        // given
        val child = """{"${'$'}ref": "#/components/schemas/Child"}"""

        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["plain", "one", "each"], "properties": {
                  "plain": $child, "one": $child, "each": {"type": "array", "items": $child}}},
                  "Child": {"type": "object", "required": ["n"], "properties": {"n": $TEXT}}""",
                """
                types:
                  Data: {kind: value, wraps: json}
                  Item:
                    kind: value
                    properties:
                      plain: {type: json}
                      one: {type: Data}
                      each: {type: "list<Data>"}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      plain: {source: plain}
                      one: {source: one}
                      each: {source: each}
                """,
                listOf(
                    "api.model.Child(\"1\").let { api.model.Item(it, it, listOf(it)) }.toItem()",
                    "api.model.Child(\"1\").let { q.Item(it, q.Data(it), listOf(q.Data(it))) }.toItem()",
                    "api.model.Child(\"1\").let { q.Item(it, q.Data(it), listOf(q.Data(it), q.Data(3))) }.toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Item(plain=Child(n=1), one=Data(value=Child(n=1)), each=[Data(value=Child(n=1))])",
            "Item(plain=Child(n=1), one=Child(n=1), each=[Child(n=1)])",
            "MappingException: Item.each[1] (mapping Item -> Item, toDto)",
        )
    }

    private fun tags(schema: String) =
        """"Item": {"type": "object", "required": ["tags"], "properties": {"tags": $schema}}"""

    private fun converted(
        type: String,
        scope: String,
    ) = """
        types:
          Item: {kind: value, properties: {tags: {type: "$type"}}}
        mappings:
          - source: api#/components/schemas/Item
            target: Item
            direction: both
            properties: {tags: {source: tags, converter: {toTarget: q.Parse, toSource: q.Format$scope}}}
        """

    /** Returns the rejection of a converter that is called per element, for what the [wire] and the [domain] have. */
    private fun perElement(
        wire: String,
        domain: String,
    ) = "RIALTO-G009 Mapping api#/components/schemas/Item to Item converts `tags` per element, but the wire has " +
        "$wire and the domain $domain: only `scope: whole` converts it (M3.9) /mappings/0"

    private fun doc(
        list: String,
        set: String,
        map: String,
    ) = "api.model.Doc($list, $set, $map).toDoc()"

    private companion object {
        const val TEXT = """{"type": "string"}"""
        const val LIST = """{"type": "array", "items": $TEXT}"""
        const val MAP = """{"type": "object", "additionalProperties": $TEXT}"""

        /** The model `Item`, whose properties each hold a list or map inside another list or map. */
        const val NESTED =
            """"Item": {"type": "object", "required": ["maps", "lists", "set", "named", "one", "states"], "properties": {
              "maps": {"type": "array", "items": $MAP},
              "lists": {"type": "array", "items": $LIST},
              "set": {"type": "array", "items": $LIST},
              "named": {"type": "object", "additionalProperties": $MAP},
              "one": {"type": "array", "items": {"type": "object", "additionalProperties": $LIST}},
              "states": {"type": "array", "items": {
                "type": "array", "items": {"type": "string", "enum": ["WAIT", "OK"]}}}}}"""
    }
}
