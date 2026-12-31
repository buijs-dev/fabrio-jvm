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

import dev.buijs.fabrio.codegen.api.GeneratedFile
import dev.buijs.fabrio.codegen.emit.CONVERTERS
import dev.buijs.fabrio.codegen.emit.KotlinFile
import dev.buijs.fabrio.codegen.emit.MAPPING_EXCEPTION
import dev.buijs.fabrio.codegen.emit.generatedHeader
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kotlinPath
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.emit.nested
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.pipeline.Contributions
import dev.buijs.fabrio.codegen.pipeline.Emitter
import dev.buijs.fabrio.codegen.types.KotlinType

/**
 * Writes the file `<Model>Mappers.kt` for each mapped schema of each source in [MAPPERS].
 *
 * The file has an extension function for each direction of the [TargetMapping], such as `Match.toMatchV1()` and
 * `MatchV1.toMatch()`. A union gets one `when` over its variants for each direction.
 *
 * When the model or a nested model has custom mappings, the file also has the interface `<Model>Mapping`. The functions
 * then take an implementation of that interface.
 *
 * The functions and interfaces are internal, because the domain classes are usually internal to the service.
 */
internal object MapperEmitter : Emitter {
    override val name: String = "mapping.mappers"

    override fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile> = contributions[MAPPERS].orEmpty().flatMap(::files)

    private fun files(index: MappingIndex): List<GeneratedFile> {
        val interfaces = index.interfaces().toMap()
        val source = index.source
        val models = index.mappings.map { it to MapperFile(index, it, interfaces[it]).render() }
        val unions = index.unions.map { it to UnionMapperFile(index, it, interfaces[it]).render() }
        return (models + unions).map { (mapper, content) ->
            GeneratedFile(kotlinPath(source.packageName, "${mapper.baseName}Mappers"), content)
        }
    }
}

/**
 * Writes the file of the mapper [mapping].
 *
 * Its functions take the interface [contract] when there is one.
 */
private class MapperFile(
    private val index: MappingIndex,
    private val mapping: Mapping,
    private val contract: MappingInterface?,
) {
    private val target = mapping.target

    // The functions extend the model or the class, of which every property is in scope, also one that is not mapped.
    private val names = MapperLocals.names(mapping.propertyNames)

    private val parameter = contract?.let { "mapping: ${it.name}" }.orEmpty()

    fun render(): String {
        val header =
            generatedHeader(
                source = index.source.inputSpec,
                origin = "the spec or the contract",
                warnings = listOf("RedundantNullableReturnType", "UNNECESSARY_SAFE_CALL", "ktlint"),
            )

        val declarations = listOfNotNull(contract?.let(::renderInterface), toDto(), toTarget())
        return KotlinFile(header, index.source.packageName, names).content(declarations.joinToString("\n\n"))
    }

    private fun renderInterface(contract: MappingInterface): String {
        val extends = if (contract.supertypes.isEmpty()) "" else " : ${contract.supertypes.joinToString()}"
        // An interface that only extends others has no functions.
        val functions =
            contract.functions.joinToString("") { "\n\nfun ${it.name}(source: ${it.sourceType}): ${it.returnType}" }

        return """
            |/** The fields of [${mapping.dto}] the application maps itself (`customMappings`). */
            |internal interface ${contract.simpleName}$extends {${functions.nested(4)}
            |}
            """.trimMargin()
    }

    /**
     * Returns the function toward the wire, or `null` when the mapping has none.
     *
     * The function builds the wire model with named arguments.
     */
    private fun toDto(): String? {
        if (!mapping.maps(toDto = true)) {
            return null
        }

        val dto = mapping.dto
        val model = names.expression(dto)
        val arguments =
            mapping.wireValues
                .map { (property, value) -> "\n${identifier(property.name)} = ${wireValue(property, value)}," }
                .joinToString("")

        return """
            |/** Maps this [${target.className}] to the API model [$dto]. */
            |internal fun ${target.className}.${mapping.function(toDto = true)}($parameter): $dto {
            |    val source = this
            |    return $model(${arguments.nested(8)}
            |    )
            |}
            """.trimMargin()
    }

    private fun wireValue(
        property: WireProperty,
        value: MappedValue?,
    ): String {
        val constant = target.dtoConstants[property.specName]?.first()
        return when {
            constant != null -> discriminator(property, constant)
            value != null -> Conversion(value, index, names, MAPPING).toWire(domainValue(value))
            else -> property.present("$MAPPING.${property.name}ToDto(source)")
        }
    }

    /** Returns the expression for the domain [value], which is a text for a discriminator that the class does not have. */
    private fun domainValue(value: MappedValue): String =
        value.spec.constants
            .firstOrNull()
            ?.let(::kotlinString) ?: "source.${identifier(value.field)}"

    /**
     * Returns the discriminator [value] of a union variant as the class of [property].
     *
     * That class is an enum when the schema declares one, and otherwise the class of its `format`.
     */
    private fun discriminator(
        property: WireProperty,
        value: String,
    ): String {
        val type = property.type
        val located = kotlinString("${mapping.schema}.${property.specName} (${mapping.name(toDto = true)})")
        val converted =
            when {
                type is KotlinType.InlineEnum -> {
                    val constant = WireNaming.enumConstant(value)
                    val name = kotlinString(if (constant.equals(value, ignoreCase = true)) value else constant)
                    "${names.expression(CONVERTERS)}.enumByName<${type.source}>($name, $located)"
                }
                WireFormat.of(type) != null -> {
                    val converter = ScalarConversions.of("kotlin.String", type.source)
                    "${names.expression(converter.function)}(${kotlinString(value)}, $located)"
                }
                else -> {
                    kotlinString(value)
                }
            }

        return property.present(converted)
    }

    /** Returns the expression [value] in the form in which the model holds this property. */
    private fun WireProperty.present(value: String): String =
        presence?.let { "${names.expression(it)}.of($value)" } ?: value

    /**
     * Returns the function toward the domain, or `null` when the mapping has none.
     *
     * The function builds the domain class with named arguments.
     */
    private fun toTarget(): String? {
        if (!mapping.maps(toDto = false)) {
            return null
        }

        val className = target.className
        val value = names.expression(className) + arguments()

        return """
            |/** Maps this API model [${mapping.dto}] to the domain class [$className]. */
            |internal fun ${mapping.dto}.${mapping.function(toDto = false)}($parameter): $className =
            |    ${value.nested(4)}
            """.trimMargin()
    }

    /**
     * Returns the named arguments of the domain class between parentheses.
     *
     * The result is empty for a value without properties, because that value is an object.
     */
    private fun arguments(): String {
        if (mapping.isObject) {
            return ""
        }

        val arguments =
            mapping.arguments
                .mapNotNull { (field, argument) -> argument(field, argument)?.let { "\n${identifier(field)} = $it," } }
                .joinToString("")

        return """
            |(${arguments.nested(4)}
            |)
            """.trimMargin()
    }

    /** Returns what the class gets for [field], or `null` when it gets nothing. */
    private fun argument(
        field: String,
        argument: Argument,
    ): String? =
        when (argument) {
            is Argument.Read -> read(argument.value)
            Argument.Authored -> custom(field)
            Argument.Null -> "null"
            // The pass rejects a field that needs a value: only a patch leaves one out.
            else -> null
        }

    private fun read(value: MappedValue): String =
        if (value.field in target.customs) {
            custom(value.field)
        } else {
            Conversion(value, index, names, MAPPING).toDomain("this.${identifier(value.property.name)}")
        }

    private fun custom(field: String): String = "$MAPPING.${field}ToTarget(this)"

    private companion object {
        /** The parameter of a mapper that holds the custom mappings. */
        const val MAPPING = "mapping"
    }
}

/**
 * Writes the file of the mapper [mapper] of a union.
 *
 * Each direction that the union maps gets a `when` over the variants (M3.10).
 */
private class UnionMapperFile(
    private val index: MappingIndex,
    private val mapper: UnionMapper,
    private val contract: MappingInterface?,
) {
    private val union = mapper.union

    // The functions extend the union, and read it as a variant in the branch of that variant.
    private val names = MapperLocals.names(mapper.propertyNames)

    // The functions take the interface of the union when a variant takes one, and pass it on to the variants.
    private val parameter = contract?.let { "mapping: ${it.name}" }.orEmpty()

    fun render(): String {
        val header = generatedHeader(index.source.inputSpec, origin = "the contract")
        val declarations = listOfNotNull(contract?.let(::renderInterface), toTarget(), toDto())
        return KotlinFile(header, index.source.packageName, names).content(declarations.joinToString("\n\n"))
    }

    private fun renderInterface(contract: MappingInterface): String =
        """
        |/** The fields of the variants of [${mapper.dto}] the application maps itself (`customMappings`). */
        |internal interface ${contract.simpleName} : ${contract.supertypes.joinToString()}
        """.trimMargin()

    private fun toTarget(): String? {
        if (!union.toTarget) {
            return null
        }

        val cases =
            union.variants.map { variant ->
                val value = if (variant.empty) names.expression(variant.variantClass) else call(variant, toDto = false)
                "is ${index.source.models.getValue(variant.apiSchema).className} -> $value"
            }

        // Two values of one schema that give one variant have one branch.
        val branches = cases.distinct()

        val message = $$"\"$${union.union}: unknown variant ${this::class.simpleName}\""
        val unknown = "else -> throw ${names.expression(MAPPING_EXCEPTION)}($message)"
        val function = function(mapper.dto, union.unionClass, toDto = false, branches + unknown)
        return """
            |/** Maps this API model [${mapper.dto}] to the domain union [${union.unionClass}] by its variant. */
            |${function.nested(0)}
            """.trimMargin()
    }

    // Also a variant without properties maps through its own mapper, which sets its discriminator.
    private fun toDto(): String? {
        if (!union.toDto) {
            return null
        }

        val cases = union.variants.map { "is ${it.variantClass} -> ${call(it, toDto = true)}" }
        val function = function(union.unionClass, mapper.dto, toDto = true, cases)
        return """
            |/** Maps this domain union [${union.unionClass}] to the API model [${mapper.dto}] by its variant. */
            |${function.nested(0)}
            """.trimMargin()
    }

    private fun function(
        from: String,
        to: String,
        toDto: Boolean,
        cases: List<String>,
    ): String =
        """
        |internal fun $from.${mapper.function(toDto)}($parameter): $to =
        |    when (this) {
        |        ${cases.joinToString("\n").nested(8)}
        |    }
        """.trimMargin()

    private fun call(
        variant: UnionVariant,
        toDto: Boolean,
    ): String {
        val nested = index.mapper(mapper.variant(variant, toDto))
        val argument = if (index.needsMapping(nested)) "mapping" else ""
        return "this.${nested.function(toDto)}($argument)"
    }
}
