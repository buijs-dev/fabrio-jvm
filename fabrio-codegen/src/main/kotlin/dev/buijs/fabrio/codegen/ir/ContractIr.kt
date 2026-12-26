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

import dev.buijs.rialto.core.diagnostics.api.Diagnostic
import dev.buijs.rialto.core.diagnostics.api.Location
import dev.buijs.rialto.core.document.api.LocatedDocument
import dev.buijs.rialto.core.model.api.Contract
import dev.buijs.rialto.core.model.api.ContractInfo
import dev.buijs.rialto.core.model.api.Errors
import java.nio.file.Path

/**
 * The contract as the passes of Fabrio read it, with every section of contract format 1.0.0 as a typed model.
 *
 * **References.** Every reference into a source is resolved ([DocumentRef], [TableRef], [RestBinding]). Every type
 * reference has its kind ([TypeRef.Named]). The properties of shapes and projections are those of their source.
 *
 * **Names.** Other names in the contract stay names, such as the events of a stream or the operations of a view.
 * Lookups such as [event] and [operation] return their IR.
 *
 * **Origin.** [dev.buijs.fabrio.codegen.frontend.ContractFrontend] builds the IR from the rialto-core model and the
 * loaded sources. It reads no source code and adds nothing that is specific to Fabrio.
 *
 * **Changes.** Passes never change the IR, but add to it through contributions. This is only a convention, because the
 * IR holds mutable objects of rialto-core and Jackson.
 *
 * **Order.** Every map keeps the order of the contract, so the result of going through it is always the same.
 */
data class ContractIr(
    /** The model as it was read, for what the IR has no model of its own for. */
    val contract: Contract,
    /**
     * The contract as it was read, with its fragments.
     *
     * It knows where each JSON Pointer of the contract was written ([locate]).
     */
    val document: LocatedDocument,
    val sources: Map<String, SourceIr>,
    val types: Map<String, TypeIr>,
    val shapes: Map<String, ShapeIr>,
    val operations: Map<String, OperationIr>,
    val mappings: List<MappingIr>,
    /** The storage of each stored type, by the name of the type. */
    val storage: Map<String, StorageIr>,
    val events: Map<String, EventIr>,
    val streams: Map<String, StreamIr>,
    val subscriptions: Map<String, SubscriptionIr>,
    val presentation: PresentationIr,
    val auth: AuthIr?,
    /** The warnings of the validation, which are reported with the run although the contract is valid (C5.12). */
    val warnings: List<Diagnostic>,
) {
    /** The root file of the contract. */
    val file: Path
        get() = document.file

    val info: ContractInfo
        get() = contract.info

    /** The errors section (E1), which holds no references. */
    val errors: Errors?
        get() = contract.errors

    /** The extension keys at the top level, in the form `x-<generator>-<name>` (K1.8). */
    val extensions: Map<String, Any?>
        get() = contract.extensions

    /**
     * Returns the file, line and column where [pointer] was written, also in a fragment.
     *
     * The pointer `""` is the contract as a whole.
     */
    fun locate(pointer: String): Location = document.locate(pointer)

    /** Returns the source [name]. */
    fun source(name: String): SourceIr = lookup(sources, "source", name)

    /** Returns the type [name]. */
    fun type(name: String): TypeIr = lookup(types, "type", name)

    /** Returns the type that [reference] names. */
    fun type(reference: TypeRef.Named): TypeIr = type(reference.name)

    /** Returns the shape [name]. */
    fun shape(name: String): ShapeIr = lookup(shapes, "shape", name)

    /** Returns the operation [name]. */
    fun operation(name: String): OperationIr = lookup(operations, "operation", name)

    /** Returns the storage of the type [name]. */
    fun storage(name: String): StorageIr = lookup(storage, "storage", name)

    /** Returns the event [name]. */
    fun event(name: String): EventIr = lookup(events, "event", name)

    /** Returns the stream [name]. */
    fun stream(name: String): StreamIr = lookup(streams, "stream", name)

    /** Returns the subscription [name]. */
    fun subscription(name: String): SubscriptionIr = lookup(subscriptions, "subscription", name)

    /** Returns the view [name]. */
    fun view(name: String): ViewIr = lookup(presentation.views, "view", name)

    private fun <T> lookup(
        section: Map<String, T>,
        kind: String,
        name: String,
    ): T = requireNotNull(section[name]) { "No $kind '$name' in ${info.name}" }
}
