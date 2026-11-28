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

import dev.buijs.fabrio.codegen.ir.DeclarationRef
import dev.buijs.fabrio.codegen.ir.TypeKind
import dev.buijs.fabrio.codegen.ir.TypeRef
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The operations of the IR and their REST bindings, built in `OperationIrs.kt`. */
class OperationIrsTest : FrontendFixture() {
    @Test
    fun `operations resolve their REST binding, input, output and subject`() {
        // given
        val yaml =
            """
            types:
              Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}}}
            shapes:
              CreateItem: {source: Item, properties: {name: {role: caller}}}
            operations:
              getItem:
                rest: api#/paths/~1items~1{id}/get
                output: Item
              listItems:
                rest: {api: api#/paths/~1items/get, v1: v1#/paths/~1items/get}
                output: list<Item>
              createItem:
                rest: api#/paths/~1items/post
                input: CreateItem
                output: Item
              odd:
                rest: api#/paths/~1a~0b/get
              close:
                transition: Item.close
              delete:
                subject: Item
              local: {}
            """
        val item = TypeRef.Named("Item", TypeKind.ENTITY)

        // when
        val ir = build(yaml)

        // then
        val get = ir.operation("getItem")
        val getBinding = get.rest.single()
        val getOperationId = getBinding.reference.element.path("operationId")
        assertThat(getBinding.source).isEqualTo("api")
        assertThat(getBinding.path).isEqualTo("/items/{id}")
        assertThat(getBinding.method).isEqualTo("get")
        assertThat(getOperationId.asString()).isEqualTo("getItem")
        assertThat(get.output).isEqualTo(DeclarationRef.Type(item))
        assertThat(get.outputList).isFalse()
        assertThat(get.input).isNull()

        val list = ir.operation("listItems")
        assertThat(list.rest.map { it.source }).containsExactly("api", "v1")
        assertThat(list.output?.name).isEqualTo("Item")
        assertThat(list.outputList).isTrue()

        val create = ir.operation("createItem")
        assertThat(create.input).isEqualTo(DeclarationRef.ShapeOf("CreateItem"))
        assertThat(create.input?.name).isEqualTo("CreateItem")

        // JSON Pointer escapes: ~1 is '/', ~0 is '~'.
        val odd = ir.operation("odd").rest.single()
        assertThat(odd.path).isEqualTo("/a~b")

        assertThat(ir.operation("close").subject).isEqualTo(item)
        assertThat(ir.operation("delete").subject).isEqualTo(item)

        val local = ir.operation("local")
        assertThat(local.rest).isEmpty()
        assertThat(listOf(local.input, local.output, local.subject)).containsOnlyNulls()
    }
}
