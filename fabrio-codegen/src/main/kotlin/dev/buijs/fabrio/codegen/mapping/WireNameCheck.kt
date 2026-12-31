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

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.emit.isIdentifier
import dev.buijs.fabrio.codegen.emit.isName
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.MappingSide
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.pipeline.Check
import dev.buijs.fabrio.codegen.pipeline.Reporter
import dev.buijs.fabrio.codegen.types.KotlinType
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.model.api.SourceKind
import dev.buijs.rialto.core.sources.api.SchemaDialect

/**
 * Rejects the names of an OpenAPI document that do not give a Kotlin name of their own (`RIALTO-G012`).
 *
 * Without this check, one of two equal names would be left out, or the generated code would not compile.
 *
 * **Classes.** Two schemas may not give one class, such as `order-item` and `order_item`. This also holds for two
 * sources with one model package. A schema may not give a class that is no name in Kotlin, such as `1thing`.
 *
 * **Constants.** Two properties of a schema may not give one constant, such as `statusCode` and `status_code`.
 *
 * **Mapped schemas.** Each property must give a Kotlin name of its own, unlike `line1` and `line_1`. Each value of an
 * enum must give a constant of its own, unlike `in-review` and `in_review`. Two enums of a schema may not give one class.
 *
 * The options `propertyNaming` and `nameMappings` decide the name of a property.
 */
internal class WireNameCheck(
    private val options: FabrioOptions,
) : Check {
    override val name: String = "mapping.names"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        val sources =
            ir.sources.values
                .filterIsInstance<SourceIr.Document>()
                .filter { it.kind == SourceKind.OPENAPI }
                // Without its packages a source has no class names to check, and OptionsCheck already rejects it.
                .filter { options.missingPackages(it.name).isEmpty() }
                .map { NamedSource(ir, it, options) }

        fun reject(
            message: String,
            source: NamedSource,
        ) = reporter.report(Severity.ERROR, ID, message, "/sources/${source.name}")

        val classes = sources.flatMap { source -> source.models.map { it to source } }.groupBy { it.first.className }
        classes.values.filter { it.size > 1 }.forEach { shared ->
            val (last, source) = shared.last()
            val schemas = shared.map { (model, source) -> "`${model.schema}` of ${source.name}" }
            reject("The schemas ${schemas.listed()} give one Kotlin class, ${last.simpleName}", source)
        }

        sources.forEach { source ->
            source.models.filterNot { isName(it.simpleName) }.forEach {
                reject("The schema `${it.schema}` gives the class ${it.simpleName}, which is no name in Kotlin", source)
            }

            val constants = source.models.flatMap { sharedConstants(source, it) }
            val mapped = source.mapped.flatMap { sharedNames(source, it) + withoutName(it) + sharedMembers(it) }
            (constants + mapped).forEach { reject(it, source) }
        }
    }

    /** Returns the messages for properties that [model] declares itself and that would share a constant. */
    private fun sharedConstants(
        source: NamedSource,
        model: WireModel,
    ): List<String> =
        shared(model, source.declared(model), Rule("properties", "constant", source.naming::propertyConstant))

    /**
     * Returns the messages for properties of [model] that would share a Kotlin name.
     *
     * Properties with a name of their own can still share the class of an inline enum, which is in Pascal case with every
     * `propertyNaming`.
     */
    private fun sharedNames(
        source: NamedSource,
        model: WireModel,
    ): List<String> {
        val names =
            shared(
                model,
                model.properties.map { it.specName },
                Rule("properties", "Kotlin name", source.naming::propertyName),
            )
        val enums = model.properties.filter { it.type.innermost is KotlinType.InlineEnum }.distinctBy { it.name }
        val inline =
            enums.filter {
                (it.type.innermost as KotlinType.InlineEnum).className ==
                    source.naming.inlineEnumName(model.className, it.specName)
            }

        return names +
            shared(
                model,
                inline.map { it.specName },
                Rule("properties", "enum") { source.naming.inlineEnumName(model.simpleName, it) },
            )
    }

    private fun withoutName(model: WireModel): List<String> =
        model.properties.filterNot { isIdentifier(it.name) }.map {
            "The property `${it.specName}` of the schema `${model.schema}` gives no name in Kotlin"
        }

    private fun sharedMembers(model: WireModel): List<String> =
        model.properties.flatMap { property ->
            val values = (property.type.innermost as? KotlinType.InlineEnum)?.values.orEmpty()
            shared(model, values, Rule("values of `${property.specName}`", "constant", WireNaming::enumConstant))
        }

    /** Returns a message for each name that two or more of [names] give by [rule]. */
    private fun shared(
        model: WireModel,
        names: List<String>,
        rule: Rule,
    ): List<String> =
        names.groupBy(rule.name).filterValues { it.size > 1 }.map { (name, same) ->
            val listed = same.map { "`$it`" }.listed()
            "The ${rule.what} $listed of the schema `${model.schema}` give one ${rule.kind}, $name"
        }

    /** Returns two or more names as one text, such as `a, b and c`. */
    private fun List<String>.listed(): String = "${dropLast(1).joinToString()} and ${last()}"

    /**
     * A rule by which each of [what] in a schema gives a [name] in Kotlin.
     *
     * [kind] is the kind of that name, for the message.
     */
    private class Rule(
        val what: String,
        val kind: String,
        val name: (String) -> String,
    )

    private companion object {
        const val ID = "RIALTO-G012"
    }
}

/**
 * Returns the wire models of [document], an OpenAPI source of [ir].
 *
 * The options of the source decide the names of the models.
 */
private class NamedSource(
    ir: ContractIr,
    private val document: SourceIr.Document,
    options: FabrioOptions,
) {
    val name: String = document.name

    private val dialect = SchemaDialect.of(document.kind, document.document.root)

    val naming = WireNaming(options.apiFor(name))

    val models: List<WireModel> = WireModelReader(naming, document.document, dialect).read().values.toList()

    private val sides: Set<String> =
        ir.mappings
            .flatMap { listOf(it.source, it.target) }
            .filterIsInstance<MappingSide.Element>()
            .filter { it.reference.source == name }
            .map { it.reference.pointer }
            .toSet()

    /** The models of the schemas that a mapping names. */
    val mapped: List<WireModel> = models.filter { "/components/schemas/${it.schema}" in sides }

    /** Returns the names of the properties that the schema of [model] declares itself, not those of an `allOf`. */
    fun declared(model: WireModel): List<String> =
        document.document.root
            .path("components")
            .path("schemas")
            .path(model.schema)
            .path("properties")
            .propertyNames()
            .toList()
}
