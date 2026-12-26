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

import dev.buijs.rialto.core.model.api.Operation

/**
 * The OpenAPI operation that an operation of the contract is bound to (R1.1).
 *
 * An operation has one binding for each API source that declares it. The [reference] `<source>#/paths/<path>/<method>`
 * is resolved to the operation object.
 */
data class RestBinding(
    val reference: DocumentRef,
    /** The path template, such as `/shipments/{shipmentId}`. */
    val path: String,
    /** The HTTP method in lowercase, such as `get`. */
    val method: String,
) {
    /** The name of the API source of the binding. */
    val source: String
        get() = reference.source
}

/** An operation of the section `operations`, with everything that it refers to resolved. */
data class OperationIr(
    val name: String,
    val declaration: Operation,
    /** The OpenAPI operations in the order of the contract, which are none for a local operation. */
    val rest: List<RestBinding>,
    val input: DeclarationRef?,
    /** The type or shape of the response, or of each element for `output: list<T>`. */
    val output: DeclarationRef?,
    /** The entity that the operation addresses (R1.7), from `subject` or from its transition. */
    val subject: TypeRef.Named?,
) {
    /** Whether the response is an array of [output] without paging (R2.7). */
    val outputList: Boolean
        get() = declaration.outputList
}
