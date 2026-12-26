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
import dev.buijs.rialto.core.model.api.TypeExpression.Scalar

/**
 * Finds the Kotlin types of the contract.
 *
 * A scalar is a type of Kotlin or Java. A named type is its domain class, as [names] gives it.
 *
 * [unnamed] collects each type or enum member that has no name. The code that would use such a name is never written,
 * because the pass reports the problem (`RIALTO-G006`).
 */
internal class KotlinTypes(
    private val ir: ContractIr,
    private val names: DomainNames,
) {
    private val held = HeldTypes(ir)

    private val missing = linkedMapOf<String, String>()

    /** The reason for each type, shape or enum member without a domain class, by its pointer into the contract. */
    val unnamed: Map<String, String>
        get() = missing

    /** Returns the domain class of the type or shape [name] of the contract. */
    fun domainClass(name: String): String {
        val className = names.className(name)
        val reason =
            when {
                className == null -> "has no class in the type index: export it from the authored code"
                // Kotlin imports no class from the root package, so code in a package cannot name it.
                '.' !in className -> "has the class $className without a package, which generated code cannot name"
                else -> return className
            }

        val (section, kind) = if (name in ir.shapes) "shapes" to "Shape" else "types" to "Type"
        missing["/$section/$name"] = "$kind $name $reason"
        return "$UNNAMED.$name"
    }

    /** Returns the class [name] that Fabrio generates into the domain itself, such as a command. */
    fun generatedClass(name: String): String = "${names.generatedPackage}.$name"

    /** Returns the Kotlin type of [type], where a named type is its domain class. */
    fun kotlin(type: TypeRef): KotlinType =
        when (type) {
            is TypeRef.Scalar -> KotlinType.Simple(scalar(type.name))
            is TypeRef.Named -> KotlinType.Simple(domainClass(type.name))
            is TypeRef.ListOf -> KotlinType.ListOf(kotlin(type.element), nullableItems = type.nullableElements)
            is TypeRef.SetOf -> KotlinType.SetOf(kotlin(type.element), type.nullableElements)
            is TypeRef.MapOf -> KotlinType.MapOf(kotlin(type.key), kotlin(type.value), type.nullableValues)
        }

    /**
     * Returns the field that the domain class of [owner] has for its property [name].
     *
     * A generated class holds a `relation: reference` as [HeldTypes] describes. An authored class holds it as the
     * contract has it. The export then writes the type of the property, which is the entity itself or the type of its
     * identity (D3.9).
     */
    fun field(
        owner: TypeIr,
        name: String,
    ): FieldSpec {
        // An authored variant can hold its discriminator as any other value; a generated one has it as a constant.
        if (names is DomainNames.Generated && name in held.discriminators(owner)) {
            return FieldSpec(KotlinType.Simple(scalar(Scalar.STRING)), constant = true)
        }

        val property = owner.properties.getValue(name)
        val nullable = held.nullable(owner, name)
        val type = held.of(property)
        return if (names is DomainNames.Generated || type == property.type) {
            field(type, nullable)
        } else {
            val entity = (property.type.innermost as TypeRef.Named).name
            val identity = Identity(held.identity(entity).single().name, kotlin(type.innermost))
            field(type, nullable).copy(type = kotlin(property.type), identity = identity)
        }
    }

    /** Returns the type that the domain class holds for [property], as [HeldTypes] describes. */
    fun held(property: PropertyIr): TypeRef = held.of(property)

    /**
     * Returns a field of [type].
     *
     * The field has the type that a value class wraps, or the way in which an enum is matched.
     */
    fun field(
        type: TypeRef,
        nullable: Boolean,
    ): FieldSpec {
        val innermost = type.innermost as? TypeRef.Named
        val wraps = innermost?.let { (ir.types[it.name] as? TypeIr.Value)?.wraps }
        return FieldSpec(
            kotlin(type),
            nullable,
            wraps = wraps?.let(::kotlin),
            enum = innermost?.let(::enum),
            keyEnum = ((type as? TypeRef.MapOf)?.key as? TypeRef.Named)?.let(::enum),
        )
    }

    /** Returns the type that holds the identity of the entity or entities in [type], or `null` when there are none. */
    fun identified(type: TypeRef): TypeRef? = held.identified(type)

    /** Returns the properties that a generated class of [type] has as a constant, the discriminators of its unions. */
    fun discriminators(type: TypeIr): Set<String> = held.discriminators(type)

    /** Returns whether [union] maps toward the domain, which a union with an entity does not. */
    fun mapsTowardDomain(union: TypeIr.Union): Boolean =
        union.variants.values.none { ir.types[it.name] is TypeIr.Entity }

    /** Returns how the domain enum [type] matches its values, or `null` when [type] is no enum. */
    private fun enum(type: TypeRef.Named): DomainEnum? {
        val enum = ir.types[type.name] as? TypeIr.Enum ?: return null
        return DomainEnum(
            sealed = names.isSealed(enum),
            constants = enum.members.associateWith { constant(enum, it) },
            holder = names.holder(enum),
            factory = names is DomainNames.Generated,
        )
    }

    /** Returns the name that the [member] of [enum] has in Kotlin after `<Type>.`. */
    private fun constant(
        enum: TypeIr.Enum,
        member: String,
    ): String =
        names.member(enum, member) ?: run {
            missing["/types/${enum.name}"] =
                "Enum ${enum.name} has no constant for '$member' in the type index: export it from the authored code"
            member
        }

    companion object {
        private const val ANY = "kotlin.Any"

        /**
         * The package of a class that the type index does not have.
         *
         * It is never written, because the pass then rejects the contract.
         */
        private const val UNNAMED = "unnamed"

        /**
         * Returns the fully qualified Kotlin or Java type of the scalar [name], which is `kotlin.Any` for `json`.
         *
         * A `binary` has no type yet. `DomainSupportCheck` rejects it by its `maxSize`, and `MappingSupportCheck`
         * rejects a mapping of it.
         */
        fun scalar(name: String): String = SCALARS.getValue(name)

        private val SCALARS =
            mapOf(
                Scalar.BOOLEAN to "kotlin.Boolean",
                Scalar.INT32 to "kotlin.Int",
                Scalar.INT64 to "kotlin.Long",
                Scalar.DECIMAL to "java.math.BigDecimal",
                Scalar.FLOAT64 to "kotlin.Double",
                Scalar.STRING to "kotlin.String",
                Scalar.UUID to "java.util.UUID",
                Scalar.DATE to "java.time.LocalDate",
                Scalar.LOCAL_TIME to "java.time.LocalTime",
                Scalar.LOCAL_DATE_TIME to "java.time.LocalDateTime",
                Scalar.INSTANT to "java.time.Instant",
                Scalar.OFFSET_DATE_TIME to "java.time.OffsetDateTime",
                Scalar.ZONED_DATE_TIME to "java.time.ZonedDateTime",
                Scalar.DURATION to "java.time.Duration",
                Scalar.PERIOD to "java.time.Period",
                Scalar.BYTES to "kotlin.ByteArray",
                Scalar.JSON to ANY,
            )
    }
}
