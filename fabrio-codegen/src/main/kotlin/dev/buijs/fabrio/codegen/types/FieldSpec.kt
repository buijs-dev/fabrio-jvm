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

import dev.buijs.fabrio.codegen.emit.PATCH_FIELD
import dev.buijs.rialto.core.model.api.MappingConverterScope
import dev.buijs.rialto.core.model.api.MappingDuplicatePolicy

/**
 * One field of a domain class, with its [type] and whether it is [nullable].
 *
 * @property constants the values of a discriminator that a variant of a union declares but its generated class does not
 * have. The mapper writes the value itself, and reads none. There is more than one when two unions give another value,
 * which [dev.buijs.fabrio.codegen.mapping.UnionConflicts] rejects. The list is empty for a field that the class has.
 * @property identity the identity that is sent for a `relation: reference`, when an authored class holds the entity
 * itself
 * @property wraps the type that a value class holds in its property `value`, also for the value class of [identity]
 * @property patch whether the field is a `PatchField` of [type], where an absent wire property is `Unset`
 * @property toDtoConverter the external converter from the domain value to the wire value (M3.7)
 * @property toTargetConverter the external converter from the wire value to the domain value (M3.7)
 * @property onDuplicate what happens to duplicates in a list that maps to this set, or to two wire keys of one domain
 * key (M4.5)
 * @property members the pairs of members as the mapping declares them (M3.5). In a mapping in one direction, two values
 * of one side may have the same counterpart.
 * @property fallback the domain member for a wire value outside [members]
 * @property dtoFallback the wire value for a domain value outside [members], in a mapping toward the wire
 * @property enum how the values of a domain enum are matched, or `null` for another type
 * @property keyEnum how the keys of a map are matched when they are a domain enum, or `null` for another type
 * @property keepUnknown whether [enum] keeps a wire value outside [members] in its holder (`unknown: keep`, M3.5)
 */
internal data class FieldSpec(
    val type: KotlinType,
    val nullable: Boolean = false,
    val constants: List<String> = emptyList(),
    val identity: Identity? = null,
    val wraps: KotlinType? = null,
    val patch: Boolean = false,
    val toDtoConverter: ExternalConverter? = null,
    val toTargetConverter: ExternalConverter? = null,
    val onDuplicate: MappingDuplicatePolicy? = null,
    val members: List<MemberPair> = emptyList(),
    val fallback: String? = null,
    val dtoFallback: String? = null,
    val enum: DomainEnum? = null,
    val keepUnknown: Boolean = false,
    val keyEnum: DomainEnum? = null,
) {
    /**
     * Whether the mapping declares how the values of an enum correspond (M3.5).
     *
     * It does so with members, or with a rule for any other value.
     */
    val relatesMembers: Boolean
        get() {
            val others = keepUnknown || listOfNotNull(fallback, dtoFallback).isNotEmpty()
            return others || members.isNotEmpty()
        }

    /**
     * The members of [enum] that the mapping does not name, each as its own text.
     *
     * With `unknown: keep` they go to the wire as that text (M3.5). Without that rule the list is empty.
     */
    val keptMembers: List<MemberPair>
        get() {
            val named = members.map { it.member }.toSet()
            return enum?.ownMembers.orEmpty().filter { keepUnknown && it.member !in named }
        }

    /**
     * Returns the members of [keptMembers] whose text the mapping reads as another member, with that other member.
     *
     * In a mapping in both directions such a member would come back as the other one. The map is empty when a converter
     * maps one of the directions.
     *
     * [read] returns the value that a text stands for on the wire, or `null` when the text has no value there. Two
     * texts can stand for one value, such as a `uuid` in upper case and in lower case.
     */
    fun misreadMembers(read: (String) -> Any?): Map<String, String> {
        val converters = listOfNotNull(toDtoConverter, toTargetConverter)
        val declared = if (converters.isEmpty()) members.associate { read(it.wire) to it.member } else emptyMap()
        val names = enum?.ownMembers.orEmpty().associate { it.member to it.wire }
        return keptMembers
            .mapNotNull { kept -> read(kept.wire)?.let(declared::get)?.let { kept.wire to names.getValue(it) } }
            .toMap()
    }

    /** The type of the field as Kotlin declares it. */
    val source: String
        get() {
            val held = type.source + if (nullable) "?" else ""
            return if (patch) "$PATCH_FIELD<$held>" else held
        }
}

/**
 * A value of an enum on the [wire], with the [member] of the domain that belongs to it (M3.5).
 *
 * The member is its constant in Kotlin, or a text when the field is text.
 */
internal data class MemberPair(
    val wire: String,
    val member: String,
)

/** The [property] of an entity that identifies it, and its [type]. */
internal data class Identity(
    val property: String,
    val type: KotlinType,
)

/**
 * The external converter [name] for one direction, whose `convert(value)` converts a value (M3.7).
 *
 * @property nullsPass whether the converter gets a null (`nulls: pass`). Otherwise a null stays null, and the converter
 * is not called (M3.9).
 * @property scope whether the converter is called once with the whole value or once per element. When it is `null`, the
 * types of both sides decide. A null that the converter returns for a required element fails, because an element is
 * never dropped (M4.4).
 */
internal data class ExternalConverter(
    val name: String,
    val nullsPass: Boolean,
    val scope: MappingConverterScope?,
)

/**
 * How a domain enum matches its values.
 *
 * @property sealed whether the members are classes that are matched with `is`, rather than constants of an `enum class`
 * @property constants the constant of each member of the contract after `<Type>.`, such as `Standard` or `Standard()`
 * @property holder the nested class that holds an unknown value, or `null` when the enum has none
 * @property factory whether `other(wire)` makes an unknown value. This is so for an enum that Fabrio generates, because
 * its holder has an `internal` constructor. An authored enum uses the constructor of its holder.
 */
internal data class DomainEnum(
    val sealed: Boolean,
    val constants: Map<String, String>,
    val holder: String?,
    val factory: Boolean,
) {
    /**
     * Each member with its own text, as `json` and the key of a map have it.
     *
     * No mapping relates such a member to another value.
     */
    val ownMembers: List<MemberPair>
        get() = constants.map { (member, constant) -> MemberPair(member, constant) }

    /** The function that makes an unknown value from its wire value, or `null` when the enum has none. */
    val unknown: String?
        get() = holder?.let { if (factory) "other" else it }
}
