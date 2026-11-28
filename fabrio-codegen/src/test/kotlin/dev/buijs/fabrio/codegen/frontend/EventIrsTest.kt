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

/** The events, the streams and the subscriptions of the IR, built in `EventIrs.kt`. */
class EventIrsTest : FrontendFixture() {
    @Test
    fun `events, streams and subscriptions resolve their data and their channels`() {
        // given
        val yaml =
            """
            types:
              Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}}}
              ItemAdded: {kind: value, properties: {id: {type: uuid}}}
            shapes:
              ItemView: {source: Item, properties: {name: {role: caller}}}
            events:
              ItemAdded:
                {type: added, source: /items, subject: id, data: ItemAdded, channel: events#/channels/items, mode: structured}
              ItemShown:
                {type: shown, source: /items, subject: id, data: ItemView, channel: events#/channels/items, mode: binary}
            streams:
              updates: {events: [ItemAdded, ItemShown], channel: events#/channels/items, transport: sse, replay: PT1H}
            subscriptions:
              notify:
                {event: ItemAdded, handler: authored, delivery: {attempts: 3, deadLetter: events#/channels/items}}
            """

        // when
        val ir = build(yaml)

        // then
        val added = ir.event("ItemAdded")
        assertThat(added.data).isEqualTo(DeclarationRef.Type(TypeRef.Named("ItemAdded", TypeKind.VALUE)))
        assertThat(added.channel.source).isEqualTo("events")
        assertThat(added.channel.pointer).isEqualTo("/channels/items")

        val shown = ir.event("ItemShown")
        assertThat(shown.data).isEqualTo(DeclarationRef.ShapeOf("ItemView"))

        val updates = ir.stream("updates")
        assertThat(updates.events).containsExactly("ItemAdded", "ItemShown")
        assertThat(updates.channel.text).isEqualTo("events#/channels/items")

        val notify = ir.subscription("notify")
        val deadLetter = notify.deadLetter
        assertThat(notify.event).isEqualTo("ItemAdded")
        assertThat(deadLetter.text).isEqualTo("events#/channels/items")
        assertThat(deadLetter.element.path("address").asString()).isEqualTo("items")
    }
}
