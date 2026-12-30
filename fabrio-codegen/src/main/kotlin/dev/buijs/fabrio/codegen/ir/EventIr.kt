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

package dev.buijs.fabrio.codegen.ir

import dev.buijs.rialto.core.model.api.Event
import dev.buijs.rialto.core.model.api.EventStream
import dev.buijs.rialto.core.model.api.EventSubscription

/** An event of the section `events` (A1), with its payload and AsyncAPI channel resolved. */
internal data class EventIr(
    val name: String,
    val declaration: Event,
    val data: DeclarationRef,
    val channel: DocumentRef,
)

/** A stream of the section `streams` (A4), with its channel resolved. */
internal data class StreamIr(
    val name: String,
    val declaration: EventStream,
    val channel: DocumentRef,
) {
    /** The names of the events that the stream carries. */
    val events: List<String>
        get() = declaration.events
}

/** A subscription of the section `subscriptions` (A3), with its dead-letter channel resolved. */
internal data class SubscriptionIr(
    val name: String,
    val declaration: EventSubscription,
    /** The AsyncAPI channel for the messages that cannot be delivered. */
    val deadLetter: DocumentRef,
) {
    /** The name of the event that the subscription consumes. */
    val event: String
        get() = declaration.event
}
