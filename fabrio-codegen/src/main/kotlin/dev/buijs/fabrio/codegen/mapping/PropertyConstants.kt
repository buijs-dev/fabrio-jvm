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
import dev.buijs.fabrio.codegen.emit.toPascalCase
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.pipeline.ContributionKey
import dev.buijs.fabrio.codegen.pipeline.ContributionWriter
import dev.buijs.fabrio.codegen.pipeline.Pass
import dev.buijs.rialto.core.model.api.SourceKind

/**
 * The property names of one named schema of an OpenAPI source, as constants.
 *
 * The object [objectName] in [packageName] has one `const val` for each property. An authored mapping can use these
 * constants instead of strings.
 */
internal data class PropertyConstants(
    val packageName: String,
    val objectName: String,

    /** The name of the schema in `components.schemas`. */
    val schema: String,

    /**
     * The constants, sorted by name.
     *
     * [WireNameCheck] rejects two properties that would share a constant.
     */
    val constants: List<Constant>,

    /** The constant of the first property of the schema, for the example in the KDoc. */
    val example: String,
) {
    /** The constant [name], whose value is the [property] that it stands for. */
    data class Constant(
        val name: String,
        val property: String,
    )
}

/** The property constants of every named schema with properties, for every OpenAPI source. */
internal val PROPERTY_CONSTANTS = ContributionKey.of<List<PropertyConstants>>("mapping.property-constants")

/**
 * Collects [PROPERTY_CONSTANTS] for each schema of `components.schemas` that has `properties`.
 *
 * The sources are in the order of the contract, and the schemas in the order of their document. The object is named
 * `<Schema><modelNameSuffix>Properties`, in the package `properties` next to the models of the source.
 *
 * Only the `properties` of the schema itself count, not those of an `allOf`.
 */
internal class PropertyConstantsPass(
    private val options: FabrioOptions,
) : Pass {

    override val name: String = "mapping.property-constants"

    /** Empty, because the constants are an addition of Fabrio and no capability of the spec. */
    override val capabilities: Set<String> = emptySet()

    override fun contribute(
        ir: ContractIr,
        contributions: ContributionWriter,
    ) {
        val openApi =
            ir.sources.values
                .filterIsInstance<SourceIr.Document>()
                .filter { it.kind == SourceKind.OPENAPI }
        contributions.put(PROPERTY_CONSTANTS, openApi.flatMap(::constants))
    }

    private fun constants(source: SourceIr.Document): List<PropertyConstants> {
        val api = options.apiFor(source.name)
        val naming = WireNaming(api)
        return source.document.root
            .path(COMPONENTS)
            .path(SCHEMAS)
            .properties()
            .mapNotNull { (schema, node) ->
                val properties = node.path(PROPERTIES).propertyNames().toList()
                if (properties.isEmpty()) {
                    null
                } else {
                    PropertyConstants(
                        packageName = "${api.modelPackage}.properties",
                        schema = schema,
                        objectName = schema.toPascalCase() + api.modelNameSuffix + "Properties",
                        constants = constants(naming, properties),
                        example = naming.propertyConstant(properties.first()),
                    )
                }
            }
    }

    private fun constants(
        naming: WireNaming,
        properties: List<String>,
    ): List<PropertyConstants.Constant> =
        properties
            .map { PropertyConstants.Constant(naming.propertyConstant(it), it) }
            .sortedBy { it.name }

    private companion object {
        const val COMPONENTS = "components"
        const val SCHEMAS = "schemas"
        const val PROPERTIES = "properties"
    }
}
