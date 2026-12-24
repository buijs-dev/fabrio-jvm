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

import dev.buijs.fabrio.codegen.frontend.ContractFrontend
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.rialto.core.diagnostics.api.Diagnostic
import java.nio.file.Path

/**
 * One rule about what Fabrio can generate.
 *
 * A check reads the [ContractIr] and reports an error through [Reporter.report] for a contract that Fabrio rejects
 * (`RIALTO-G…`). It does not throw, because an exception is a failure of Fabrio itself (C5.11).
 *
 * A check only depends on the IR. Every check therefore runs, and a rejected contract comes back with all its errors at
 * once. The passes only run on a contract that no check rejected.
 */
interface Check {
    /** A unique name for messages, in the form `<profile>.<what>`. */
    val name: String

    fun check(
        ir: ContractIr,
        reporter: Reporter,
    )
}

/**
 * One step in working out the meaning of a profile.
 *
 * A pass reads the [ContractIr] and what earlier passes contributed, and contributes what the emitters need. It never
 * changes the IR and writes no files.
 *
 * A pass only runs on a contract that no [Check] rejected, so a check should reject what Fabrio cannot generate.
 *
 * A pass can still report an error through [ContributionWriter.report], and then no later pass runs. A pass may
 * therefore rely on the contributions of the passes before it.
 */
interface Pass {
    /** A unique name for messages, in the form `<profile>.<what>`. */
    val name: String

    /**
     * The Rialto capabilities that this pass implements, such as `domain.entity`.
     *
     * The core spec explains them under Terminology.
     */
    val capabilities: Set<String>

    fun contribute(
        ir: ContractIr,
        contributions: ContributionWriter,
    )
}

/**
 * Writes files from the IR and the contributions.
 *
 * An emitter decides nothing that a pass could decide.
 */
interface Emitter {
    /** A unique name, for messages. */
    val name: String

    fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile>
}

/**
 * One generated file, whose [content] is written as UTF-8.
 *
 * [path] is relative to the output root on every platform, with `/` as separator. It has no leading `/`, no drive such
 * as `C:`, no `\` and no NUL.
 */
data class GeneratedFile(
    val path: String,
    val content: String,
) {
    init {
        require(isRelative(path)) { "Not a relative path with '/': '$path'" }

        require(path.split('/').none { it in NOT_SEGMENTS }) { "Not a normalized path: '$path'" }
    }

    /** The content as it is written to the file. */
    val bytes: ByteArray
        get() = content.toByteArray(Charsets.UTF_8)

    override fun toString(): String = path

    private companion object {
        val DRIVE = Regex("^[A-Za-z]:")

        /** The characters that no path may have, which are the separator of Windows and NUL. */
        const val FORBIDDEN = "\\\u0000"

        /** The segments that a normalized path does not have, which are an empty segment (`a//b`), `.` and `..`. */
        val NOT_SEGMENTS = setOf("", ".", "..")

        fun isRelative(path: String): Boolean =
            when {
                path.isEmpty() -> false
                path.startsWith('/') -> false
                DRIVE.containsMatchIn(path) -> false
                else -> path.none { it in FORBIDDEN }
            }
    }
}

/**
 * The result of one run.
 *
 * It has the files sorted by path, the contributions of the passes, and every finding of the checks and passes. A
 * rejected run has no files (C5.5).
 */
data class PipelineResult(
    val files: List<GeneratedFile>,
    val contributions: Contributions,
    /** The warnings of the validation. */
    val warnings: List<Diagnostic>,
    /** The findings of the checks and then of the passes, in the order in which they were reported. */
    val diagnostics: List<GenerationDiagnostic>,
) {
    /** Whether a check or a pass rejected the contract. */
    val rejected: Boolean
        get() = diagnostics.hasErrors()

    init {
        require(!rejected || files.isEmpty()) { "A rejected run has no files" }
    }
}

/**
 * Turns a contract into files with [checks], passes and emitters.
 *
 * The frontend reads the contract into a [ContractIr]. Every check runs on it. When a check reports an error, the
 * contract is rejected with the errors of all checks, and nothing else runs.
 *
 * Otherwise the passes run in the given order, and then the emitters. A pass that reports an error also stops the run.
 *
 * A run with the same contract always gives the same files in the same order.
 */
class Pipeline(
    val checks: List<Check> = emptyList(),
    val passes: List<Pass> = emptyList(),
    val emitters: List<Emitter> = emptyList(),
) {
    init {
        requireUnique("checks", checks.map { it.name })
        requireUnique("passes", passes.map { it.name })
        requireUnique("emitters", emitters.map { it.name })
    }

    /** The capabilities of every pass, in sorted order. */
    val capabilities: Set<String>
        get() = passes.flatMap { it.capabilities }.toSortedSet()

    /** Reads, validates and generates the contract at [contract]. */
    fun run(contract: Path): PipelineResult = run(ContractFrontend.load(contract))

    fun run(ir: ContractIr): PipelineResult {
        val store = ContributionStore(ir.document)
        checks.forEach { check -> check.check(ir, store.reporter(check.name)) }
        for (pass in passes) {
            if (store.diagnostics.hasErrors()) {
                break
            }

            pass.contribute(ir, store.writer(pass.name))
        }

        val files =
            if (store.diagnostics.hasErrors()) {
                emptyList()
            } else {
                emit(ir, store)
            }

        return PipelineResult(files, store, ir.warnings, store.diagnostics)
    }

    /**
     * Returns the files of every emitter, sorted by path.
     *
     * Two emitters may not write the same path.
     */
    private fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile> {
        val writers = mutableMapOf<String, String>()
        val files =
            emitters.flatMap { emitter ->
                emitter.emit(ir, contributions).onEach { file ->
                    writers.put(file.path, emitter.name)?.let { other ->
                        error("Emitters '$other' and '${emitter.name}' both write ${file.path}")
                    }
                }
            }

        return files.sortedBy { it.path }
    }

    companion object {
        /**
         * Fails on the first of [names] that occurs twice.
         *
         * [kind] says what the names belong to, such as `passes`, because those are told apart by name.
         */
        private fun requireUnique(
            kind: String,
            names: List<String>,
        ) {
            val counts = names.groupingBy { it }.eachCount()
            val duplicate = counts.entries.firstOrNull { it.value > 1 }?.key
            check(duplicate == null) { "Two $kind are named '$duplicate'" }
        }
    }
}
