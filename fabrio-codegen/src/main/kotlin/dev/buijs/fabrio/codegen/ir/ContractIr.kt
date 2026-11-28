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

import dev.buijs.rialto.core.diagnostics.Diagnostic
import dev.buijs.rialto.core.diagnostics.Location
import dev.buijs.rialto.core.document.LocatedDocument
import dev.buijs.rialto.core.model.Contract
import dev.buijs.rialto.core.model.ErrorModel
import dev.buijs.rialto.core.model.Info
import java.nio.file.Path

/**
 * The contract as Fabrio's passes read it: every section of contract format 1.0.0, typed. Every reference into a
 * source is resolved ([DocumentRef], [TableRef], [RestBinding]), every type reference carries its kind
 * ([TypeRef.Named]), and the properties of shapes and projections are those of their source. Other names in the
 * contract (the events of a stream, the operations of a view) stay names: [event], [operation] and the other
 * lookups give their IR. It is built from the rialto-core model and the loaded sources by the frontend
 * ([dev.buijs.fabrio.codegen.frontend.ContractFrontend]); no source text is read and nothing Fabrio-specific is
 * added.
 *
 * Passes enrich it through contributions, never by changing it. The model and the source documents it holds are
 * mutable objects of rialto-core and Jackson: only that convention keeps them as read.
 *
 * Every map keeps the order of the contract, so whatever iterates it is deterministic.
 */
data class ContractIr(
    /** The model as read, for what the IR does not lift. */
    val contract: Contract,
    /** The contract as read, with its fragments: where each JSON Pointer of it was written ([locate]). */
    val document: LocatedDocument,
    val sources: Map<String, SourceIr>,
    val types: Map<String, TypeIr>,
    val shapes: Map<String, ShapeIr>,
    val operations: Map<String, OperationIr>,
    val mappings: List<MappingIr>,
    /** Per stored type, its storage. */
    val storage: Map<String, StorageIr>,
    val events: Map<String, EventIr>,
    val streams: Map<String, StreamIr>,
    val subscriptions: Map<String, SubscriptionIr>,
    val presentation: PresentationIr,
    val auth: AuthIr?,
    /** The warnings of validation: the contract is valid, but they are reported with the run (C5.12). */
    val warnings: List<Diagnostic> = emptyList(),
) {
    /** The root file of the contract. */
    val file: Path
        get() = document.file

    val info: Info
        get() = contract.info

    /** The errors section (E1); it holds no references. */
    val errors: ErrorModel?
        get() = contract.errors

    /** Top-level extension keys (`x-<generator>-<name>`, K1.8). */
    val extensions: Map<String, Any?>
        get() = contract.extensions

    /** The file, line and column where [pointer] was written, also in a fragment; the contract as a whole for `""`. */
    fun locate(pointer: String): Location = document.locate(pointer)

    /** The source [name]. */
    fun source(name: String): SourceIr = lookup(sources, "source", name)

    /** The type [name]. */
    fun type(name: String): TypeIr = lookup(types, "type", name)

    /** The type [reference] names. */
    fun type(reference: TypeRef.Named): TypeIr = type(reference.name)

    /** Every type of kind [T], in contract order. */
    inline fun <reified T : TypeIr> typesOf(): List<T> = types.values.filterIsInstance<T>()

    /** The shape [name]. */
    fun shape(name: String): ShapeIr = lookup(shapes, "shape", name)

    /** The operation [name]. */
    fun operation(name: String): OperationIr = lookup(operations, "operation", name)

    /** The storage of the type [name]. */
    fun storage(name: String): StorageIr = lookup(storage, "storage", name)

    /** The event [name]. */
    fun event(name: String): EventIr = lookup(events, "event", name)

    /** The stream [name]. */
    fun stream(name: String): StreamIr = lookup(streams, "stream", name)

    /** The subscription [name]. */
    fun subscription(name: String): SubscriptionIr = lookup(subscriptions, "subscription", name)

    /** The view [name]. */
    fun view(name: String): ViewIr = lookup(presentation.views, "view", name)

    private fun <T> lookup(
        section: Map<String, T>,
        kind: String,
        name: String,
    ): T = requireNotNull(section[name]) { "No $kind '$name' in ${info.name}" }
}
