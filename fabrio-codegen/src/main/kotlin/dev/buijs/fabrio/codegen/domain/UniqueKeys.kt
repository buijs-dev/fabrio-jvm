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
package dev.buijs.fabrio.codegen.domain

import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.ir.closure
import dev.buijs.fabrio.codegen.types.HeldTypes
import dev.buijs.rialto.core.model.api.TypeExpression.Scalar

/**
 * Finds the keys by which the elements of a list with `uniqueItems` compare as their JSON does (D3.8).
 *
 * Two entities compare by their identity. A value object that holds a `decimal`, `float64`, `bytes` or `json` compares
 * by its fields. Any other element compares as it is, and needs no key.
 *
 * The runtime compares a number by its value, also inside `json`, and bytes by their content.
 */
internal class UniqueKeys(
    private val ir: ContractIr,
    private val packageName: String,
) {
    private val held = HeldTypes(ir)

    /**
     * Returns the key of an element of [type], or `null` when the element needs none.
     *
     * The element itself can be null when [nullable] is set.
     */
    fun of(
        type: TypeRef,
        nullable: Boolean,
    ): UniqueKey? {
        val identity = (type as? TypeRef.Named)?.let { held.identity(it.name) }.orEmpty()
        if (identity.isNotEmpty()) {
            val subject = if (nullable) "e" else "it"
            val values = identity.map { comparable(Operand("$subject.${identifier(it.name)}"), it.type) }
            val key = values.singleOrNull() ?: "listOf(${values.joinToString()})"
            val property = identifier(identity.first().name)
            val lambda =
                when {
                    !nullable -> "{ $key }"
                    key == "$subject.$property" -> "{ it?.$property }"
                    else -> "{ it?.let { $subject -> $key } }"
                }

            return UniqueKey(lambda, functions(identity.map { it.type }))
        }

        val key = comparable(Operand("it", nullable), type)
        return if (key == "it") null else UniqueKey("{ $key }", functions(listOf(type)))
    }

    /**
     * Returns whether a value of [type] holds a scalar whose Kotlin class does not compare as JSON does (D3.8).
     *
     * Nested values count too, except those of an entity, which compares by its identity. Those of a union do not count
     * either, because it compares as it is.
     */
    private fun comparesAsJson(type: TypeRef): Boolean =
        reachable(listOf(type)).any { it is TypeRef.Scalar && it.name in COMPARED_AS_JSON }

    /**
     * Returns whether a value of [type] holds a union that needs a key but does not have one yet.
     *
     * Nested values count too. The union needs a key when a variant has a `decimal`, `bytes` or `json`. Without the
     * key, equal values would pass as distinct.
     *
     * A union that only has a `float64` is accepted, because only its `0.0` and `-0.0` would pass as distinct.
     */
    fun holdsUnionComparedAsJson(type: TypeRef): Boolean =
        closure(listOf(type), ::partsWithVariants).filter(::isUnion).any { union ->
            closure(listOf(union), ::partsWithVariants).any { it is TypeRef.Scalar && it.name in REJECTED_IN_UNION }
        }

    private fun isUnion(type: TypeRef): Boolean = type is TypeRef.Named && ir.types[type.name] is TypeIr.Union

    /** Returns the key functions for the values that can hold themselves, among all values inside [types]. */
    private fun functions(types: List<TypeRef>): List<UniqueKeyFunction> =
        reachable(types)
            .filterIsInstance<TypeRef.Named>()
            .filter { comparesAsJson(it) && holdsItself(it) }
            .distinct()
            .map { type ->
                UniqueKeyFunction("$packageName.${type.name}", fields(Operand("value"), ir.types.getValue(type.name)))
            }

    /** Returns whether a value of [type] can hold another value of the same type, directly or through others. */
    private fun holdsItself(type: TypeRef.Named): Boolean = type in reachable(parts(type))

    /**
     * Returns the key by which the value [x] of [type] compares as its JSON does.
     *
     * The key of a value object is the list of its fields. A value object that can hold itself uses its key function. A
     * collection has a key for each element, and anything else is its own key.
     */
    private fun comparable(
        x: Operand,
        type: TypeRef,
    ): String {
        if (!comparesAsJson(type)) {
            return x.text
        }

        return when (type) {
            is TypeRef.ListOf -> {
                elements(x, type.element, type.nullableElements)
            }
            is TypeRef.SetOf -> {
                elements(x, type.element, type.nullableElements) + "${x.call}toSet()"
            }
            is TypeRef.MapOf -> {
                val value = Operand("v${x.depth}", type.nullableValues, x.depth + 1)
                "${x.text}${x.call}mapValues { (_, ${value.text}) -> ${comparable(value, type.value)} }"
            }
            is TypeRef.Named -> {
                named(x, type)
            }
            is TypeRef.Scalar -> {
                x.text
            }
        }
    }

    /**
     * Returns the key of the collection [x], with the key of each [element].
     *
     * An element can be null when [nullable] is set.
     */
    private fun elements(
        x: Operand,
        element: TypeRef,
        nullable: Boolean,
    ): String {
        val each = Operand("e${x.depth}", nullable, x.depth + 1)
        return "${x.text}${x.call}map { ${each.text} -> ${comparable(each, element)} }"
    }

    private fun named(
        x: Operand,
        type: TypeRef.Named,
    ): String {
        // An entity compares by its identity and a union as it is, so neither has a scalar to compare here.
        val value = ir.types.getValue(type.name) as TypeIr.Value
        if (value.wraps != null) {
            return "${x.text}${x.call}value"
        }

        val subject = Operand(if (x.nullable) "v${x.depth}" else x.text, depth = x.depth + 1)
        val key = if (holdsItself(type)) "$KEY(${subject.text})" else fields(subject, value)
        return if (x.nullable) "${x.text}?.let { ${subject.text} -> $key }" else key
    }

    /** Returns the fields of the value object [x] of [type], as a list. */
    private fun fields(
        x: Operand,
        type: TypeIr,
    ): String {
        val fields =
            type.properties.values.filter { it.name !in held.discriminators(type) }.map { property ->
                val field = Operand("${x.text}.${identifier(property.name)}", property.nullable, x.depth)
                comparable(field, held.of(property))
            }

        return "listOf(${fields.joinToString()})"
    }

    /**
     * Returns the types of the values inside a value of [type], as far as the key compares them.
     *
     * The result is empty for an entity, which compares by its identity, and for a union, which compares as it is.
     */
    private fun parts(type: TypeRef): List<TypeRef> =
        when (type) {
            is TypeRef.Named -> parts(ir.types.getValue(type.name))
            else -> listOfNotNull(type.content)
        }

    private fun parts(type: TypeIr): List<TypeRef> =
        when (type) {
            is TypeIr.Value -> type.wraps?.let { listOf(it) } ?: type.properties.values.map(held::of)
            else -> emptyList()
        }

    /** Returns the types of the values inside a value of [type], where a union has the types of its variants. */
    private fun partsWithVariants(type: TypeRef): List<TypeRef> {
        val union = (type as? TypeRef.Named)?.let { ir.types[it.name] as? TypeIr.Union }
        return union?.variants?.values?.toList() ?: parts(type)
    }

    /** Returns [types] and the types of all values inside them, each once. */
    private fun reachable(types: List<TypeRef>): Set<TypeRef> = closure(types, ::parts)

    companion object {
        /**
         * The function that returns the key of a value that can hold itself.
         *
         * Each such type has a function of its own.
         */
        const val KEY: String = "key"

        /** The scalars that a union in a list with `uniqueItems` cannot hold yet, because a union has no key. */
        private val REJECTED_IN_UNION = setOf(Scalar.DECIMAL, Scalar.BYTES, Scalar.JSON)

        /**
         * The scalars whose Kotlin class does not compare as JSON does (D3.8).
         *
         * - A `BigDecimal` sees `1` and `1.0` as different, also inside `json`.
         * - A `Double` sees `0.0` and `-0.0` as different.
         * - A `ByteArray` compares by reference.
         */
        private val COMPARED_AS_JSON = REJECTED_IN_UNION + Scalar.FLOAT64
    }
}

/**
 * A value in the expression of a key, where [text] is the expression that reads it.
 *
 * The value can be null when [nullable] is set. [depth] is how deep the value is in the key, which gives each nested
 * lambda a name of its own.
 */
private data class Operand(
    val text: String,
    val nullable: Boolean = false,
    val depth: Int = 0,
) {
    /** The operator that calls a member of the value. */
    val call: String
        get() = if (nullable) "?." else "."
}

/**
 * The key of an element as a [lambda] for the runtime.
 *
 * [functions] are the key functions that the lambda calls, directly or through each other.
 */
internal data class UniqueKey(
    val lambda: String,
    val functions: List<UniqueKeyFunction>,
)

/** The function `key(value)` of the class [type], whose body is the [key] of a value that can hold itself. */
internal data class UniqueKeyFunction(
    val type: String,
    val key: String,
)
