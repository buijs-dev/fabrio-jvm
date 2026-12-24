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

import dev.buijs.fabrio.codegen.ir.OperationIr
import dev.buijs.fabrio.codegen.ir.RestBinding
import dev.buijs.rialto.core.model.api.Operation
import dev.buijs.rialto.core.sources.api.OpenApiOperation

/**
 * Returns every operation of the contract with its references resolved, by the name of the operation.
 *
 * An operation is one thing that a client can ask of the service, such as creating a customer. [OperationIr] describes
 * what each resolved part means.
 */
internal fun ContractResolver.operations(): Map<String, OperationIr> =
    contract.operations.mapValues { (name, operation) -> operation(name, operation) }

/**
 * Resolves the names that [operation] uses to the declarations and API operations that they refer to.
 *
 * The `subject` that the contract declares goes before the entity of the `transition`. A contract in which the two name
 * different entities is not rejected here, because the resolver only looks up what validation accepted.
 */
private fun ContractResolver.operation(
    name: String,
    operation: Operation,
): OperationIr {
    val rest =
        operation.rest?.all
            ?: emptyList()

    val subject =
        operation.subject?.type
            ?: operation.transitionRef?.entity

    return OperationIr(
        name = name,
        declaration = operation,
        rest = rest.map { restBinding(it) },
        input = operation.input?.let(::declaration),
        output = operation.outputType?.let(::declaration),
        subject = subject?.let(::named),
    )
}

/**
 * Returns the operation object, path template and method of a [reference] `<source>#/paths/<path>/<method>`.
 *
 * A `/` in the path is written as `~1` in the reference, and a `~` as `~0`. For example, `api#/paths/~1customers/get`
 * gives the path `/customers` and the method `get`.
 *
 * @throws IllegalStateException when [reference] does not refer to an OpenAPI operation
 */
private fun ContractResolver.restBinding(reference: String): RestBinding {
    val operation =
        OpenApiOperation.of(reference)
            ?: throw unresolved("'$reference' is not an OpenAPI operation")

    return RestBinding(document(reference), operation.path, operation.method)
}
