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

package dev.buijs.fabrio.codegen.frontend

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Tests that a reference that [ContractResolver] cannot find is reported as a gap in rialto-core. */
class ContractResolverTest : FrontendFixture() {
    @Test
    fun `a reference that validation let through is a gap in rialto-core, not a mistake of the author`() {
        // given
        val yaml = "types:\n  A: {kind: value, wraps: Missing}"
        val file = directory.resolve("test.rialto.yaml")

        // expect
        assertThatThrownBy { build(yaml) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("$file: no type 'Missing', although rialto-core validated the contract: a gap in its checks")
    }

    @Test
    fun `a projection path to a property its value object lacks is a gap in rialto-core`() {
        // given
        val yaml =
            "types:\n  Address: {kind: value, properties: {city: {type: string}}}\n" +
                "  Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, address: {type: Address}}}\n" +
                "  Street: {kind: projection, source: Item, properties: {street: address.street}}"
        val file = directory.resolve("test.rialto.yaml")

        // expect
        assertThatThrownBy { build(yaml) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage(
                "$file: no property 'street' on 'Address', although rialto-core validated the contract: a gap in its " +
                    "checks",
            )
    }

    @Test
    fun `a source that could not be loaded is a gap in rialto-core`() {
        // expect
        assertThatThrownBy { build("types: {}", missing = "db.sql") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage(gapMessage("the source 'db' was not loaded"))
    }

    @TestFactory
    fun `a reference into a document or a table that validation let through to nothing is a gap in rialto-core`(): List<DynamicTest> {
        // given
        val item = "types:\n  Item: {kind: entity, identity: [id], properties: {id: {type: uuid}}}\n"

        fun stored(table: String) = item + "storage:\n  Item: {table: $table, columns: {id: id}}"

        // expect
        return listOf(
            gap("operations:\n  op: {rest: api#/paths/~1missing/get}", "'api#/paths/~1missing/get' does not resolve"),
            gap(stored("db#missing"), "'db#missing' does not resolve"),
            gap(stored("db#item.missing"), "'db#item.missing' does not resolve"),
        )
    }

    @TestFactory
    fun `a type expression or a declaration that validation let through is a gap in rialto-core`(): List<DynamicTest> =
        listOf(
            gap("types:\n  A: {kind: value, properties: {a: {type: 'list<'}}}", "'list<' is not a type expression"),
            gap(
                "mappings:\n- {source: api#/components/schemas/Item, target: Missing, direction: both}",
                "no type or shape 'Missing'",
            ),
        )

    @Test
    fun `a REST binding that validation let through to no operation is a gap in rialto-core`() {
        // given
        val yaml = "operations:\n  op: {rest: api#/paths/~1items}"

        // expect
        assertThatThrownBy { build(yaml) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage(gapMessage("'api#/paths/~1items' is not an OpenAPI operation"))
    }

    @TestFactory
    fun `a projection path that validation let through to no property is a gap in rialto-core`(): List<DynamicTest> {
        // given
        val item =
            "Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, size: {type: Size}, " +
                "tags: {type: 'set<Size>'}}}"
        val size = "Size: {kind: enum, members: [small]}"

        fun projection(path: String) =
            "types:\n  $item\n  $size\n  P: {kind: projection, source: Item, properties: {p: $path}}"

        // expect
        return listOf(
            gap(projection("missing"), "no property 'missing' on 'Item'"),
            gap(projection("id.value"), "'id.value' steps into 'id', which has no properties"),
            gap(projection("tags.missing"), "no property 'missing' on 'Size'"),
            gap(projection("size.label"), "no property 'label' on 'Size'"),
        )
    }

    @TestFactory
    fun `a projection of a union has no property that its entity variants do not share as identity`(): List<DynamicTest> =
        listOf(
            gap(union("cat: Cat", "meow"), "no property 'meow' on 'U'", "a property that is no identity"),
            gap(union("cat: Cat, dog: Dog", "id"), "no property 'id' on 'U'", "identities of two types"),
            gap(union("tag: Tag", "id"), "no property 'id' on 'U'", "a union without entities"),
        )

    @Test
    fun `a projection of a union has the identity its entity variants share, whatever its other variants`() {
        // when
        val ir = build(union("cat: Cat, tag: Tag", "id"))

        // then
        assertThat(ir.type("P").properties.keys).containsExactly("id")
    }

    @Test
    fun `a projection path that leads back to itself is a gap in rialto-core`() {
        // given
        val yaml = "types:\n  P: {kind: projection, source: P, properties: {a: a}}"

        // expect
        assertThatThrownBy { build(yaml) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage(gapMessage("no property 'a' on 'P'"))
    }

    /** Returns the message of a gap in rialto-core, with [problem] as what is wrong. */
    private fun gapMessage(problem: String): String =
        directory.resolve("test.rialto.yaml").toString() +
            ": $problem, although rialto-core validated the contract: a gap in its checks"

    /** Tests that the contract of [yaml] is reported as a gap in rialto-core, with [message] as what is wrong. */
    private fun gap(
        yaml: String,
        message: String,
        name: String = message,
    ): DynamicTest =
        dynamicTest(name) {
            assertThatThrownBy { build(yaml) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessage(gapMessage(message))
        }

    /** Returns a contract with a union of [variants], and a projection of that union with only [property]. */
    private fun union(
        variants: String,
        property: String,
    ): String =
        """
        types:
          Cat: {kind: entity, identity: [id], properties: {id: {type: uuid}, meow: {type: string}}}
          Dog: {kind: entity, identity: [id], properties: {id: {type: string}}}
          Tag: {kind: value, properties: {id: {type: uuid}}}
          U: {kind: union, discriminator: kind, variants: {$variants}}
          P: {kind: projection, source: U, properties: [$property]}
        """
}
