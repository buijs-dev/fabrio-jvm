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
internal data class RestBinding(
    /** The resolved reference to the operation object in the API source. */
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

/**
 * One thing that a client can ask of the service, with everything that it refers to resolved.
 *
 * For example, this operation creates a customer:
 * ```yaml
 * operations:
 *   createCustomer:
 *     rest: api#/paths/~1customers/post
 *     input: CreateCustomer
 *     output: Customer
 * ```
 *
 * Here [rest] has one [RestBinding], with the path `/customers` and the method `post`. The [input] is the shape
 * `CreateCustomer` and the [output] is the type `Customer`. The [subject] is `null`, because the contract does not name
 * one.
 */
internal data class OperationIr(
    /** The name of the operation in the section `operations`. */
    val name: String,

    /** The operation as the contract declares it, including the parts that are not resolved here. */
    val declaration: Operation,

    /**
     * The OpenAPI operations that this operation is bound to, in the order of the contract.
     *
     * The list is empty for a local operation, which is an operation without `rest`.
     */
    val rest: List<RestBinding>,

    /** The type or shape of the request, or `null` when the contract declares no `input`. */
    val input: DeclarationRef?,

    /**
     * The type or shape of the response, or `null` when the contract declares no `output`.
     *
     * For `output: list<Customer>` this is `Customer`, and [outputList] is true.
     */
    val output: DeclarationRef?,

    /**
     * The entity that the contract names as the one that the operation addresses (R1.7).
     *
     * The entity comes from the first of these that the contract declares:
     * 1. The `subject` of the operation, such as `subject: Customer`.
     * 2. The `transition` of the operation. For example, `transition: Order.approve` gives `Order`. When the request
     *    selects one of several transitions, the first one gives the entity.
     *
     * A `null` only means that the contract declares neither. The operation can still address an entity, because the
     * entity is not derived from [input], [output] or a `link`.
     */
    val subject: TypeRef.Named?,
) {
    /** Whether the response is an array of [output] without paging (R2.7). */
    val outputList: Boolean
        get() = declaration.outputList
}
