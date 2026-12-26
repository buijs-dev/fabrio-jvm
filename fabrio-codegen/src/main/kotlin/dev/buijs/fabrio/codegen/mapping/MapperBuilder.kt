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

import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.MappingIr
import dev.buijs.fabrio.codegen.ir.MappingSide
import dev.buijs.fabrio.codegen.ir.ShapeIr
import dev.buijs.fabrio.codegen.ir.ShapePropertyIr
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.pipeline.ApiOptions
import dev.buijs.fabrio.codegen.types.ExternalConverter
import dev.buijs.fabrio.codegen.types.FieldSpec
import dev.buijs.fabrio.codegen.types.KotlinType
import dev.buijs.fabrio.codegen.types.KotlinTypes
import dev.buijs.fabrio.codegen.types.MemberPair
import dev.buijs.rialto.core.model.api.MappingConverter
import dev.buijs.rialto.core.model.api.MappingConverterNulls
import dev.buijs.rialto.core.model.api.MappingDirection
import dev.buijs.rialto.core.model.api.MappingProperty
import dev.buijs.rialto.core.model.api.ShapeAs
import dev.buijs.rialto.core.model.api.ShapeCommand
import dev.buijs.rialto.core.model.api.ShapeRole
import dev.buijs.rialto.core.model.api.ShapeUpdateStrategy
import dev.buijs.rialto.core.sources.api.SchemaDialect
import tools.jackson.databind.JsonNode

/** A pair that maps, of the [schema] of the source and the contract type or shape [contract]. */
internal data class MappedPair(
    val schema: String,
    val contract: String,
)

/** The mapping at [pointer] between a schema of the source and a contract type or shape. */
private data class Entry(
    val mapping: MappingIr,
    val pointer: String,
    val pair: MappedPair,
    /** Whether the schema is the source of the mapping. */
    val forward: Boolean,
) {
    /** The direction of the entry, seen from the wire model. */
    val direction: MapperDirection
        get() =
            when (mapping.direction) {
                MappingDirection.BOTH -> MapperDirection.BOTH
                MappingDirection.TO_TARGET -> if (forward) MapperDirection.TO_TARGET else MapperDirection.TO_DTO
                MappingDirection.TO_SOURCE -> if (forward) MapperDirection.TO_DTO else MapperDirection.TO_TARGET
            }
}

/** Builds the [SourceMappers] of one OpenAPI [source]. */
internal class MapperBuilder(
    private val ir: ContractIr,
    private val source: SourceIr.Document,
    private val api: ApiOptions,
    private val types: KotlinTypes,
) {
    private val naming = WireNaming(api.modelPackage, api.modelNameSuffix)

    /** The schemas of the document by name. */
    private val schemas: JsonNode =
        source.document.root
            .path("components")
            .path("schemas")

    private val models =
        WireModelReader(naming, source.document, SchemaDialect.of(source.kind, source.document.root)).read()

    private val entries: List<Entry> = ir.mappings.mapIndexedNotNull(::entry)

    /** The first mapping of each pair, because a pair maps once, in one or both directions (M1.2). */
    private val mapped: Map<MappedPair, Entry> = entries.reversed().associateBy { it.pair }

    /** The pairs that an earlier mapping already maps, by the pointer of the later mapping. */
    val repeated: Map<String, MappedPair> =
        entries.filter { mapped[it.pair] != it }.associate { it.pointer to it.pair }

    /**
     * The shapes that another shape sends `as: command`, which are the commands of children.
     *
     * `CapabilityCheck` rejects a shape that sends another `as: [identity, command]`.
     */
    private val children: Set<String> =
        ir.shapes.values
            .flatMap { it.properties.values }
            .filter { it.declaration.asForm == ShapeAs.COMMAND }
            .mapNotNull { it.shape }
            .toSet()

    fun build(): SourceMappers {
        val unique = entries.filter { mapped[it.pair] == it }
        val unions = unique.mapNotNull(::union)
        val discriminators = Discriminators(unions, schemas, models)
        val targets =
            unique.mapNotNull(::target).map { target -> target.copy(dtoConstants = discriminators.of(target)) }

        return SourceMappers(
            inputSpec = source.declaration.path,
            packageName = "${api.modelPackage}.mapper",
            models = models,
            targets = targets.sortedWith(compareBy({ it.schema }, { it.className })),
            unions = unions,
        )
    }

    private fun entry(
        index: Int,
        mapping: MappingIr,
    ): Entry? {
        val sourceSchema = mapping.source.schema()
        val forward = sourceSchema != null
        val schema = sourceSchema ?: mapping.target.schema() ?: return null
        // The other side is a contract type or shape: MappingSupportCheck rejects a mapping of two schemas.
        val other = if (forward) mapping.target else mapping.source
        val contract = (other as MappingSide.Contract).declaration.name
        return Entry(mapping, "/mappings/$index", MappedPair(schema, contract), forward)
    }

    /**
     * Returns the schema of this side, or `null` when the side is no schema of the source.
     *
     * The OpenAPI side of a mapping is always one of `components.schemas` (K1.13).
     */
    private fun MappingSide.schema(): String? {
        val reference = (this as? MappingSide.Element)?.reference ?: return null
        return reference.pointer.removePrefix(SCHEMAS).takeIf { reference.source == source.name }
    }

    /**
     * Returns the domain class that the schema of [entry] maps to.
     *
     * The result is `null` for a union, and for a direction in which Fabrio maps no value of that kind.
     */
    private fun target(entry: Entry): TargetMapping? {
        val shape = ir.shapes[entry.pair.contract]
        if (shape != null) {
            return command(entry, shape).takeIf { entry.direction.toTarget }
        }

        val type = ir.types.getValue(entry.pair.contract)
        val direction =
            when (type) {
                is TypeIr.Entity -> MapperDirection.TO_DTO.takeIf { entry.direction.toDto }
                is TypeIr.Value, is TypeIr.Projection -> entry.direction
                else -> null
            } ?: return null

        val fields = type.properties.keys.associateWith { name -> TargetField(name, types.field(type, name)) }
        return target(entry, types.domainClass(type.name), direction, fields)
            .copy(constants = types.discriminators(type))
    }

    /** Returns the target of [entry], with the rules of the mapping applied to its [fields]. */
    private fun target(
        entry: Entry,
        className: String,
        direction: MapperDirection,
        fields: Map<String, TargetField>,
    ): TargetMapping {
        val rules = entry.mapping.declaration.properties
        val links =
            rules.mapNotNull { (key, rule) ->
                val path = rule.sourcePath
                // A rule names the property of the contract: a command can hold it under another name, such as `zoneId`.
                fields[if (entry.forward) key else path ?: key]?.let { field ->
                    Link(if (entry.forward) path ?: key else key, field.name, rule.applied(field.spec, entry.forward))
                }
            }

        val linked = links.map { it.field }.toSet()
        val renamed =
            fields.filter { (name, field) -> field.name != name && field.name !in linked }.map { (name, field) ->
                Link(name, field.name, field.spec)
            }

        // The format does not let a `custom` property name a `source`: its key is the property of both sides.
        val authored = rules.filterValues { it.custom }.keys.map { (fields[it]?.name ?: it) to CustomMapping.Authored }
        val own = fields.values.mapNotNull { field -> field.custom?.let { field.name to it } }
        return TargetMapping(
            schema = entry.pair.schema,
            className = className,
            pointer = entry.pointer,
            direction = direction,
            fields = fields.values.associate { it.name to it.spec },
            ignore = entry.mapping.declaration.ignore,
            links = links + renamed,
            customs = (own + authored).toMap(),
        )
    }

    /**
     * Returns the command that a shape maps to (L1).
     *
     * A create shape maps to `Create<Source>Command`, an update shape to `Update<Source>`, and any other shape to
     * itself. The fields are the caller properties of the shape.
     *
     * An update is a patch, unless the shape is the command of a child. Another shape then sends it `as: command`.
     */
    private fun command(
        entry: Entry,
        shape: ShapeIr,
    ): TargetMapping {
        val child = shape.name in children
        val patch = shape.declaration.command == ShapeCommand.UPDATE && !child
        val replace = patch && shape.declaration.strategy == ShapeUpdateStrategy.REPLACE
        val fields =
            shape.properties.filterValues { it.declaration.role == ShapeRole.CALLER }.mapValues { (_, property) ->
                val field = commandField(shape, property, child)
                val links = property.declaration.asForm == ShapeAs.IDENTITY && field.spec.type.isCollection()
                field.copy(
                    spec = field.spec.copy(patch = patch),
                    custom =
                        when {
                            replace -> CustomMapping.Replace(required = !field.spec.nullable)
                            links -> CustomMapping.Identities(patch)
                            else -> null
                        },
                )
            }

        return target(entry, commandClass(shape), MapperDirection.TO_TARGET, fields)
    }

    /**
     * Returns the field of the command for [property].
     *
     * A reference that is sent `as: identity` holds the identity of its entity, named `<property>Id` when there is one
     * entity. A reference that is sent `as: command` holds the command of its shape.
     *
     * The identity of a [child] is optional, because a child without an identity is new.
     */
    private fun commandField(
        shape: ShapeIr,
        property: ShapePropertyIr,
        child: Boolean,
    ): TargetField {
        // A shape names only properties of its source type: rialto rejects another.
        val source = property.source!!
        val identity = (ir.types[shape.source.name] as? TypeIr.Entity)?.declaration?.identity.orEmpty()
        val optionalIdentity = child && property.name in identity
        val nullable = source.nullable || optionalIdentity
        val identified = types.identified(source.type).takeIf { property.declaration.asForm == ShapeAs.IDENTITY }
        return when {
            identified != null -> {
                val name = if (identified.content == null) "${property.name}Id" else property.name
                TargetField(name, types.field(identified, nullable))
            }
            property.declaration.asForm == ShapeAs.COMMAND -> {
                // A property sent `as: command` names its shape (D4.2).
                val command = KotlinType.Simple(commandClass(ir.shape(property.shape!!)))
                TargetField(property.name, FieldSpec(types.kotlin(source.type).withElement(command), nullable))
            }
            else -> {
                TargetField(property.name, types.field(types.held(source), nullable))
            }
        }
    }

    private fun commandClass(shape: ShapeIr): String =
        when (shape.declaration.command) {
            ShapeCommand.CREATE -> types.generatedClass("Create${shape.source.name}Command")
            ShapeCommand.UPDATE -> types.generatedClass("Update${shape.source.name}")
            null -> types.domainClass(shape.name)
        }

    private fun KotlinType.isCollection(): Boolean = this is KotlinType.ListOf || this is KotlinType.SetOf

    private fun union(entry: Entry): UnionMapping? {
        val union = ir.types[entry.pair.contract] as? TypeIr.Union ?: return null
        val direction = entry.direction
        val toTarget = direction.toTarget && types.mapsTowardDomain(union)
        // A union of entities toward the domain only maps nothing, as an entity does.
        if (!direction.toDto && !toTarget) {
            return null
        }

        val apiMapping = discriminator(entry.pair.schema).path("mapping")
        val variants = entry.mapping.declaration.variants
        // Per contract value, its wire values: the variants of the entry map the source's values to the target's, where
        // toward the target only two may give one. A mapping of a union lists them all (M3.10), but toward the domain
        // only: a variant without a wire value is never made from the wire, so it has no pair.
        val apiValues =
            if (entry.forward) {
                variants.entries.groupBy({ it.value }, { it.key })
            } else {
                variants.mapValues { listOf(it.value) }
            }

        val declared =
            union.variants.flatMap { (value, variant) -> apiValues[value].orEmpty().map { it to variant } }
        val pairs =
            declared.map { (apiValue, variant) ->
                // Without a discriminator mapping, a value is the name of its schema (OpenAPI 3.1, 4.8.25). Rialto
                // rejects a value that names no schema, and a variant without a mapping of its own (M3.10, M4.1).
                val schema = apiMapping.path(apiValue).asString(null)?.substringAfterLast('/') ?: apiValue
                UnionVariant(schema, apiValue, variant.name, types.domainClass(variant.name), isEmpty(variant))
            }

        return UnionMapping(
            schema = entry.pair.schema,
            pointer = entry.pointer,
            union = union.name,
            unionClass = types.domainClass(union.name),
            discriminator = discriminator(entry.pair.schema).path("propertyName").asString(""),
            toDto = direction.toDto,
            toTarget = toTarget,
            variants = pairs,
            properties = union.properties.keys + union.discriminator,
        )
    }

    /**
     * Returns whether [variant] is a value object with nothing but its discriminator.
     *
     * Rialto rejects a variant that wraps a scalar (D2.6, `RIALTO-P002`).
     */
    private fun isEmpty(variant: TypeRef.Named): Boolean {
        val type = ir.type(variant.name)
        return type is TypeIr.Value && type.properties.isEmpty()
    }

    private fun discriminator(name: String): JsonNode = schemas.path(name).path("discriminator")

    private companion object {
        const val SCHEMAS = "/components/schemas/"
    }
}

/** A field of a domain class as the contract gives it, before the rules of a mapping apply. */
private data class TargetField(
    val name: String,
    val spec: FieldSpec,
    val custom: CustomMapping? = null,
)

/**
 * Returns [spec] with this rule of a mapping applied to it (M3).
 *
 * The wire is the source of the mapping when [forward] is set, and otherwise the target.
 */
private fun MappingProperty.applied(
    spec: FieldSpec,
    forward: Boolean,
): FieldSpec {
    fun constant(member: String): String = spec.enum?.constants?.getValue(member) ?: member

    // Every pair as declared: toward the target only, two values of the source may give one of the target (M3.5).
    val pairs =
        members.map { (source, target) ->
            if (forward) MemberPair(source, constant(target)) else MemberPair(target, constant(source))
        }

    return spec.copy(
        toTargetConverter = converter?.of(forward),
        toDtoConverter = converter?.of(!forward),
        onDuplicate = onDuplicate,
        members = pairs,
        // A fallback applies toward the target of the mapping only (M3.5).
        fallback = fallback?.takeIf { forward }?.let(::constant),
        dtoFallback = fallback?.takeUnless { forward },
        keepUnknown = keepsUnknown,
    )
}

/**
 * Returns the converter toward the target when [toTarget] is set, and otherwise the converter toward the source.
 *
 * The converter does not get a null unless the mapping declares `nulls: pass`.
 */
private fun MappingConverter.of(toTarget: Boolean): ExternalConverter? {
    val name = (if (toTarget) this.toTarget else toSource) ?: return null
    return ExternalConverter(name, nullsPass = nulls == MappingConverterNulls.PASS, scope = scope)
}
