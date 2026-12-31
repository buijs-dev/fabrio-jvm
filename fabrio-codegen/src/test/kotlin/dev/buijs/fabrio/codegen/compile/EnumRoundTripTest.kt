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
 * Tests that an enum value survives the mapper in both directions (M3.5, M3.13).
 *
 * The name of the constant in the wire model makes no difference.
 */
class EnumRoundTripTest : CompileFixture() {
    @Test
    fun `a constant of the wire model differs from its value, in both directions`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["status"], "properties": {
                  "status": {"type": "string", "enum": ["draft", "in-review", "2nd"]}}}""",
                """
                types:
                  Status: {kind: enum, members: [draft, in-review, second]}
                  Doc: {kind: value, properties: {status: {type: Status}}}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: both
                    properties:
                      status: {source: status, members: {draft: draft, in-review: in-review, 2nd: second}}
                """,
                listOf(
                    "api.model.Doc.StatusEnum.entries.map { api.model.Doc(status = it).toDoc() }",
                    "q.Status.entries.map { q.Doc(it).toDoc().status!!.name }",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "[Doc(status=Draft), Doc(status=InReview), Doc(status=Second)]",
            "[DRAFT, IN_REVIEW, _2ND]",
        )
    }

    @Test
    fun `a fallback holds for a value outside equal names, of a closed enum and of text`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["closed", "open"], "properties": {
                  "closed": {"type": "string", "enum": ["draft", "done", "legacy"]},
                  "open": {"type": "string"}}}""",
                """
                types:
                  Status: {kind: enum, members: [draft, done]}
                  Doc: {kind: value, properties: {closed: {type: Status}, open: {type: Status}}}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: toTarget
                    properties:
                      closed: {source: closed, members: {draft: draft, done: done}, fallback: draft}
                      open: {source: open, members: {draft: draft, done: done}, fallback: draft}
                """,
                listOf(
                    "api.model.Doc(api.model.Doc.ClosedEnum.LEGACY, \"other\").toDoc()",
                    "api.model.Doc(api.model.Doc.ClosedEnum.DONE, \"done\").toDoc()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Doc(closed=Draft, open=Draft)", "Doc(closed=Done, open=Done)")
    }

    @Test
    fun `an enum of the wire maps to text by its members, also in a value class and a list`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["code", "wrapped", "codes"], "properties": {
                  "code": {"type": "string", "enum": ["a-1", "b"]},
                  "wrapped": {"type": "string", "enum": ["a-1", "b"]},
                  "codes": {"type": "array", "items": {"type": "string", "enum": ["a-1", "b"]}}}}""",
                """
                types:
                  Code: {kind: value, wraps: string}
                  Doc: {kind: value, properties: {code: {type: string}, wrapped: {type: Code}, codes: {type: "list<string>"}}}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: toTarget
                    properties:
                      code: {source: code, members: {a-1: one, b: two}}
                      wrapped: {source: wrapped, members: {a-1: a-1, b: b}}
                      codes: {source: codes, members: {a-1: a-1, b: b}}
                """,
                listOf(
                    "api.model.Doc(api.model.Doc.CodeEnum.A_1, api.model.Doc.WrappedEnum.A_1, listOf(api.model.Doc.CodesEnum.A_1)).toDoc()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("Doc(code=one, wrapped=Code(value=a-1), codes=[a-1])")
    }

    @Test
    fun `text and an extensible enum map to an enum of the wire, where another value falls back`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["code", "tag", "level"], "properties": {
                  "code": {"type": "string", "enum": ["a-1", "b"]},
                  "tag": {"type": "string", "enum": ["a-1", "b"]},
                  "level": {"type": "string", "enum": ["low", "other"]}}}""",
                """
                types:
                  Tag: {kind: enum, members: [one], extensible: true}
                  Level: {kind: enum, members: [low, high]}
                  Doc: {kind: value, properties: {code: {type: string}, tag: {type: Tag}, level: {type: Level}}}
                mappings:
                  - source: Doc
                    target: api#/components/schemas/Doc
                    direction: toTarget
                    properties:
                      code: {source: code, members: {one: a-1}, fallback: b}
                      tag: {source: tag, members: {one: a-1}, fallback: b}
                      level: {source: level, members: {low: low}, fallback: other}
                """,
                listOf(
                    "q.Doc(\"one\", q.Tag.of(\"one\"), q.Level.Low).toDoc().run { listOf(code, tag, level) }",
                    "q.Doc(\"two\", q.Tag.of(\"two\"), q.Level.High).toDoc().run { listOf(code, tag, level) }",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("[A_1, A_1, LOW]", "[B, B, OTHER]")
    }

    @Test
    fun `a number with an enum maps as the number`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["n", "size"], "properties": {
                  "n": {"type": "integer", "enum": [1, 2]}, "size": {"${'$'}ref": "#/components/schemas/Size"}}},
                  "Size": {"type": "integer", "format": "int32", "enum": [1, 2]}""",
                """
                types:
                  Doc: {kind: value, properties: {n: {type: int64}, size: {type: int32}}}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: both
                    properties:
                      n: {source: n}
                      size: {source: size}
                """,
                listOf("api.model.Doc(1L, 2).toDoc()", "q.Doc(1L, 2).toDoc()"),
            )

        // then
        assertThat(outcomes).containsExactly("Doc(n=1, size=2)", "Doc(n=1, size=2)")
    }

    @Test
    fun `an unknown value stays unknown, also one that is the name of a member in the contract`() {
        // when
        val outcomes =
            outcomes(
                """"Doc": {"type": "object", "required": ["tag"], "properties": {"tag": {"type": "string"}}}""",
                """
                types:
                  Tag: {kind: enum, members: [fresh, sold], extensible: true}
                  Doc: {kind: value, properties: {tag: {type: Tag}}}
                mappings:
                  - source: api#/components/schemas/Doc
                    target: Doc
                    direction: both
                    properties:
                      tag: {source: tag, members: {F: fresh, X: sold}, unknown: keep}
                """,
                listOf(
                    "listOf(\"F\", \"fresh\", \"new\").map { api.model.Doc(it).toDoc().tag }",
                    "listOf(\"F\", \"fresh\", \"X\", \"sold\", \"new\").map { api.model.Doc(it).toDoc().toDoc().tag }",
                    "q.Tag.of(\"fresh\")",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "[Fresh, Other(wire=fresh), Other(wire=new)]",
            "[F, fresh, X, sold, new]",
            "Fresh",
        )
    }

    @Test
    fun `two members of the domain toward one value of the wire both map, also with a fallback`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["state", "other", "states"], "properties": {
                  "state": {"type": "string"}, "other": {"type": "string"},
                  "states": {"type": "array", "items": {"type": "string", "enum": ["WAIT", "OK"]}}}}""",
                """
                types:
                  State: {kind: enum, members: [pending, queued, done]}
                  Item:
                    kind: value
                    properties: {state: {type: State}, other: {type: State}, states: {type: "list<State>"}}
                mappings:
                  - source: Item
                    target: api#/components/schemas/Item
                    direction: toTarget
                    properties:
                      state: {source: state, members: {pending: WAIT, queued: WAIT, done: OK}}
                      other: {source: other, members: {pending: WAIT, queued: WAIT}, fallback: OK}
                      states: {source: states, members: {pending: WAIT, queued: WAIT, done: OK}}
                """,
                listOf(
                    "q.State.entries.map { q.Item(it, it, listOf(it)).toItem() }" +
                        ".map { listOf(it.state, it.other, it.states) }",
                ),
            )

        // then
        assertThat(outcomes).containsExactly("[[WAIT, WAIT, [WAIT]], [WAIT, WAIT, [WAIT]], [OK, OK, [OK]]]")
    }

    @Test
    fun `an enum of the wire is the member it declares in json, itself, in a list and as a whole list or map`() {
        // given
        val state = """{"type": "string", "enum": ["WAIT", "OK"]}"""
        val states = """{"type": "array", "items": $state}"""

        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["one", "each", "all", "named"], "properties": {
                  "one": $state, "each": $states, "all": $states,
                  "named": {"type": "object", "additionalProperties": $state}}}""",
                """
                types:
                  Item:
                    kind: value
                    properties:
                      one: {type: json}
                      each: {type: "list<json>"}
                      all: {type: json}
                      named: {type: json}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      one: {source: one, members: {WAIT: queued, OK: ready}}
                      each: {source: each, members: {WAIT: queued, OK: ready}}
                      all: {source: all, members: {WAIT: queued, OK: ready}}
                      named: {source: named, members: {WAIT: queued, OK: ready}}
                """,
                listOf(
                    "api.model.Item(api.model.Item.OneEnum.WAIT, listOf(api.model.Item.EachEnum.OK), " +
                        "listOf(api.model.Item.AllEnum.OK), mapOf(\"a\" to api.model.Item.NamedEnum.WAIT)).toItem()" +
                        ".let { listOf(it, it.one is String, it.each.single() is String) }",
                    "q.Item(\"queued\", listOf(\"ready\"), listOf(\"queued\"), mapOf(\"a\" to \"ready\")).toItem()",
                    "q.Item(\"WAIT\", listOf(), listOf<Any>(), mapOf<String, Any>()).toItem()",
                    "q.Item(\"queued\", listOf(\"ready\", 3), listOf<Any>(), mapOf<String, Any>()).toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "[Item(one=queued, each=[ready], all=[ready], named={a=queued}), true, true]",
            "Item(one=WAIT, each=[OK], all=[WAIT], named={a=OK})",
            "MappingException: Item.one (mapping Item -> Item, toDto): unknown enum member",
            "MappingException: Item.each[1] (mapping Item -> Item, toDto)",
        )
    }

    @Test
    fun `an enum of the domain is the value it declares on a wire without a type, with its fallback`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["state", "states"], "properties": {"state": {}, "states": {}}}""",
                """
                types:
                  Status: {kind: enum, members: [pending, done]}
                  Item: {kind: value, properties: {state: {type: Status}, states: {type: "list<Status>"}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      state: {source: state, members: {WAIT: pending, OK: done}, fallback: pending}
                      states: {source: states, members: {WAIT: pending, OK: done}, fallback: done}
                """,
                listOf(
                    "api.model.Item(\"WAIT\", listOf(\"WAIT\", \"OK\")).toItem()",
                    "api.model.Item(\"new\", listOf(\"new\")).toItem()",
                    "q.Item(q.Status.Pending, listOf(q.Status.Done)).toItem().let { listOf(it, it.state is String) }",
                    "api.model.Item(3, listOf<Any>()).toItem()",
                    "api.model.Item(\"OK\", listOf(\"OK\", 3)).toItem()",
                ),
            )

        // then: a value that is no text is malformed, and falls back to nothing (M3.4)
        assertThat(outcomes).containsExactly(
            "Item(state=Pending, states=[Pending, Done])",
            "Item(state=Pending, states=[Done])",
            "[Item(state=WAIT, states=[OK]), true]",
            "MappingException: Item.state (mapping Item -> Item, toTarget)",
            "MappingException: Item.states[1] (mapping Item -> Item, toTarget)",
        )
    }

    @Test
    fun `an extensible enum keeps an unknown value of a wire without a type, or only its fallback`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["tag"], "properties": {"tag": {}}},
                  "Fixed": {"type": "object", "required": ["tag"], "properties": {"tag": {}}},
                  "Sent": {"type": "object", "required": ["tag"], "properties": {"tag": {}}}""",
                """
                types:
                  Tag: {kind: enum, members: [fresh, sold], extensible: true}
                  Item: {kind: value, properties: {tag: {type: Tag}}}
                  Fixed: {kind: value, properties: {tag: {type: Tag}}}
                  Sent: {kind: value, properties: {tag: {type: Tag}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      tag: {source: tag, members: {F: fresh, X: sold}, unknown: keep}
                  - source: api#/components/schemas/Fixed
                    target: Fixed
                    direction: toTarget
                    properties:
                      tag: {source: tag, fallback: sold}
                  - source: Sent
                    target: api#/components/schemas/Sent
                    direction: toTarget
                    properties:
                      tag: {source: tag, fallback: other}
                """,
                listOf(
                    "listOf(\"F\", \"fresh\", \"new\").map { api.model.Item(it).toItem().tag }",
                    "listOf(\"F\", \"fresh\", \"new\").map { api.model.Item(it).toItem().toItem().tag }",
                    "api.model.Fixed(\"fresh\").toFixed()",
                    "q.Sent(q.Tag.of(\"fresh\")).toSent()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "[Fresh, Other(wire=fresh), Other(wire=new)]",
            "[F, fresh, new]",
            "Fixed(tag=Sold)",
            "Sent(tag=other)",
        )
    }

    @Test
    fun `an enum without members is its text against any value, never the class of one side`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["state", "tag", "code"], "properties": {
                  "state": {}, "tag": {}, "code": {"type": "string", "enum": ["a-1", "b"]}}}""",
                """
                types:
                  Status: {kind: enum, members: [in-review, done]}
                  Tag: {kind: enum, members: [fresh], extensible: true}
                  Item: {kind: value, properties: {state: {type: Status}, tag: {type: Tag}, code: {type: json}}}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      state: {source: state}
                      tag: {source: tag}
                      code: {source: code}
                """,
                listOf(
                    "api.model.Item(\"in-review\", \"new\", api.model.Item.CodeEnum.A_1).toItem()",
                    "q.Item(q.Status.InReview, q.Tag.of(\"new\"), \"a-1\").toItem()",
                    "api.model.Item(\"InReview\", \"new\", api.model.Item.CodeEnum.B).toItem()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Item(state=InReview, tag=Other(wire=new), code=a-1)",
            "Item(state=in-review, tag=new, code=A_1)",
            "MappingException: Item.state (mapping Item -> Item, toTarget): unknown enum member",
        )
    }

    @Test
    fun `unknown keep sends a member that the mapping does not name as its text in the contract`() {
        // when
        val outcomes =
            outcomes(
                """"Item": {"type": "object", "required": ["some", "none", "each", "any"], "properties": {
                  "some": {"type": "string"}, "none": {"type": "string"},
                  "each": {"type": "array", "items": {"type": "string"}}, "any": {}}}""",
                """
                types:
                  Status: {kind: enum, members: [pending, in-review], extensible: true}
                  Item:
                    kind: value
                    properties:
                      some: {type: Status}
                      none: {type: Status}
                      each: {type: "list<Status>"}
                      any: {type: Status}
                mappings:
                  - source: api#/components/schemas/Item
                    target: Item
                    direction: both
                    properties:
                      some: {source: some, members: {WAIT: pending}, unknown: keep}
                      none: {source: none, unknown: keep}
                      each: {source: each, members: {WAIT: pending}, unknown: keep}
                      any: {source: any, members: {WAIT: pending}, unknown: keep}
                """,
                listOf("q.Status.Pending", "q.Status.InReview", "q.Status.other(\"in-review\")", "q.Status.of(\"new\")")
                    .map { "q.Item($it, $it, listOf($it), $it).toItem()" } +
                    "q.Status.InReview.let { q.Item(it, it, listOf(it), it) }.toItem().toItem().some",
            )

        // then
        assertThat(outcomes).containsExactly(
            "Item(some=WAIT, none=pending, each=[WAIT], any=WAIT)",
            "Item(some=in-review, none=in-review, each=[in-review], any=in-review)",
            "Item(some=in-review, none=in-review, each=[in-review], any=in-review)",
            "Item(some=new, none=new, each=[new], any=new)",
            "Other(wire=in-review)",
        )
    }

    @Test
    fun `a member that unknown keep would send as the value of another is rejected in both directions`() {
        // expect
        assertThat(rejections(TAGGED, tagged("api#/components/schemas/Item", "Item", "both", "done: pending")))
            .containsExactly(
                "RIALTO-G009 Mapping api#/components/schemas/Item to Item keeps the member `done` of `tag` as its " +
                    "text, which `members` reads as `pending`: name `done` in `members` too (M3.3, M3.5) /mappings/0",
            )
    }

    @Test
    fun `toward the wire only, a member may be sent as the value of another`() {
        // when
        val outcomes =
            outcomes(
                TAGGED,
                tagged("Item", "api#/components/schemas/Item", "toTarget", "pending: done"),
                listOf("q.Item(q.Tag.Pending).toItem()", "q.Item(q.Tag.Done).toItem()"),
            )

        // then: nothing reads the value back
        assertThat(outcomes).containsExactly("Item(tag=done)", "Item(tag=done)")
    }

    private fun tagged(
        source: String,
        target: String,
        direction: String,
        members: String,
    ) = """
        types:
          Tag: {kind: enum, members: [pending, done], extensible: true}
          Item: {kind: value, properties: {tag: {type: Tag}}}
        mappings:
          - source: $source
            target: $target
            direction: $direction
            properties: {tag: {source: tag, members: {$members}, unknown: keep}}
        """

    private companion object {
        const val TAGGED =
            """"Item": {"type": "object", "required": ["tag"], "properties": {"tag": {"type": "string"}}}"""
    }
}
