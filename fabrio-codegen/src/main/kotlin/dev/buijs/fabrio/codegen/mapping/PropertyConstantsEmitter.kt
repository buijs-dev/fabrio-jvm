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
import dev.buijs.fabrio.codegen.emit.LICENSE_HEADER
import dev.buijs.fabrio.codegen.emit.generatedKDoc
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kotlinPath
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.pipeline.Contributions
import dev.buijs.fabrio.codegen.pipeline.Emitter

/** Writes the file `<Schema>Properties.kt` for each [PropertyConstants], with its constants in an `internal object`. */
internal object PropertyConstantsEmitter : Emitter {
    override val name: String = "mapping.property-constants"

    override fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile> = contributions[PROPERTY_CONSTANTS].orEmpty().map(::file)

    private fun file(constants: PropertyConstants): GeneratedFile {
        val objectName = constants.objectName
        val description =
            """
            |Generated property name constants for the ${constants.schema} OpenAPI schema -
            |reusable as an `@RestProperty` argument instead of a raw string literal, e.g.
            |`@RestProperty($objectName.${identifier(constants.example)})`.
            """.trimMargin()

        val content =
            buildString {
                appendLine(LICENSE_HEADER)
                appendLine("package ${constants.packageName}")
                appendLine()
                appendLine(generatedKDoc(description))
                appendLine("internal object $objectName {")
                constants.constants.forEach { constant ->
                    appendLine("    const val ${identifier(constant.name)} = ${kotlinString(constant.property)}")
                }

                appendLine("}")
            }

        return GeneratedFile(kotlinPath(constants.packageName, objectName), content)
    }
}
