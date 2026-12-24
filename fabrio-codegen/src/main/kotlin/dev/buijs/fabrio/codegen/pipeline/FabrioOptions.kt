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

import java.nio.file.Path

/**
 * Says where the wire code of one OpenAPI source goes.
 *
 * The interfaces `<Group><apiNameSuffix>` are in [apiPackage], and the models `<Schema><modelNameSuffix>` are in
 * [modelPackage]. The routes of the source are served under [basePath].
 */
data class ApiOptions(
    val apiPackage: String,
    val modelPackage: String,
    val apiNameSuffix: String = "",
    val modelNameSuffix: String = "",
    /** The path under which the routes of the source are served, such as `/v1`. It is empty for the root. */
    val basePath: String = "",
)

/**
 * The options of one generation, as the `fabrioGenerator` block sets them.
 *
 * These options belong to Fabrio and not to the contract, so the IR never holds them. `Pipeline.fabrio` gives each pass
 * and emitter the options that it needs.
 */
data class FabrioOptions(
    /** The options for each API source without options of its own, or `null` when every source has its own. */
    val api: ApiOptions? = null,
    /** The options of the API sources that differ from [api], by the name of the source in `sources`. */
    val apis: Map<String, ApiOptions> = emptyMap(),
    /** The package of the code that is generated from the contract itself, or `null` when nothing needs it. */
    val contractPackage: String? = null,
    /** The package of the generated column constants of the SQL sources, or `null` when nothing needs it. */
    val columnsPackage: String? = null,
    /**
     * The package of the domain code that Fabrio generates, such as commands and mappings.
     *
     * Without [typeIndex] the build is contract-first, and Fabrio also generates the domain classes there. When this
     * option is `null` the build has no domain, so nothing maps to it.
     */
    val domainPackage: String? = null,
    /**
     * The type index `contract.jvm.json` that `rialtoExport` wrote next to the exported contract.
     *
     * With this option the build is code-first. The domain is authored, and the index has the names of its classes. The
     * option is `null` when Fabrio generates the domain.
     */
    val typeIndex: Path? = null,
    /**
     * The roots of the authored code, such as `src/main/kotlin`.
     *
     * No pass reads them yet, because they are for a later slice.
     */
    val sources: List<Path> = emptyList(),
) {
    init {
        require(typeIndex == null || domainPackage != null) {
            "typeIndex needs a domainPackage, the package of the domain code Fabrio generates"
        }
    }

    /**
     * Returns the options of the API source [source].
     *
     * @throws IllegalArgumentException if [source] has no options and there are none for every source
     */
    fun api(source: String): ApiOptions =
        apis[source] ?: api ?: throw IllegalArgumentException(
            "No options for the API source '$source': it needs an apiPackage and a modelPackage",
        )

    companion object {
        private const val API_PACKAGE = "apiPackage"
        private const val MODEL_PACKAGE = "modelPackage"
        private const val API_NAME_SUFFIX = "apiNameSuffix"
        private const val MODEL_NAME_SUFFIX = "modelNameSuffix"
        private const val BASE_PATH = "basePath"
        private const val CONTRACT_PACKAGE = "contractPackage"
        private const val COLUMNS_PACKAGE = "columnsPackage"
        private const val DOMAIN_PACKAGE = "domainPackage"
        private const val TYPE_INDEX = "typeIndex"
        private const val SOURCES = "sources"

        private val API_KEYS = setOf(API_PACKAGE, MODEL_PACKAGE, API_NAME_SUFFIX, MODEL_NAME_SUFFIX, BASE_PATH)
        private val KEYS = API_KEYS + setOf(CONTRACT_PACKAGE, COLUMNS_PACKAGE, DOMAIN_PACKAGE, TYPE_INDEX, SOURCES)

        /**
         * Reads the [options] in the form in which the build writes them.
         *
         * **API options.** An option such as `apiPackage` holds for every source, and `<source>.apiPackage` for one
         * source. An option that a source does not set falls back to the option for every source.
         *
         * **Packages.** One of `apiPackage` and `modelPackage` without the other is only a fallback for sources with
         * options of their own. It fails when no source has such options, so that it is not silently dropped.
         *
         * **Paths.** `sources` is a list separated by `,`. These paths and `typeIndex` are relative to [base].
         * `typeIndex` needs a `domainPackage` for the domain code that Fabrio generates next to the authored classes.
         *
         * @throws IllegalArgumentException if a key is unknown, so that a typo is not ignored, or if an option misses
         * another that it needs
         */
        fun of(
            options: Map<String, String>,
            base: Path,
        ): FabrioOptions {
            val unknown = options.keys.filterNot(::isKnown).sorted()
            require(unknown.isEmpty()) { "Unknown generator options: ${unknown.joinToString()}" }

            val apiSources =
                options.keys
                    .filter { '.' in it }
                    .map { it.substringBefore('.') }
                    .distinct()
            val half = (API_PACKAGE in options) != (MODEL_PACKAGE in options)
            require(!half || apiSources.isNotEmpty()) {
                "apiPackage and modelPackage go together when no source has options of its own"
            }

            val apis = apiSources.associateWith { source -> api(options, "$source.") ?: throw missing(options, source) }
            val roots = options[SOURCES].orEmpty().split(',').map(String::trim)
            return FabrioOptions(
                api = api(options, prefix = ""),
                apis = apis,
                contractPackage = options[CONTRACT_PACKAGE],
                columnsPackage = options[COLUMNS_PACKAGE],
                domainPackage = options[DOMAIN_PACKAGE],
                typeIndex = options[TYPE_INDEX]?.let(base::resolve),
                sources = roots.filter(String::isNotEmpty).map(base::resolve),
            )
        }

        /** Returns whether [key] is an option for every source, or an API option `<source>.<option>` for one source. */
        private fun isKnown(key: String): Boolean =
            if ('.' in key) {
                key.substringBefore('.').isNotEmpty() && key.substringAfter('.') in API_KEYS
            } else {
                key in KEYS
            }

        /** Returns the failure that names the packages that neither [source] nor the options for every source set. */
        private fun missing(
            options: Map<String, String>,
            source: String,
        ): IllegalArgumentException {
            val missing = listOf(API_PACKAGE, MODEL_PACKAGE).filter { "$source.$it" !in options && it !in options }
            return IllegalArgumentException("No ${missing.joinToString(" and ")} for the API source '$source'")
        }

        /**
         * Returns the API options under [prefix], or `null` when there are no packages.
         *
         * Each option falls back to the option for every source.
         */
        private fun api(
            options: Map<String, String>,
            prefix: String,
        ): ApiOptions? {
            fun option(key: String): String? = options["$prefix$key"] ?: options[key]

            val apiPackage = option(API_PACKAGE) ?: return null
            val modelPackage = option(MODEL_PACKAGE) ?: return null
            return ApiOptions(
                apiPackage = apiPackage,
                modelPackage = modelPackage,
                apiNameSuffix = option(API_NAME_SUFFIX).orEmpty(),
                modelNameSuffix = option(MODEL_NAME_SUFFIX).orEmpty(),
                basePath = option(BASE_PATH).orEmpty(),
            )
        }
    }
}
