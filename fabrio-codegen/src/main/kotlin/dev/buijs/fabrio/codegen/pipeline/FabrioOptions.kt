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
 * Where the wire code of one OpenAPI source goes: the interfaces `<Group><apiNameSuffix>` in [apiPackage], the
 * models `<Schema><modelNameSuffix>` in [modelPackage], and its routes under [basePath].
 */
data class ApiOptions(
    val apiPackage: String,
    val modelPackage: String,
    val apiNameSuffix: String = "",
    val modelNameSuffix: String = "",
    /** The path the routes of the source are served under, such as `/v1`; empty for the root. */
    val basePath: String = "",
)

/**
 * The options of one generation, as the `fabrioGenerator` block sets them. They are Fabrio's, not the contract's:
 * the IR never holds them. [Pipeline.fabrio] hands each pass and emitter the options it needs.
 */
data class FabrioOptions(
    /** The options of an API source without options of its own; null when every source has its own. */
    val api: ApiOptions? = null,
    /** Per API source, by its name in `sources`, the options that differ from [api]. */
    val apis: Map<String, ApiOptions> = emptyMap(),
    /** The package of the code generated from the contract itself; null when nothing needs one. */
    val contractPackage: String? = null,
    /** The package of the generated column constants of the SQL sources; null when nothing needs one. */
    val columnsPackage: String? = null,
    /** The roots of the authored code the generator reads, such as `src/main/kotlin`. */
    val sources: List<Path> = emptyList(),
) {
    /** The options of the API source [source]. */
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
        private const val SOURCES = "sources"

        private val API_KEYS = setOf(API_PACKAGE, MODEL_PACKAGE, API_NAME_SUFFIX, MODEL_NAME_SUFFIX, BASE_PATH)
        private val KEYS = API_KEYS + setOf(CONTRACT_PACKAGE, COLUMNS_PACKAGE, SOURCES)

        /**
         * The options of [options] as the build writes them: `apiPackage` and the other API options for every
         * source, `<source>.apiPackage` for one source, which falls back to the option for every source, and
         * `sources` as a list separated by `,`, relative to [base]. An unknown key fails, so a typo is not ignored.
         * One of `apiPackage` and `modelPackage` without the other only falls back for the sources with options of
         * their own: without any, it fails rather than being dropped.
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

            val apis = apiSources.associateWith { source -> api(options, "$source.") ?: missing(options, source) }
            val roots = options[SOURCES].orEmpty().split(',').map(String::trim)
            return FabrioOptions(
                api = api(options, prefix = ""),
                apis = apis,
                contractPackage = options[CONTRACT_PACKAGE],
                columnsPackage = options[COLUMNS_PACKAGE],
                sources = roots.filter(String::isNotEmpty).map(base::resolve),
            )
        }

        /** An option for every source, or an API option for one: `<source>.<option>`. */
        private fun isKnown(key: String): Boolean =
            if ('.' in key) {
                key.substringBefore('.').isNotEmpty() && key.substringAfter('.') in API_KEYS
            } else {
                key in KEYS
            }

        /** Fails with the packages that neither [source] nor the options for every source set. */
        private fun missing(
            options: Map<String, String>,
            source: String,
        ): Nothing {
            val missing = listOf(API_PACKAGE, MODEL_PACKAGE).filter { "$source.$it" !in options && it !in options }
            throw IllegalArgumentException("No ${missing.joinToString(" and ")} for the API source '$source'")
        }

        /** The API options under [prefix], each falling back to the option for every source; null without packages. */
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
