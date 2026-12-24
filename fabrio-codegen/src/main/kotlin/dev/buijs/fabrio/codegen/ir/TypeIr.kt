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

import dev.buijs.rialto.core.model.api.Property
import dev.buijs.rialto.core.model.api.Shape
import dev.buijs.rialto.core.model.api.ShapeProperty
import dev.buijs.rialto.core.model.api.TypeDecl

/** The kind of a named type (K2). */
internal enum class TypeKind { ENTITY, VALUE, ENUM, UNION, PROJECTION }

/** The kind of this declaration as the IR names it, because its own `kind` is the text of the contract. */
internal val TypeDecl.typeKind: TypeKind
    get() =
        when (this) {
            is TypeDecl.Entity -> TypeKind.ENTITY
            is TypeDecl.Value -> TypeKind.VALUE
            is TypeDecl.Enum -> TypeKind.ENUM
            is TypeDecl.Union -> TypeKind.UNION
            is TypeDecl.Projection -> TypeKind.PROJECTION
        }

/** A type expression (K2.1), where each named type has its kind. */
internal sealed class TypeRef {
    data class Scalar(
        val name: String,
        val precision: Int? = null,
        val scale: Int? = null,
    ) : TypeRef()

    /** A type of the contract, whose declaration [ContractIr.type] returns. */
    data class Named(
        val name: String,
        val kind: TypeKind,
    ) : TypeRef()

    data class ListOf(
        val element: TypeRef,
        val nullableElements: Boolean,
    ) : TypeRef()

    data class SetOf(
        val element: TypeRef,
        val nullableElements: Boolean,
    ) : TypeRef()

    data class MapOf(
        val key: TypeRef,
        val value: TypeRef,
        val nullableValues: Boolean,
    ) : TypeRef()

    /**
     * The type of the elements of a list or set, or of the values of a map.
     *
     * It is `null` for any other type.
     */
    val content: TypeRef?
        get() =
            when (this) {
                is ListOf -> element
                is SetOf -> element
                is MapOf -> value
                else -> null
            }

    /** Whether the [content] may be null, which is `false` for a type without content. */
    val nullableContent: Boolean
        get() =
            when (this) {
                is ListOf -> nullableElements
                is SetOf -> nullableElements
                is MapOf -> nullableValues
                else -> false
            }

    /** The type inside all collections, which is this type itself when it is no collection. */
    val innermost: TypeRef
        get() = content?.innermost ?: this

    /** Returns the named types in this expression, in order. */
    fun named(): List<Named> =
        when (this) {
            is Scalar -> emptyList()
            is Named -> listOf(this)
            is ListOf -> element.named()
            is SetOf -> element.named()
            is MapOf -> key.named() + value.named()
        }
}

/** A property of an entity or value object, with its type resolved. */
internal data class PropertyIr(
    val name: String,
    /** The name of the type that declares the property. */
    val owner: String,
    val declaration: Property,
    val type: TypeRef,
) {
    val nullable: Boolean
        get() = declaration.nullable
}

/** A named type of the section `types` (K2), with its properties and references resolved. */
internal sealed class TypeIr {
    abstract val name: String
    abstract val declaration: TypeDecl

    val kind: TypeKind
        get() = declaration.typeKind

    /** The properties in the order of the contract, which are none for an enum. */
    open val properties: Map<String, PropertyIr>
        get() = emptyMap()

    data class Entity(
        override val name: String,
        override val declaration: TypeDecl.Entity,
        override val properties: Map<String, PropertyIr>,
    ) : TypeIr() {
        /** The identity properties (D2.2), in the order of `identity`. */
        val identity: List<PropertyIr>
            get() = declaration.identity.map(properties::getValue)
    }

    data class Value(
        override val name: String,
        override val declaration: TypeDecl.Value,
        override val properties: Map<String, PropertyIr>,
        /** The type that a single-value object wraps, or `null` for another value object. */
        val wraps: TypeRef?,
    ) : TypeIr()

    data class Enum(
        override val name: String,
        override val declaration: TypeDecl.Enum,
    ) : TypeIr() {
        val members: List<String>
            get() = declaration.members
    }

    data class Union(
        override val name: String,
        override val declaration: TypeDecl.Union,
        /** The variant type of each discriminator value. */
        val variants: Map<String, TypeRef.Named>,
        /**
         * The identity properties that every entity variant has with the same type (D2.6).
         *
         * They are the properties as the first entity variant declares them. The map is empty when no variant is an
         * entity.
         */
        override val properties: Map<String, PropertyIr>,
    ) : TypeIr() {
        /** The name of the property that holds the discriminator value. */
        val discriminator: String
            get() = declaration.discriminator
    }

    data class Projection(
        override val name: String,
        override val declaration: TypeDecl.Projection,
        /** The type that is projected. */
        val source: TypeRef.Named,
        /**
         * The property at the end of the source path of each projection property.
         *
         * For example, `priceOf: price` gives the `price` of the source, and `city: destination.city` gives the `city`
         * of the type of `destination`.
         */
        override val properties: Map<String, PropertyIr>,
    ) : TypeIr() {
        /** The path in the source of each projection property. */
        val paths: Map<String, String>
            get() = declaration.paths
    }
}

/** A property of a shape, with the property of the source type that it narrows (D3.5). */
internal data class ShapePropertyIr(
    val name: String,
    val declaration: ShapeProperty,
    /**
     * The property with the same name in the source type of the shape, or `null` when that type has none.
     *
     * It is always `null` for a shape of an enum, because an enum has no properties.
     */
    val source: PropertyIr?,
) {
    /** The name of the shape that carries the value, for `as: command` or a nested shape. */
    val shape: String?
        get() = declaration.shape
}

/**
 * A shape of the section `shapes` (D3).
 *
 * It is a view of a source type for a command or a response.
 */
internal data class ShapeIr(
    val name: String,
    val declaration: Shape,
    val source: TypeRef.Named,
    val properties: Map<String, ShapePropertyIr>,
)

/** The type or shape that the input, output or payload of an operation or event names. */
internal sealed class DeclarationRef {
    abstract val name: String

    data class Type(
        val type: TypeRef.Named,
    ) : DeclarationRef() {
        override val name: String
            get() = type.name
    }

    data class ShapeOf(
        override val name: String,
    ) : DeclarationRef()
}
