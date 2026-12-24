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

package dev.buijs.fabrio.codegen.reference

import dev.buijs.fabrio.codegen.pipeline.FabrioOptions
import dev.buijs.fabrio.codegen.pipeline.GeneratedFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Properties
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.reader

/**
 * Reads the reference output under `src/test/resources/reference`.
 *
 * The reference has the files that the pipeline must generate byte for byte for each case. See `docs/internals/testing.md`.
 *
 * It has these parts:
 * - `cases/<case>.properties` has the `contract` of the case and its generator options.
 * - `inputs/` has the contracts and every document that they refer to.
 * - `expected/<case>/output/` has the target files.
 * - `outcome.txt` says whether the case has output. For a rejected case it has the errors, one per line.
 * - `coverage.properties` has the smallest number of reference files that the pipeline must generate for each case. It
 *   has `rejected` once the pipeline must reject the case.
 */
object Reference {
    /** The reference directory in the class path of the tests. */
    val root: Path =
        Paths
            .get(
                requireNotNull(
                    Reference::class.java.getResource("/reference/cases"),
                ) { "No reference on the classpath" }.toURI(),
            ).parent

    /** One case, with a contract, the options of its generation and its target files. */
    class Case(
        val name: String,
        val contract: Path,
        /** The options of the case from its `option.*` keys, with the authored `sources` relative to the reference. */
        val options: FabrioOptions,
        /** The reference files, by their path relative to the output root. */
        val expected: Map<String, Path>,
        /** The first line of `outcome.txt`, which is `generated <n> files` or `failed`. */
        val outcome: String,
        /** The errors of a `failed` case, in the form `<id> <message>`. */
        val rejection: List<String>,
    ) {
        val rejected: Boolean
            get() = outcome == "failed"
    }

    val cases: List<Case> by lazy {
        root
            .resolve("cases")
            .listDirectoryEntries("*.properties")
            .sortedBy { it.name }
            .map { file ->
                val name = file.name.removeSuffix(".properties")
                val properties = Properties().apply { file.reader().use(::load) }

                val expected = root.resolve("expected/$name")
                val output = expected.resolve("output")
                val outcome = expected.resolve("outcome.txt").readLines().filter { it.isNotBlank() }
                val contract = requireNotNull(properties.getProperty("contract")) { "$file has no contract" }
                val options =
                    properties
                        .stringPropertyNames()
                        .filter { it.startsWith(OPTION) }
                        .associate { it.removePrefix(OPTION) to properties.getProperty(it) }

                Case(
                    name = name,
                    contract = root.resolve(contract),
                    options = FabrioOptions.of(options, root),
                    expected = if (output.isDirectory()) files(output) else emptyMap(),
                    outcome = outcome.first(),
                    rejection = outcome.drop(1),
                )
            }
    }

    /** Returns the files under [output] by their relative path, in sorted order. */
    private fun files(output: Path): Map<String, Path> =
        Files.walk(output).use { paths ->
            paths
                .filter { it.isRegularFile() }
                .toList()
                .associateBy { output.relativize(it).invariantSeparatorsPathString }
                .toSortedMap()
        }

    /** The result of comparing the files of a run with the reference of a case. */
    class Comparison(
        /** The files that are byte for byte equal to those of the reference. */
        val matching: List<String>,
        /** The files with a path that the reference has, but with other content. */
        val different: List<String>,
        /** The files that the reference does not have. */
        val unexpected: List<String>,
    )

    /** Compares [files] with the reference of [case]. */
    fun compare(
        case: Case,
        files: List<GeneratedFile>,
    ): Comparison {
        val (known, unexpected) = files.partition { it.path in case.expected }

        val (matching, different) =
            known.partition { it.bytes.contentEquals(case.expected.getValue(it.path).readBytes()) }

        return Comparison(
            matching.map { it.path },
            different.map { it.path },
            unexpected.map { it.path },
        )
    }

    /** The content of `coverage.properties`, which is a number of files or `rejected` for each case. */
    private val ratchet: Map<String, String> by lazy {
        val properties = Properties().apply { root.resolve("coverage.properties").reader().use(::load) }
        properties.stringPropertyNames().associateWith { properties.getProperty(it).trim() }
    }

    /**
     * The smallest number of reference files that the pipeline must generate for each case.
     *
     * The number is 0 for a case that must be rejected.
     */
    val coverage: Map<String, Int> by lazy {
        ratchet.mapValues { (_, value) -> if (value == REJECTED) 0 else value.toInt() }
    }

    /** The cases that the pipeline must reject with the errors of the reference. */
    val rejecting: Set<String> by lazy { ratchet.filterValues { it == REJECTED }.keys }

    private const val REJECTED = "rejected"

    private const val OPTION = "option."
}
