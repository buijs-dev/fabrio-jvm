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

import dev.buijs.fabrio.codegen.ir.PresentationIr
import dev.buijs.fabrio.codegen.ir.ViewIr
import dev.buijs.rialto.core.model.api.View

/** Returns the views and the navigation of the contract. */
internal fun ContractResolver.presentation(): PresentationIr =
    PresentationIr(
        views = contract.views.mapValues { (name, view) -> ViewIr(name, view, operationsOf(view)) },
        navigation = contract.navigation,
    )

/** Returns every operation that [view] names, in order and without duplicates. */
private fun operationsOf(view: View): List<String> {
    val list = view.list
    val listActions = list?.actions ?: emptyMap()
    val operations =
        buildList {
            addAll(listOfNotNull(view.load, view.submit, list?.operation))
            view.actions.values.mapTo(this) { it.operation }
            listActions.values.mapTo(this) { it.operation }
            view.fields.values.mapNotNullTo(this) { it.options?.operation }
        }

    return operations.distinct()
}
