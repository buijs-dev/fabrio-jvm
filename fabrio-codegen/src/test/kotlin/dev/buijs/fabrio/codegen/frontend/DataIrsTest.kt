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
import dev.buijs.fabrio.codegen.ir.MappingSide
import dev.buijs.fabrio.codegen.ir.TypeKind
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.rialto.core.model.api.MappingDirection
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Tests the storage and the mappings of the IR. */
class DataIrsTest : FrontendFixture() {
    @Test
    fun `storage resolves its table and the table of every join and link, by each reference as written`() {
        // given
        val yaml =
            """
            types:
              Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}}}
              Tag: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
            storage:
              Item:
                table: db#item
                columns:
                  id: id
                  tag: {join: tag_id, table: db#TAG, key: id}
                  owner:
                    join:
                    - {column: tag_id, table: db#tag}
                    - {column: id, table: db#ITEM}
                    key: id
                links:
                  tags: {table: db#item_tag, ownerKey: item_id, targetKey: tag_id}
                  readOnly: {ownerKey: item_id}
              Tag: {table: db#tag.label, columns: {id: id}}
            """

        // when
        val ir = build(yaml)

        // then
        val item = ir.storage("Item")
        assertThat(item.type).isEqualTo(TypeRef.Named("Item", TypeKind.ENTITY))
        assertThat(item.mainTable.text).isEqualTo("db#item")
        assertThat(item.mainTable.source).isEqualTo("db")
        assertThat(item.mainTable.table.name).isEqualTo("item")
        assertThat(item.mainTable.column).isNull()
        val referencedTables = item.referencedTables
        assertThat(referencedTables.keys).containsExactly("db#TAG", "db#tag", "db#ITEM", "db#item_tag")
        assertThat(referencedTables.getValue("db#TAG").table).isEqualTo(referencedTables.getValue("db#tag").table)
        assertThat(referencedTables.getValue("db#ITEM").table).isEqualTo(item.mainTable.table)

        val linkTable = item.referencedTables.getValue("db#item_tag").table
        assertThat(linkTable.columns).containsKeys("item_id", "tag_id")

        val tag = ir.storage("Tag").mainTable
        assertThat(tag.table.name).isEqualTo("tag")
        assertThat(tag.column?.name).isEqualTo("label")
    }

    @Test
    fun `mappings resolve each side to a contract declaration or a source element`() {
        // given
        val yaml =
            """
            types:
              Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}}}
            shapes:
              ItemView: {source: Item, properties: {name: {role: caller}}}
            mappings:
              - source: api#/components/schemas/Item
                target: Item
                direction: both
                properties:
                  state: {source: state}
              - {source: ItemView, target: api#/components/schemas/Item, direction: toTarget}
            """

        // when
        val (inbound, outbound) = build(yaml).mappings

        // then
        assertThat(inbound.source.text).isEqualTo("api#/components/schemas/Item")
        assertThat(inbound.target.text).isEqualTo("Item")
        assertThat(inbound.direction).isEqualTo(MappingDirection.BOTH)

        val outboundTarget = outbound.target as MappingSide.Element
        assertThat(outbound.source).isEqualTo(MappingSide.Contract(DeclarationRef.ShapeOf("ItemView")))
        assertThat(outboundTarget.reference.pointer).isEqualTo("/components/schemas/Item")
    }
}
