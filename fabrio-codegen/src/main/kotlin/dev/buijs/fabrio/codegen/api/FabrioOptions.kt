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

import java.nio.file.Path

/**
 * What a build sets for the wire code of its API sources, where `null` means that an option is not set.
 *
 * The interfaces `<Group><apiNameSuffix>` are in [apiPackage], and the models `<Schema><modelNameSuffix>` are in
 * [modelPackage].
 *
 * An empty suffix or path is a value too. A source can therefore use `""` to drop a suffix that holds for every source.
 */
public data class ApiSettings(
    public val apiPackage: String? = null,
    public val modelPackage: String? = null,
    public val apiNameSuffix: String? = null,
    public val modelNameSuffix: String? = null,
    /** The path under which the routes of a source are served, such as `/v1`. It is empty for the root. */
    public val basePath: String? = null,
    /** How a property of a schema gets its name in Kotlin. */
    public val propertyNaming: PropertyNaming? = null,
    /** The Kotlin names of the properties that [propertyNaming] does not decide, by their names in the schemas. */
    public val nameMappings: Map<String, String>? = null,
) {
    /** Returns these settings, with the value of [defaults] for each option that is not set here. */
    internal fun withDefaults(defaults: ApiSettings): ApiSettings =
        ApiSettings(
            apiPackage = apiPackage ?: defaults.apiPackage,
            modelPackage = modelPackage ?: defaults.modelPackage,
            apiNameSuffix = apiNameSuffix ?: defaults.apiNameSuffix,
            modelNameSuffix = modelNameSuffix ?: defaults.modelNameSuffix,
            basePath = basePath ?: defaults.basePath,
            propertyNaming = propertyNaming ?: defaults.propertyNaming,
            nameMappings = nameMappings ?: defaults.nameMappings,
        )
}

/**
 * The complete options of one API source, which [FabrioOptions.apiFor] makes from the [ApiSettings] of the build.
 *
 * A suffix or path that the build does not set is empty. Without a `propertyNaming`, a property is in camel case.
 */
internal data class ApiOptions(
    val apiPackage: String,
    val modelPackage: String,
    val apiNameSuffix: String = "",
    val modelNameSuffix: String = "",
    val basePath: String = "",
    val propertyNaming: PropertyNaming = PropertyNaming.CAMEL_CASE,
    val nameMappings: Map<String, String> = emptyMap(),
)

/**
 * The options of one generation, as the `fabrioGenerator` block sets them.
 *
 * These options belong to Fabrio and not to the contract, so the IR never holds them. [FabrioPipeline] gives each
 * feature the options that it needs.
 */
public data class FabrioOptions(
    /** The settings that hold for every API source, unless [apiOverrides] has another value for a source. */
    public val api: ApiSettings = ApiSettings(),

    /**
     * The settings that differ from [api] for one API source, by the name of the source in the contract.
     *
     * An option that a source does not set here falls back to the one in [api].
     */
    public val apiOverrides: Map<String, ApiSettings> = emptyMap(),

    /** The package of the code that is generated from the contract itself, or `null` when nothing needs it. */
    public val contractPackage: String? = null,

    /** The package of the generated column constants of the SQL sources, or `null` when nothing needs it. */
    public val columnsPackage: String? = null,

    /**
     * The package of the domain code that Fabrio generates, such as commands and mappings.
     *
     * Without [typeIndex] the build is contract-first, and Fabrio also generates the domain classes there. When this
     * option is `null` the build has no domain, so nothing maps to it.
     */
    public val domainPackage: String? = null,

    /**
     * The type index `contract.jvm.json` that `rialtoExport` wrote next to the exported contract.
     *
     * With this option the build is code-first. The domain is authored, and the index has the names of its classes. The
     * option is `null` when Fabrio generates the domain.
     */
    public val typeIndex: Path? = null,

    /**
     * The roots of the authored code, such as `src/main/kotlin`.
     *
     * Fabrio does not use this option yet, so it has no effect on the generated code.
     */
    public val sources: List<Path> = emptyList(),
) {
    init {
        require(typeIndex == null || domainPackage != null) {
            "typeIndex needs a domainPackage, the package of the domain code Fabrio generates"
        }

        val half = (api.apiPackage == null) != (api.modelPackage == null)
        require(!half || apiOverrides.isNotEmpty()) {
            "apiPackage and modelPackage go together when no source has options of its own"
        }

        apiOverrides.keys.forEach(::apiFor)
    }

    /**
     * Returns the options of the API source [source].
     *
     * Each option comes from [apiOverrides], or from [api] when the source does not set it. A suffix or path that neither
     * of them sets is empty.
     *
     * @throws IllegalArgumentException if neither of them sets the `apiPackage` or the `modelPackage`
     */
    internal fun apiFor(source: String): ApiOptions {
        val settings = settingsFor(source)
        val apiPackage = settings.apiPackage
        val modelPackage = settings.modelPackage
        return if (apiPackage == null || modelPackage == null) {
            val missing = missingPackages(source).joinToString(" and ")
            throw IllegalArgumentException("No $missing for the API source '$source'")
        } else {
            ApiOptions(
                apiPackage = apiPackage,
                modelPackage = modelPackage,
                apiNameSuffix = settings.apiNameSuffix.orEmpty(),
                modelNameSuffix = settings.modelNameSuffix.orEmpty(),
                basePath = settings.basePath.orEmpty(),
                propertyNaming = settings.propertyNaming ?: PropertyNaming.CAMEL_CASE,
                nameMappings = settings.nameMappings.orEmpty(),
            )
        }
    }

    /** Returns which of `apiPackage` and `modelPackage` the API source [source] does not have, also not from [api]. */
    internal fun missingPackages(source: String): Set<String> =
        packagesOf(settingsFor(source)).filterValues { it == null }.keys

    /** Returns every package that the build sets, by the key of its option, such as `v1.modelPackage`. */
    internal fun packages(): Map<String, String> {
        val overrides =
            apiOverrides.flatMap { (source, settings) ->
                packagesOf(settings).map { (key, name) -> "$source.$key" to name }
            }

        val others =
            mapOf(
                CONTRACT_PACKAGE to contractPackage,
                COLUMNS_PACKAGE to columnsPackage,
                DOMAIN_PACKAGE to domainPackage,
            )

        val all = packagesOf(api) + overrides + others
        return all.entries.mapNotNull { (key, name) -> name?.let { key to it } }.toMap()
    }

    private fun settingsFor(source: String): ApiSettings = (apiOverrides[source] ?: ApiSettings()).withDefaults(api)

    private fun packagesOf(settings: ApiSettings): Map<String, String?> =
        mapOf(API_PACKAGE to settings.apiPackage, MODEL_PACKAGE to settings.modelPackage)

    public companion object {
        private const val API_PACKAGE = "apiPackage"
        private const val MODEL_PACKAGE = "modelPackage"
        private const val API_NAME_SUFFIX = "apiNameSuffix"
        private const val MODEL_NAME_SUFFIX = "modelNameSuffix"
        private const val BASE_PATH = "basePath"
        private const val PROPERTY_NAMING = "propertyNaming"
        private const val NAME_MAPPINGS = "nameMappings"
        private const val CONTRACT_PACKAGE = "contractPackage"
        private const val COLUMNS_PACKAGE = "columnsPackage"
        private const val DOMAIN_PACKAGE = "domainPackage"
        private const val TYPE_INDEX = "typeIndex"
        private const val SOURCES = "sources"

        private val API_KEYS =
            setOf(
                API_PACKAGE,
                MODEL_PACKAGE,
                API_NAME_SUFFIX,
                MODEL_NAME_SUFFIX,
                BASE_PATH,
                PROPERTY_NAMING,
                NAME_MAPPINGS,
            )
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
         * **Names.** `nameMappings` is a list separated by `,`, such as `$type=kind,first-name=givenName`. The values of
         * `propertyNaming` are those of [PropertyNaming.option].
         *
         * **Paths.** `sources` is a list separated by `,`. These paths and `typeIndex` are relative to [base].
         * `typeIndex` needs a `domainPackage` for the domain code that Fabrio generates next to the authored classes.
         *
         * @throws IllegalArgumentException if a key is unknown, so that a typo is not ignored, or if an option misses
         * another that it needs, or if its value cannot be read
         */
        public fun of(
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
            val roots = options[SOURCES].orEmpty().split(',').map(String::trim)
            return FabrioOptions(
                api = settings(options, prefix = ""),
                apiOverrides = apiSources.associateWith { source -> settings(options, "$source.") },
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

        /** Returns the API settings whose keys start with [prefix], which is empty for the settings of every source. */
        private fun settings(
            options: Map<String, String>,
            prefix: String,
        ): ApiSettings =
            ApiSettings(
                apiPackage = options["$prefix$API_PACKAGE"],
                modelPackage = options["$prefix$MODEL_PACKAGE"],
                apiNameSuffix = options["$prefix$API_NAME_SUFFIX"],
                modelNameSuffix = options["$prefix$MODEL_NAME_SUFFIX"],
                basePath = options["$prefix$BASE_PATH"],
                propertyNaming =
                    options["$prefix$PROPERTY_NAMING"]?.let {
                        propertyNaming("$prefix$PROPERTY_NAMING", it)
                    },
                nameMappings = options["$prefix$NAME_MAPPINGS"]?.let { nameMappings("$prefix$NAME_MAPPINGS", it) },
            )

        private fun propertyNaming(
            option: String,
            value: String,
        ): PropertyNaming =
            requireNotNull(PropertyNaming.entries.find { it.option == value }) {
                val known = PropertyNaming.entries.joinToString { it.option }
                "The option $option has the unknown value '$value'; choose one of: $known"
            }

        /** Reads the pairs `<name in the schema>=<name in Kotlin>` of [value]. The last `=` of a pair separates the names. */
        private fun nameMappings(
            option: String,
            value: String,
        ): Map<String, String> =
            value.split(',').map(String::trim).filter(String::isNotEmpty).associate { pair ->
                val names = pair.substringBeforeLast('=', "") to pair.substringAfterLast('=')
                require(names.first.isNotEmpty() && names.second.isNotEmpty()) {
                    "The option $option has '$pair', which is not of the form <name in the schema>=<name in Kotlin>"
                }

                names
            }
    }
}
