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

/**
 * The mapper of [union] by its variants, in the file `<baseName>Mappers.kt` (M3.10).
 *
 * The mapper takes an interface when one of its variants takes one. That interface extends the interfaces of the
 * variants, and the mapper passes it on to them.
 */
internal class UnionMapper(
    source: SourceMappers,
    val union: UnionMapping,
    override val baseName: String,
) : Mapper {
    /**
     * The Kotlin names of the properties of the union on both sides, and of its variants on the wire.
     *
     * The properties of a variant are in scope in the branch of that variant.
     */
    val propertyNames: Set<String> =
        (union.variants.map { it.apiSchema } + union.schema)
            .map(source.models::getValue)
            .flatMap { model -> model.properties.map { it.name } }
            .toSet() + union.properties

    override val schema: String = union.schema

    override val domainClass: String = union.unionClass

    override val pointer: String = union.pointer

    override val dto: String = source.models.getValue(schema).className

    override val mappingInterface: String = "${source.packageName}.${baseName}Mapping"

    override val hasCustom: Boolean = false

    // Rialto requires a mapping of each variant in each direction of the union (M3.10).
    override val nested: List<NestedModel> =
        listOf(true, false).filter(::maps).flatMap { toDto -> union.variants.map { variant(it, toDto) } }

    override fun maps(toDto: Boolean): Boolean = if (toDto) union.toDto else union.toTarget

    /** Returns the model of [variant] in the union, toward the wire when [toDto] is set and else toward the domain. */
    fun variant(
        variant: UnionVariant,
        toDto: Boolean,
    ): NestedModel = NestedModel(variant.apiSchema, variant.variantClass, toDto, "$schema (mapping of the union)")
}
