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

import dev.buijs.rialto.core.model.api.Mapping
import dev.buijs.rialto.core.model.api.MappingDirection
import dev.buijs.rialto.core.model.api.Storage

/**
 * One of the two models that a [MappingIr] connects (M1).
 *
 * A side is not called an input or output, because a side alone does not tell where values go. The
 * [MappingIr.direction] tells that, and with the direction `both` each side is the input once and the output once.
 *
 * There are two kinds of sides, because a generator finds their properties in different places:
 * - [Contract] is a type or shape of the contract itself, such as `Customer`.
 * - [Element] is an element of an external source, such as `api#/components/schemas/Customer`.
 */
internal sealed class MappingSide {

    /** The name or reference as it is written in the contract. */
    abstract val text: String

    /**
     * A side that is a type or shape of the contract itself.
     *
     * Its properties are declared in the contract. The other kind of side is [Element].
     */
    data class Contract(
        /** The type or shape that this side names. */
        val declaration: DeclarationRef,
    ) : MappingSide() {
        /** The name of the type or shape, such as `Customer`. */
        override val text: String
            get() = declaration.name
    }

    /**
     * A side that is an element of an OpenAPI or AsyncAPI source, such as a schema.
     *
     * Its properties are described in the external document. The contract writes this side as a reference with a `#`,
     * which the name of a [Contract] side never has.
     */
    data class Element(
        /** The resolved reference to the element. */
        val reference: DocumentRef,
    ) : MappingSide() {
        /** The full reference to the element, such as `api#/components/schemas/Customer`. */
        override val text: String
            get() = reference.text
    }
}

/**
 * A mapping between two models, with both sides resolved (M1).
 *
 * For example, this mapping connects a schema of an API to the type `Customer` of the contract:
 * ```yaml
 * mappings:
 *   - {source: api#/components/schemas/Customer, target: Customer, direction: both}
 * ```
 *
 * Here [source] is a [MappingSide.Element] and [target] is a [MappingSide.Contract]. The names `source` and
 * `target` only tell where the contract writes each side. The [direction] tells where the values go.
 */
internal data class MappingIr(
    /** The mapping as the contract declares it, including the rules for its properties. */
    val declaration: Mapping,

    /**
     * The side that the contract names as `source`.
     *
     * Values do not always start here, because [direction] can also convert from [target] to this side.
     */
    val source: MappingSide,

    /** The side that the contract names as `target`. */
    val target: MappingSide,
) {
    /** The direction in which values are converted, which is toward [target], toward [source] or both (M2.4). */
    val direction: MappingDirection
        get() = declaration.direction
}

/**
 * The place where a type is stored in an SQL database, with its tables resolved (P1).
 *
 * The [mainTable] holds the rows of the type itself. The [referencedTables] are the tables that its joins and links use
 * to reach other data.
 *
 * Storage connects a type to tables, while a [MappingIr] connects a type to another model. Storage therefore has no
 * [MappingSide].
 */
internal data class StorageIr(
    /** The type that is stored. */
    val type: TypeRef.Named,

    /** The storage as the contract declares it, including the columns, joins and links. */
    val declaration: Storage,

    /** The table that holds the rows of [type] itself. */
    val mainTable: TableRef,

    /**
     * The tables that the joins and links of [type] name, by the reference as it is written in the contract.
     *
     * The map is empty when the storage names no table in a join or link. It contains [mainTable] only when a join or
     * link names that table too, such as a join from an employee to their manager.
     *
     * Two spellings of one table, such as `db#Tag` and `db#tag`, are two keys with the same table.
     */
    val referencedTables: Map<String, TableRef>,
)
