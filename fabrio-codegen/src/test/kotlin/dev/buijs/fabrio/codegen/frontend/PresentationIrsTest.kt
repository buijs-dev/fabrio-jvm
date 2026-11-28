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
import org.junit.jupiter.api.Test

/** The views and the navigation of the IR, built in `PresentationIrs.kt`. */
class PresentationIrsTest : FrontendFixture() {
    @Test
    fun `views name every operation they use, once, in order`() {
        // given
        val yaml =
            """
            types:
              Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}}}
            operations:
              getItem: {rest: 'api#/paths/~1items~1{id}/get', output: Item}
              listItems: {rest: api#/paths/~1items/get, output: list<Item>}
              createItem: {rest: api#/paths/~1items/post}
              suggest: {}
            views:
              ItemDetail:
                route: /items/{id}
                load: getItem
                submit: createItem
                fields: {name: {options: {operation: suggest, label: name}}}
                actions: {reload: {operation: getItem}}
                list:
                  operation: listItems
                  columns: [name]
                  actions: {again: {operation: listItems}, add: {operation: createItem}}
              Empty: {route: /empty}
            navigation:
              home: ItemDetail
            """

        // when
        val ir = build(yaml)

        // then
        val detail = ir.view("ItemDetail")
        val empty = ir.view("Empty")
        assertThat(detail.operations).containsExactly("getItem", "createItem", "listItems", "suggest")
        assertThat(empty.operations).isEmpty()
        assertThat(ir.presentation.navigation?.home).isEqualTo("ItemDetail")
    }
}
