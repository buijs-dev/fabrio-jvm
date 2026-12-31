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
package dev.buijs.fabrio.codegen.pipeline

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.emit.isIdentifier
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.index.api.TypeIndex
import dev.buijs.rialto.core.model.api.SourceKind

/**
 * Rejects [options] of the build that do not fit the contract or that Fabrio cannot use (`RIALTO-G014`).
 *
 * The mistake is in the build and not in the contract, so these errors have no location.
 *
 * **Unknown sources.** Every API source that the options name must exist in the contract. For example, a build sets
 * `shipmnt.modelPackage` for a source that is named `shipment`. Without this check, `shipment` would silently get the
 * options that hold for every source.
 *
 * **Packages.** Every OpenAPI source needs an `apiPackage` and a `modelPackage`. Every package must be a valid name, so
 * `com..example` is rejected.
 *
 * **Name mappings.** Every property that `nameMappings` renames must exist in a schema of its source, so that a typo is not
 * ignored.
 *
 * **Type index.** The file of a code-first build must exist and be a type index.
 */
internal class OptionsCheck(
    private val options: FabrioOptions,
) : Check {
    override val name: String = "options"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        val messages =
            unknownSources(ir) + missingPackages(ir) + invalidPackages() + unknownNames(ir) + unreadableIndex()
        messages.forEach { reporter.report(Severity.ERROR, ID, it, pointer = null) }
    }

    private fun unknownSources(ir: ContractIr): List<String> {
        val sources =
            ir.sources.values
                .filter { it.kind in API_KINDS }
                .map { it.name }
                .sorted()
        val known = sources.joinToString().ifEmpty { "none" }
        return options.apiOverrides.keys
            .filterNot { it in sources }
            .sorted()
            .map { "Options for $it, which the contract has no API source for; its API sources: $known" }
    }

    private fun missingPackages(ir: ContractIr): List<String> =
        ir.sources.values
            .filter { it.kind == SourceKind.OPENAPI }
            .map { it.name to options.missingPackages(it.name) }
            .filter { (_, missing) -> missing.isNotEmpty() }
            .map { (source, missing) -> "No ${missing.joinToString(" and ")} for the API source '$source'" }

    private fun invalidPackages(): List<String> =
        options
            .packages()
            .filterValues { !isPackage(it) }
            .map { (option, name) -> "The option $option is no valid package name: '$name'" }

    /** Checks the options for one source against that source, and those for every source against the other sources. */
    private fun unknownNames(ir: ContractIr): List<String> {
        val sources =
            ir.sources.values
                .filterIsInstance<SourceIr.Document>()
                .filter { it.kind == SourceKind.OPENAPI }
        val (own, shared) = sources.partition { options.apiOverrides[it.name]?.nameMappings != null }
        return unknownNames("nameMappings", options.api, shared) +
            own.flatMap { source ->
                unknownNames("${source.name}.nameMappings", options.apiOverrides.getValue(source.name), listOf(source))
            }
    }

    private fun unknownNames(
        option: String,
        settings: ApiSettings,
        sources: List<SourceIr.Document>,
    ): List<String> {
        val objects = sources.flatMap { it.document.root.findValues("properties") }
        val known = objects.flatMap { it.propertyNames() }.toSet()
        return (settings.nameMappings.orEmpty().keys - known)
            .sorted()
            .map { "The option $option names '$it', which is no property of a schema" }
    }

    private fun unreadableIndex(): List<String> {
        val index =
            options.typeIndex
                ?: return emptyList()

        return try {
            TypeIndex.read(index)
            emptyList()
        } catch (e: IllegalArgumentException) {
            listOf("${e.message}")
        }
    }

    private companion object {
        const val ID = "RIALTO-G014"

        val API_KINDS = setOf(SourceKind.OPENAPI, SourceKind.ASYNCAPI)

        /** Returns whether [name] is a package, where an empty name is the root package. */
        fun isPackage(name: String): Boolean = name.isEmpty() || name.split('.').all(::isIdentifier)
    }
}
