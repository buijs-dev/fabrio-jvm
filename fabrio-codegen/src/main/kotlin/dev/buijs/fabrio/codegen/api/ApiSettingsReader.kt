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

package dev.buijs.fabrio.codegen.api

/**
 * Reads the [ApiSettings] from the [options] of a build whose keys start with [prefix].
 *
 * The prefix is `<source>.` for the settings of one API source, and empty for the settings of every source.
 */
internal class ApiSettingsReader(
    private val options: Map<String, String>,
    private val prefix: String = "",
) {
    /**
     * Returns the settings, in which an option that the build does not set is `null`.
     *
     * @throws IllegalArgumentException if the value of an option cannot be read
     */
    fun read(): ApiSettings =
        ApiSettings(
            apiPackage = options["$prefix$API_PACKAGE"],
            modelPackage = options["$prefix$MODEL_PACKAGE"],
            apiNameSuffix = options["$prefix$API_NAME_SUFFIX"],
            modelNameSuffix = options["$prefix$MODEL_NAME_SUFFIX"],
            basePath = options["$prefix$BASE_PATH"],
            propertyNaming = propertyNaming(),
            nameMappings = nameMappings(),
        )

    private fun propertyNaming(): PropertyNaming? {
        val option = "$prefix$PROPERTY_NAMING"
        return options[option]?.let { value ->
            requireNotNull(PropertyNaming.entries.find { it.option == value }) {
                val known = PropertyNaming.entries.joinToString { it.option }
                "The option $option has the unknown value '$value'; choose one of: $known"
            }
        }
    }

    /** Reads pairs of the form `<name in the schema>=<name in Kotlin>`. The last `=` of a pair separates the names. */
    private fun nameMappings(): Map<String, String>? {
        val option = "$prefix$NAME_MAPPINGS"
        val pairs = options[option]?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
        return pairs?.associate { pair ->
            val names = pair.substringBeforeLast('=', "") to pair.substringAfterLast('=')
            require(names.first.isNotEmpty() && names.second.isNotEmpty()) {
                "The option $option has '$pair', which is not of the form <name in the schema>=<name in Kotlin>"
            }

            names
        }
    }

    companion object {
        const val API_PACKAGE = "apiPackage"
        const val MODEL_PACKAGE = "modelPackage"
        private const val API_NAME_SUFFIX = "apiNameSuffix"
        private const val MODEL_NAME_SUFFIX = "modelNameSuffix"
        private const val BASE_PATH = "basePath"
        private const val PROPERTY_NAMING = "propertyNaming"
        private const val NAME_MAPPINGS = "nameMappings"

        /** The keys of the API options, without the prefix of a source. */
        val KEYS =
            setOf(
                API_PACKAGE,
                MODEL_PACKAGE,
                API_NAME_SUFFIX,
                MODEL_NAME_SUFFIX,
                BASE_PATH,
                PROPERTY_NAMING,
                NAME_MAPPINGS,
            )
    }
}
