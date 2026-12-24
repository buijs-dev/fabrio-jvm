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

import dev.buijs.fabrio.codegen.ir.EventIr
import dev.buijs.fabrio.codegen.ir.StreamIr
import dev.buijs.fabrio.codegen.ir.SubscriptionIr

/** Returns every event of the contract, by name. */
internal fun ContractResolver.events(): Map<String, EventIr> =
    contract.events.mapValues { (name, event) ->
        EventIr(name, event, declaration(event.data), document(event.channel))
    }

/** Returns every stream of the contract, by name. */
internal fun ContractResolver.streams(): Map<String, StreamIr> =
    contract.streams.mapValues { (name, stream) -> StreamIr(name, stream, document(stream.channel)) }

/** Returns every subscription of the contract, by name. */
internal fun ContractResolver.subscriptions(): Map<String, SubscriptionIr> =
    contract.subscriptions.mapValues { (name, subscription) ->
        SubscriptionIr(name, subscription, document(subscription.delivery.deadLetter))
    }
