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
import org.junit.jupiter.api.Test

/** The lookups of [ContractResolver]: a reference that does not resolve is a gap in rialto-core. */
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
    fun `a REST binding that validation let through to no operation is a gap in rialto-core`() {
        // given
        val yaml = "operations:\n  op: {rest: api#/paths/~1items}"

        // expect
        assertThatThrownBy { build(yaml) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("'api#/paths/~1items' is not an OpenAPI operation")
    }

    @Test
    fun `a projection path that validation let through to no property is a gap in rialto-core`() {
        // given
        val item = "Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, size: {type: Size}}}"
        val size = "Size: {kind: enum, members: [small]}"

        fun projection(path: String) =
            "types:\n  $item\n  $size\n  P: {kind: projection, source: Item, properties: {p: $path}}"

        // expect
        assertThatThrownBy { build(projection("missing")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no property 'missing' on 'Item'")
        assertThatThrownBy { build(projection("id.value")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("'id.value' steps into 'id', which has no properties")
        assertThatThrownBy { build(projection("size.label")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no property 'label' on 'Size'")
    }

    @Test
    fun `a projection of a union has only the identity its entity variants share, whatever its other variants`() {
        // given
        val cat = "Cat: {kind: entity, identity: [id], properties: {id: {type: uuid}, meow: {type: string}}}"
        val dog = "Dog: {kind: entity, identity: [id], properties: {id: {type: string}}}"
        val tag = "Tag: {kind: value, properties: {id: {type: uuid}}}"

        fun union(
            variants: String,
            property: String,
        ) = "types:\n  $cat\n  $dog\n  $tag\n  U: {kind: union, discriminator: kind, variants: {$variants}}\n" +
            "  P: {kind: projection, source: U, properties: [$property]}"

        // expect
        assertThatThrownBy { build(union("cat: Cat", "meow")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no property 'meow' on 'U'")
        assertThatThrownBy { build(union("cat: Cat, dog: Dog", "id")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no property 'id' on 'U'")
        assertThatThrownBy { build(union("tag: Tag", "id")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no property 'id' on 'U'")
        assertThat(build(union("cat: Cat, tag: Tag", "id")).type("P").properties.keys).containsExactly("id")
    }

    @Test
    fun `a projection path that leads back to itself is a gap in rialto-core`() {
        // given
        val yaml = "types:\n  P: {kind: projection, source: P, properties: {a: a}}"

        // expect
        assertThatThrownBy { build(yaml) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no property 'a' on 'P'")
    }
}
