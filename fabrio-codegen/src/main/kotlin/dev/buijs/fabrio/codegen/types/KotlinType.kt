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

/** A fully qualified Kotlin type, as a wire model or a domain class has it. */
internal sealed interface KotlinType {
    /** The type as it is written in Kotlin source. */
    val source: String

    /** A class or primitive, such as `java.util.UUID` or `kotlin.Int`. */
    data class Simple(
        val name: String,
    ) : KotlinType {
        override val source: String
            get() = name
    }

    /**
     * A list of [item]s, where an element may be null when [nullableItems] is set, as in `list<T?>`.
     *
     * [unique] is set when the schema has `uniqueItems`. The wire model still holds a list then.
     */
    data class ListOf(
        val item: KotlinType,
        val unique: Boolean = false,
        val nullableItems: Boolean = false,
    ) : KotlinType {
        override val source: String
            get() = "kotlin.collections.List<${item.source}${mark(nullableItems)}>"
    }

    /** A set of [item]s, the `set<T>` of the contract, where an element may be null when [nullableItems] is set. */
    data class SetOf(
        val item: KotlinType,
        val nullableItems: Boolean = false,
    ) : KotlinType {
        override val source: String
            get() = "kotlin.collections.Set<${item.source}${mark(nullableItems)}>"
    }

    /**
     * A map of [key]s to [value]s, where a value may be null when [nullableValues] is set.
     *
     * This is a `map<K, V>` of the contract, or an `object` with `additionalProperties` on the wire. A key on the wire
     * is always text.
     */
    data class MapOf(
        val key: KotlinType,
        val value: KotlinType,
        val nullableValues: Boolean = false,
    ) : KotlinType {
        override val source: String
            get() = "kotlin.collections.Map<${key.source}, ${value.source}${mark(nullableValues)}>"
    }

    /** Another model of the source, by the name of its [schema]. */
    data class Model(
        val schema: String,
        val className: String,
    ) : KotlinType {
        override val source: String
            get() = className
    }

    /**
     * An enum of the source, with its [values] in the document.
     *
     * The enum is nested in its model, such as `MatchV1.StatusEnum`, or a schema of its own.
     */
    data class InlineEnum(
        val className: String,
        val values: List<String>,
    ) : KotlinType {
        override val source: String
            get() = className
    }

    /** The element of a list or set or the value of a map, and `null` for another type. */
    val element: KotlinType?
        get() =
            when (this) {
                is ListOf -> item
                is SetOf -> item
                is MapOf -> value
                else -> null
            }

    /**
     * Whether an element of this list or set, or a value of this map, may be null.
     *
     * It is `false` for another type.
     */
    val elementNullable: Boolean
        get() =
            when (this) {
                is ListOf -> nullableItems
                is SetOf -> nullableItems
                is MapOf -> nullableValues
                else -> false
            }

    /** The type inside all collections, which is this type itself when it is no collection. */
    val innermost: KotlinType
        get() = element?.innermost ?: this

    /** Returns this list or set with [element] as its element, or [element] itself for another type. */
    fun withElement(element: KotlinType): KotlinType =
        when (this) {
            is ListOf -> copy(item = element)
            is SetOf -> copy(item = element)
            else -> element
        }

    companion object {
        /** The type of any value, which is `json` in the contract and a schema without a type on the wire. */
        val ANY: KotlinType = Simple("kotlin.Any")

        private fun mark(nullable: Boolean): String = if (nullable) "?" else ""
    }
}
