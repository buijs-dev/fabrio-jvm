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
package dev.buijs.fabrio.codegen.mapping

import dev.buijs.fabrio.codegen.pipeline.ContributionKey
import dev.buijs.fabrio.codegen.types.FieldSpec

/** The directions in which a [TargetMapping] gets mapper functions. */
internal enum class MapperDirection {
    /** Only from the domain class to the wire model. */
    TO_DTO,

    /** Only from the wire model to the domain class. */
    TO_TARGET,
    BOTH,
    ;

    val toDto: Boolean
        get() = this != TO_TARGET

    val toTarget: Boolean
        get() = this != TO_DTO
}

/**
 * The wire property [wire] and the domain field [field] that map to each other (M2.1).
 *
 * [spec] is the field with the rule of the mapping applied to it.
 */
internal data class Link(
    val wire: String,
    val field: String,
    val spec: FieldSpec,
)

/**
 * The mapping of the wire model of [schema] to the domain class [className], as declared at [pointer].
 *
 * @property fields the fields of the class by name, without the rules of the mapping
 * @property ignore the wire properties that the mapping leaves out
 * @property links the wire properties and fields that have a rule or map to each other under another name. Any other
 * property maps to the field with its own name.
 * @property customs what implements the custom mapping of each field that has one
 * @property dtoConstants the wire values of each discriminator, for a variant of a union. There is more than one value
 * when nothing says which to write, and [UnionConflicts] rejects that toward the wire.
 * @property constants the discriminators that the class of a variant has as properties, also when the wire has no
 * property with that name
 */
internal data class TargetMapping(
    val schema: String,
    val className: String,
    val pointer: String,
    val direction: MapperDirection,
    val fields: Map<String, FieldSpec>,
    val ignore: List<String>,
    val links: List<Link>,
    val customs: Map<String, CustomMapping>,
    val dtoConstants: Map<String, List<String>> = emptyMap(),
    val constants: Set<String> = emptySet(),
)

/**
 * What implements one custom mapping.
 *
 * The application implements it, or Fabrio does for the links and replacements of a command.
 */
internal sealed interface CustomMapping {
    /** A property that the contract marks `custom: true`, so that the application implements it. */
    data object Authored : CustomMapping

    /**
     * The identities of the entities that a command links, for a list that is sent `as: identity`.
     *
     * An update sets them as a [patch].
     */
    data class Identities(
        val patch: Boolean,
    ) : CustomMapping

    /**
     * A field of an update that replaces the entity.
     *
     * The field is always set. When it is [required], the mapper checks that the value is present.
     */
    data class Replace(
        val required: Boolean,
    ) : CustomMapping
}

/**
 * One variant of a [UnionMapping].
 *
 * The wire model of [apiSchema] has the discriminator [apiValue]. The domain class [variantClass] is that of the
 * contract type [variant].
 *
 * [empty] is set for a value object without properties, which is an object in Kotlin. Toward the domain the mapper
 * returns that object, and toward the wire it sets the discriminator.
 */
internal data class UnionVariant(
    val apiSchema: String,
    val apiValue: String,
    val variant: String,
    val variantClass: String,
    val empty: Boolean,
)

/**
 * A union of the contract that maps to the wire model of [schema] by its variant (M3.10).
 *
 * [pointer] is the place of the mapping in the contract. The wire tells the variants apart by the value of
 * [discriminator]. When the union only maps toward the domain, two values may give one variant.
 */
internal data class UnionMapping(
    val schema: String,
    val pointer: String,
    val union: String,
    val unionClass: String,
    val discriminator: String,
    val toDto: Boolean,
    val toTarget: Boolean,
    val variants: List<UnionVariant>,
    /** The properties that are read from the union itself, which are its discriminator and shared identity. */
    val properties: Set<String>,
)

/**
 * The mappers of one OpenAPI source, written in [packageName] next to the wire models.
 *
 * @property inputSpec the path of the source as the contract declares it, for the header of each file
 * @property models the wire models of the source, by schema
 * @property targets the domain classes that the schemas map to, ordered by schema and class. A schema can have more
 * than one.
 */
internal data class SourceMappers(
    val inputSpec: String,
    val packageName: String,
    val models: Map<String, WireModel>,
    val targets: List<TargetMapping>,
    val unions: List<UnionMapping>,
)

/** The mappers of every OpenAPI source, which are empty when the build names no package for its domain classes. */
internal val MAPPERS = ContributionKey.of<List<MappingIndex>>("mapping.mappers")
