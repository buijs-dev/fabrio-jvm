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
package dev.buijs.fabrio.codegen.types

import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.PropertyIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.rialto.core.model.api.PropertyRelation

/**
 * Finds what the domain class of a type holds for each of its properties, in terms of the contract.
 *
 * This is the same for a class that Fabrio generates and a class that an application wrote. The generator of the
 * classes and the mappers therefore agree on it.
 */
internal class HeldTypes(
    private val ir: ContractIr,
) {
    /**
     * Returns the type that a class holds for [property].
     *
     * This is the type of the property itself, or the identity for a `relation: reference` (D3.9).
     */
    fun of(property: PropertyIr): TypeRef {
        val reference = property.declaration.relation == PropertyRelation.REFERENCE
        return if (reference) identified(property.type) ?: property.type else property.type
    }

    /**
     * Returns [type] with its entity replaced by the identity of that entity, also when the entity is an element.
     *
     * The result is `null` when [type] names no entity or union of entities. It is also `null` when the identity is not
     * one property.
     */
    fun identified(type: TypeRef): TypeRef? {
        val named = type.innermost as? TypeRef.Named ?: return null
        return identity(named.name).singleOrNull()?.let { type.holding(it.type) }
    }

    /** Returns this type with [innermost] in place of its innermost type. */
    private fun TypeRef.holding(innermost: TypeRef): TypeRef =
        when (this) {
            is TypeRef.ListOf -> copy(element = element.holding(innermost))
            is TypeRef.SetOf -> copy(element = element.holding(innermost))
            is TypeRef.MapOf -> copy(value = value.holding(innermost))
            else -> innermost
        }

    /**
     * Returns the properties that identify the entity [name], or the entities of the union [name].
     *
     * The result is empty for any other type.
     */
    fun identity(name: String): List<PropertyIr> =
        when (val type = ir.types[name]) {
            is TypeIr.Entity -> type.identity
            is TypeIr.Union -> type.properties.values.toList()
            else -> emptyList()
        }

    /**
     * Returns whether the property [name] of [type] can be null.
     *
     * A property of a projection can be null when a property on its path can be null. That also holds when the path
     * goes through a list or set whose elements can be null.
     */
    fun nullable(
        type: TypeIr,
        name: String,
    ): Boolean =
        if (type is TypeIr.Projection) {
            nullableAt(ir.types.getValue(type.source.name), type.paths.getValue(name))
        } else {
            type.properties.getValue(name).nullable
        }

    private fun nullableAt(
        owner: TypeIr,
        path: String,
    ): Boolean {
        val segment = path.substringBefore('.')
        val rest = path.substringAfter('.', "")
        val nullable = nullable(owner, segment)
        if (nullable || rest.isEmpty()) {
            return nullable
        }

        // A path goes on through the elements of a list or set (M2.10), which name a type with properties.
        val type = owner.properties.getValue(segment).type
        return type.nullableContent || nullableAt(ir.types.getValue((type.innermost as TypeRef.Named).name), rest)
    }

    /**
     * Returns the discriminators of the unions that [type] is a variant of, with the values that they give it.
     *
     * A generated class does not have them, also when the type declares them itself: the class already tells which
     * variant it is (K2.8).
     */
    fun discriminators(type: TypeIr): Map<String, List<String>> =
        ir.types.values
            .filterIsInstance<TypeIr.Union>()
            .flatMap { union ->
                union.variants
                    .filterValues { it.name == type.name }
                    .keys
                    .map { union.discriminator to it }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, values) -> values.distinct() }
}
