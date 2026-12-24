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

import dev.buijs.fabrio.codegen.ir.MappingIr
import dev.buijs.fabrio.codegen.ir.MappingSide
import dev.buijs.fabrio.codegen.ir.StorageIr
import dev.buijs.rialto.core.model.api.Storage
import dev.buijs.rialto.core.model.api.StorageColumn

/** Returns every mapping of the contract, in order. */
internal fun ContractResolver.mappings(): List<MappingIr> =
    contract.mappings.map { mapping -> MappingIr(mapping, side(mapping.source), side(mapping.target)) }

/** Returns the storage of every stored type, by the name of the type. */
internal fun ContractResolver.storage(): Map<String, StorageIr> =
    contract.storage.mapValues { (name, storage) -> storage(name, storage) }

private fun ContractResolver.side(text: String): MappingSide =
    if ('#' in text) {
        MappingSide.Element(document(text))
    } else {
        MappingSide.Contract(declaration(text))
    }

private fun ContractResolver.storage(
    name: String,
    storage: Storage,
): StorageIr {
    val mainTable = table(storage.table)
    val joined =
        storage.columns.values.flatMap { column ->
            when (column) {
                is StorageColumn.Plain -> emptyList()
                is StorageColumn.Join -> listOf(column.table)
                is StorageColumn.JoinPath -> column.steps.map { it.table }
            }
        }

    val linked = storage.links.values.mapNotNull { it.table }
    val referencedTables = (joined + linked).distinct().associateWith(::table)
    return StorageIr(named(name), storage, mainTable, referencedTables)
}
