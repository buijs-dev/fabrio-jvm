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

import dev.buijs.fabrio.codegen.types.ExternalConverter
import dev.buijs.fabrio.codegen.types.FieldSpec
import dev.buijs.fabrio.codegen.types.KotlinType

/**
 * One value that a mapper maps in one direction, between the wire [property] and the domain [field].
 *
 * [spec] is the field with the rules of the mapping applied to it.
 */
internal data class MappedValue(
    /** The schema that has the [property]. */
    val schema: String,
    val property: WireProperty,
    val field: String,
    val spec: FieldSpec,
    /** Whether the value maps toward the wire, rather than toward the domain. */
    val toDto: Boolean,
    /** The mapping and its direction, as the message of a failure names them (M5.2). */
    val mapping: String,
) {
    /** The external converter of this direction, or `null` when the field has none. */
    val converter: ExternalConverter?
        get() = if (toDto) spec.toDtoConverter else spec.toTargetConverter

    /** How often [converter] is called, or `null` when there is no converter. */
    val scope: ConverterScope?
        get() = converter?.let { ConverterScope(property.type, spec.type, it.scope) }

    /** The [converter] when it is called once with the whole value, and otherwise `null`. */
    val wholeConverter: ExternalConverter?
        get() = converter?.takeIf { ConverterScope(property.type, spec.type, it.scope).whole }

    /**
     * The model in this value that maps through its own mapper, or `null` when there is none.
     *
     * The value is the model itself, or a collection with the model as its element.
     */
    val nested: NestedModel?
        get() {
            val model = property.type.innermost as? KotlinType.Model
            val domain = spec.type.innermost
            // A value class has the form of what it wraps (M3.13); that of an identity is not the entity itself.
            val wrapped = if (spec.identity == null) spec.wraps else null
            // A converter maps the model itself, and `json` holds it as it is.
            return model?.takeIf { converter == null && KotlinType.ANY !in setOf(domain, wrapped) }?.let {
                NestedModel(it.schema, domain.source, toDto, "$schema.${property.specName} ($mapping)")
            }
        }
}

/** What a field of a domain class gets toward the domain. */
internal sealed interface Argument {
    /** A value of the wire, which the mapper or the function of a custom mapping converts. */
    data class Read(
        val value: MappedValue,
    ) : Argument

    /** The value that the application gives to a `custom` field without a property on the wire. */
    data object Authored : Argument

    /** A null, for a field that may be null and has no property in the schema. */
    data object Null : Argument

    /** Nothing, because a patch leaves the field as it is. */
    data object Unset : Argument

    /**
     * Nothing, although the class needs a value.
     *
     * [MapperPass] rejects the mapping for this [reason].
     */
    data class Missing(
        val reason: String,
    ) : Argument
}

/** The mapper between one wire model and the domain class of [target], in the file `<baseName>Mappers.kt`. */
internal class Mapping(
    source: SourceMappers,
    val target: TargetMapping,
    override val baseName: String,
) : Mapper {
    private val model: WireModel = source.models.getValue(target.schema)

    /** The Kotlin names of the properties of the wire model and the domain class, mapped or not. */
    val propertyNames: Set<String> =
        target.fields.keys + target.constants + model.properties.map { it.name }

    override val schema: String = target.schema

    override val domainClass: String = target.className

    override val pointer: String = target.pointer

    override val dto: String = model.className

    override val mappingInterface: String = "${source.packageName}.${baseName}Mapping"

    override val hasCustom: Boolean = target.customs.isNotEmpty()

    /** The fields that the class takes a value for, which are all fields but its constants. */
    private val fields: Map<String, FieldSpec> = target.fields.filterValues { !it.constant }

    /** The wire properties that this mapping maps, without the ignored properties that are not custom. */
    private val properties: List<WireProperty> =
        model.properties.filter { property ->
            // A mapping names a wire property as the schema has it, not by its Kotlin name.
            property.specName !in target.ignore || field(property) in target.customs
        }

    /** Whether the class takes no value at all, which makes it an object in Kotlin. */
    val isObject: Boolean = fields.isEmpty()

    /**
     * The domain value of each wire property that the mapper sets.
     *
     * The value is `null` for a custom mapping or a discriminator. An optional property that the domain does not have
     * is absent, so the model keeps its default.
     */
    val wireValues: Map<WireProperty, MappedValue?> =
        properties.filter(::hasWireValue).associateWith { property ->
            val field = field(property)
            val computed = property.specName in target.dtoConstants || field in target.customs
            if (computed) null else value(property, field, toDto = true)
        }

    /** What each field of the class gets toward the domain, in the order of the wire properties. */
    val arguments: Map<String, Argument> =
        fields.entries
            .sortedBy { (field, _) -> source(field)?.let(properties::indexOf) ?: properties.size }
            .associate { (field, spec) -> field to argument(field, spec) }

    /** The reason for each field that needs a value but gets none from the mapping. */
    val missing: Map<String, String> =
        arguments
            .filterValues { it is Argument.Missing }
            .filterKeys { maps(toDto = false) }
            .mapValues { (it.value as Argument.Missing).reason }

    /** The values that the mapper converts, in each direction of the mapping. */
    private val converted: List<MappedValue> = listOf(true, false).filter(::maps).flatMap(::converted)

    override val nested: List<NestedModel> = converted.mapNotNull { it.nested }

    /** The reason for each field whose converter should be called for each element, but cannot be. */
    val unscoped: Map<String, String> =
        converted.mapNotNull { value -> value.scope?.problem?.let { value.field to it } }.toMap()

    /**
     * The members of each enum field that would come back as another member, with that other member.
     *
     * This can only happen in a mapping in both directions ([FieldSpec.misreadMembers]).
     */
    val misread: Map<String, Map<String, String>> =
        converted
            .filter { target.direction == MapperDirection.BOTH }
            .associate { it.field to it.misreadMembers() }

    /**
     * Why the texts that the mapping declares for an enum or a discriminator do not fit the `format` of the wire.
     *
     * A problem that holds in both directions is listed once.
     */
    val misformatted: List<String> =
        (converted.flatMap { it.formatProblems() } + discriminatorProblems()).distinct()

    /** The functions of the custom mappings, in each direction that the mapping has. */
    val functions: List<MappingFunction> =
        properties.flatMap(::functions) +
            arguments
                .filterValues { it == Argument.Authored }
                .keys
                .filter { maps(toDto = false) }
                .map(::toTarget)

    override fun maps(toDto: Boolean): Boolean = if (toDto) target.direction.toDto else target.direction.toTarget

    /** Returns the mapping and its direction, as the message of a failure names them (M5.2). */
    fun name(toDto: Boolean): String {
        val domain = domainClass.substringAfterLast('.')
        return if (toDto) "mapping $domain -> $schema, toDto" else "mapping $schema -> $domain, toTarget"
    }

    /** Returns why a discriminator that the mapper writes does not fit the `format` of its schema. */
    private fun discriminatorProblems(): List<String> {
        val written = if (maps(toDto = true)) wireValues.keys else emptySet()
        return written.mapNotNull { property ->
            val constant = target.dtoConstants[property.specName]?.first()
            val format = WireFormat.of(property.type)
            if (constant == null || format == null) null else formatProblem(property.specName, constant, format)
        }
    }

    /** Returns the values that the mapper, or Fabrio for a command, converts in one direction. */
    private fun converted(toDto: Boolean): List<MappedValue> =
        if (toDto) {
            wireValues.values.filterNotNull()
        } else {
            arguments
                .filterKeys { target.customs[it] != CustomMapping.Authored }
                .values
                .filterIsInstance<Argument.Read>()
                .map { it.value }
        }

    /**
     * Returns the domain field that [property] maps to.
     *
     * That is the field that the mapping names, or else the contract property with the name in the schema. For example,
     * that name is `order_note`, not the Kotlin name `orderNote` of the wire model.
     */
    private fun field(property: WireProperty): String =
        target.links.firstOrNull { it.wire == property.specName }?.field ?: property.specName

    /**
     * Returns the wire property that the domain [field] is read from, or `null` when there is none.
     *
     * The property that the mapping names comes first, also when the schema has a property with the name of the field.
     */
    private fun source(field: String): WireProperty? {
        val wire = target.links.firstOrNull { it.field == field }?.wire ?: field
        return properties.firstOrNull { it.specName == wire }
    }

    /** Returns whether the mapper gives [property] a value toward the wire. */
    private fun hasWireValue(property: WireProperty): Boolean {
        val field = field(property)
        return property.specName in target.dtoConstants || field in target.customs || field in target.fields
    }

    private fun argument(
        field: String,
        spec: FieldSpec,
    ): Argument {
        val source = source(field)
        val custom = target.customs[field]
        return when {
            source != null -> read(value(source, field, toDto = false))
            custom == CustomMapping.Authored -> Argument.Authored
            // A replacing update sets every field, also one that may be null.
            custom is CustomMapping.Replace -> Argument.Missing(NO_PROPERTY)
            spec.patch -> Argument.Unset
            spec.nullable -> Argument.Null
            else -> Argument.Missing(NO_PROPERTY)
        }
    }

    /** Returns the [value] as an argument, unless it is the identity of an entity that the class holds itself. */
    private fun read(value: MappedValue): Argument {
        val identity = value.spec.identity
        val sent = value.property.type.innermost
        val mapped = value.converter != null || value.field in target.customs
        return when {
            identity == null || mapped -> Argument.Read(value)
            sent is KotlinType.Model -> Argument.Read(value)
            else -> Argument.Missing("the schema has only the identity of its entity, which gives no entity (M3.13)")
        }
    }

    private fun value(
        property: WireProperty,
        field: String,
        toDto: Boolean,
    ): MappedValue {
        val link = target.links.firstOrNull { it.wire == property.specName && it.field == field }
        val spec = link?.spec ?: target.fields.getValue(field)
        return MappedValue(schema, property, field, spec, toDto, name(toDto))
    }

    /** Returns the functions of the custom mapping of [property], which are none when it has no such mapping. */
    private fun functions(property: WireProperty): List<MappingFunction> {
        val custom = target.customs[field(property)]
        val type = property.type.source + if (property.kotlinNullable) "?" else ""
        val toDto = custom?.let { MappingFunction("${property.name}ToDto", domainClass, type, it, value = null) }
        // A custom property only the wire has maps toward the wire alone (M2.8).
        val toTarget =
            fields.keys.filter { it in target.customs && source(it) == property }.map(::toTarget)
        return listOfNotNull(toDto).filter { maps(toDto = true) } + toTarget.filter { maps(toDto = false) }
    }

    /** Returns the function that maps the custom [field] toward the domain. */
    private fun toTarget(field: String): MappingFunction {
        val value = (arguments.getValue(field) as? Argument.Read)?.value
        val type = fields.getValue(field).source
        return MappingFunction("${field}ToTarget", dto, type, target.customs.getValue(field), value)
    }

    private companion object {
        const val NO_PROPERTY = "the schema has no property for it (M2.1)"
    }
}
