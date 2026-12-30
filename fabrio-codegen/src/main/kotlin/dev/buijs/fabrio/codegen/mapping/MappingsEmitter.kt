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
import dev.buijs.fabrio.codegen.emit.FIELD_ERROR
import dev.buijs.fabrio.codegen.emit.FileNames
import dev.buijs.fabrio.codegen.emit.KotlinFile
import dev.buijs.fabrio.codegen.emit.LICENSE_HEADER
import dev.buijs.fabrio.codegen.emit.PATCH_FIELD
import dev.buijs.fabrio.codegen.emit.VALIDATION_EXCEPTION
import dev.buijs.fabrio.codegen.emit.generatedKDoc
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kotlinPath
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.emit.lowerFirst
import dev.buijs.fabrio.codegen.emit.nested
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.pipeline.Contributions
import dev.buijs.fabrio.codegen.pipeline.Emitter

/**
 * Writes the `@Singleton` class `<Model>Mappings` for each interface `<Model>Mapping` of [MapperEmitter].
 *
 * The class stands next to the domain class. It implements the identities that a command links, and the fields of a
 * replacing update. An interface that extends another interface delegates to the class of that other interface.
 *
 * A property that the contract marks `custom` goes through the interface `<Model>CustomMapping`, which the application
 * implements.
 */
internal object MappingsEmitter : Emitter {
    override val name: String = "mapping.mappings"

    override fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile> = contributions[MAPPERS].orEmpty().flatMap(::files)

    private fun files(index: MappingIndex): List<GeneratedFile> {
        val classes =
            index.interfaces().associate { (mapper, contract) ->
                contract.name to
                    MappingsClass(index, mapper, contract)
            }

        return classes.values.flatMap { it.files(classes) }
    }
}

private const val SINGLETON = "jakarta.inject.Singleton"

/** The constructor property that holds the custom mappings of the application. */
private const val CUSTOM_MAPPING = "customMapping"

/**
 * Writes the class `<Model>Mappings` that implements the interface [contract] of [mapper].
 *
 * The class of a union has no functions of its own, because it delegates to the classes of its variants.
 */
private class MappingsClass(
    private val index: MappingIndex,
    private val mapper: Mapper,
    val contract: MappingInterface,
) {
    val packageName: String = mapper.domainClass.substringBeforeLast('.')

    val simpleName: String = "${contract.simpleName}s"

    val paramName: String = simpleName.lowerFirst()

    private val authoredName: String = contract.simpleName.removeSuffix("Mapping") + "CustomMapping"

    private val imports = sortedSetOf(SINGLETON)

    private val names = MapperLocals.names(setOf(CUSTOM_MAPPING))

    fun files(classes: Map<String, MappingsClass>): List<GeneratedFile> {
        val authored = contract.functions.filter { it.custom == CustomMapping.Authored }
        val files = mutableListOf(GeneratedFile(kotlinPath(packageName, simpleName), render(classes, authored)))
        if (authored.isNotEmpty()) {
            files += GeneratedFile(kotlinPath(packageName, authoredName), renderAuthored(authored))
        }

        return files
    }

    private fun render(
        classes: Map<String, MappingsClass>,
        authored: List<MappingFunction>,
    ): String {
        val delegates = contract.supertypes.map(classes::getValue)
        // The class of a union has no functions, and then has an empty line between its braces.
        val functions =
            "\n" +
                contract.functions.joinToString("\n\n") { function ->
                    val signature = "${function.name}(source: ${function.sourceType}): ${function.returnType}"
                    "override fun $signature =\n    ${body(function)}"
                }

        val supertypes = listOf(contract.name) + delegates.map { "${it.contract.name} by ${it.paramName}" }
        imports += delegates.map { "${it.packageName}.${it.simpleName}" }

        val description = generatedKDoc("The custom mappings of `${contract.simpleName}`, which Rialto generated.")
        val declaration =
            """
            |${description.nested(0)}
            |@Singleton
            |internal class $simpleName${parameters(delegates, authored).nested(0)}
            |    : ${supertypes.joinToString()} {${functions.nested(4)}
            |}
            """.trimMargin()

        val otherPackages = imports.filterNot { it.substringBeforeLast('.') == packageName }
        return KotlinFile(LICENSE_HEADER, packageName, names, otherPackages).content(declaration)
    }

    /** Returns the constructor parameters between parentheses, or an empty text when the class needs none. */
    private fun parameters(
        delegates: List<MappingsClass>,
        authored: List<MappingFunction>,
    ): String {
        val parameters =
            listOfNotNull("private val $CUSTOM_MAPPING: $authoredName,".takeIf { authored.isNotEmpty() }) +
                delegates.map { "private val ${it.paramName}: ${it.simpleName}," }

        if (parameters.isEmpty()) {
            return ""
        }

        return """
            |(
            |    ${parameters.joinToString("\n").nested(4)}
            |)
            """.trimMargin()
    }

    private fun renderAuthored(authored: List<MappingFunction>): String {
        val functions = authored.joinToString("\n") { "fun ${it.name}(source: ${it.sourceType}): ${it.returnType}" }
        val declaration =
            """
            |/**
            | * Implement this interface as one application CDI bean (@ApplicationScoped).
            | * A missing implementation fails the Quarkus build: unsatisfied dependency.
            | */
            |public interface $authoredName {
            |    ${functions.nested(4)}
            |}
            """.trimMargin()

        return KotlinFile(LICENSE_HEADER, packageName, FileNames { false }).content(declaration)
    }

    private fun body(function: MappingFunction): String {
        // Only a field with a property on the wire is an identity or a replacement: the pass rejects another.
        val value = function.value
        return when (val custom = function.custom) {
            CustomMapping.Authored -> "$CUSTOM_MAPPING.${function.name}(source)"
            is CustomMapping.Identities -> identities(custom, value!!)
            is CustomMapping.Replace -> replace(custom, value!!)
        }
    }

    /**
     * Returns the conversion of [value], and imports the mapper of the model in that value.
     *
     * The import is needed because the mapper is in another package.
     */
    private fun conversion(value: MappedValue): Conversion {
        imports += mapper.dto
        value.nested?.let { imports += "${index.source.packageName}.${index.mapper(it).function(toDto = false)}" }
        return Conversion(value, index, names, mapping = "this")
    }

    private fun MappedValue.read(): String = "source.${identifier(property.name)}"

    /**
     * Returns the identities as they are sent.
     *
     * A create command holds the list that the schema requires, and a patch sets that list.
     */
    private fun identities(
        custom: CustomMapping.Identities,
        value: MappedValue,
    ): String {
        val read = value.read()
        val conversion = conversion(value)
        val present = value.property.presence != null
        return when {
            custom.patch && present && value.isPlainPatch(conversion) -> "$read.toPatchField { it }"
            custom.patch || present -> conversion.toDomain(read)
            else -> conversion.convert("checkNotNull($read)", sourceNullable = false, value.spec.nullable)
        }
    }

    /**
     * Returns a field of a replacing update, which is always set.
     *
     * The mapper rejects a required value that is missing.
     */
    private fun replace(
        custom: CustomMapping.Replace,
        value: MappedValue,
    ): String {
        imports += PATCH_FIELD
        val conversion = conversion(value)
        val name = value.read()
        if (!custom.required) {
            imports += "$packageName.replaceValue"
            val sent = conversion.convert("$name.replaceValue()", sourceNullable = true, targetNullable = true)
            return "PatchField.Value($sent)"
        }

        val read =
            if (value.property.presence == null) {
                name
            } else {
                imports += "$packageName.replaceValue"
                "$name.replaceValue()"
            }

        // A converter that takes null decides what a missing value becomes (M3.9).
        if (value.converter?.nullsPass == true) {
            return "PatchField.Value(${conversion.convert(read, sourceNullable = true, targetNullable = false)})"
        }

        val property = kotlinString(value.property.specName)
        val error = "${names.expression(FIELD_ERROR)}($property, \"required\")"
        val missing = "throw ${names.expression(VALIDATION_EXCEPTION)}(listOf($error))"
        val sent = conversion.convert("($read ?: $missing)", sourceNullable = false, targetNullable = false)
        return "PatchField.Value($sent)"
    }

    /** Returns whether a patch sets the identities as they are sent, without converting them. */
    private fun MappedValue.isPlainPatch(conversion: Conversion): Boolean {
        val sent = conversion.convert("it", sourceNullable = property.nullable, targetNullable = spec.nullable)
        return sent == "it"
    }
}
