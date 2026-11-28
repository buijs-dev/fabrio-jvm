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
import dev.buijs.rialto.core.diagnostics.Diagnostic
import java.nio.file.Path

/**
 * One rule of what Fabrio can generate: it reads the [ContractIr] and reports, through [Reporter.report], an error
 * for a contract that Fabrio rejects (`RIALTO-G…`) rather than throwing, which is a failure of Fabrio itself
 * (C5.11). Checks depend on nothing but the IR, so every check runs and a rejected contract comes back with all
 * its errors at once; the passes run only on a contract no check rejected.
 */
interface Check {
    /** A unique name, for messages: `<profile>.<what>`. */
    val name: String

    fun check(
        ir: ContractIr,
        reporter: Reporter,
    )
}

/**
 * One step of the meaning of a profile: it reads the [ContractIr], and what earlier passes
 * contributed, and contributes what the emitters need. A pass never changes the IR and writes
 * no files. It runs on a contract that no [Check] rejected; what Fabrio cannot generate is a check's to reject.
 * An error a pass still reports through [ContributionWriter.report] stops the run: no later pass runs, so a pass
 * may rely on what the passes before it contributed.
 */
interface Pass {
    /** A unique name, for messages: `<profile>.<what>`. */
    val name: String

    /** The Rialto capabilities this pass implements, such as `domain.entity` (see Terminology in the core spec). */
    val capabilities: Set<String>

    fun contribute(
        ir: ContractIr,
        contributions: ContributionWriter,
    )
}

/** Turns the IR and the contributions into files. An emitter decides nothing a pass could decide. */
interface Emitter {
    /** A unique name, for messages. */
    val name: String

    fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile>
}

/**
 * One generated file: a path relative to the output root, with `/` as separator, and its text, written as UTF-8.
 * The path is relative on every platform: no leading `/`, no drive (`C:`), no `\\` and no NUL.
 */
data class GeneratedFile(
    val path: String,
    val content: String,
) {
    init {
        require(isRelative(path)) { "Not a relative path with '/': '$path'" }

        require(path.split('/').none { it in NOT_SEGMENTS }) { "Not a normalized path: '$path'" }
    }

    /** The content as written. */
    val bytes: ByteArray
        get() = content.toByteArray(Charsets.UTF_8)

    override fun toString(): String = path

    private companion object {
        val DRIVE = Regex("^[A-Za-z]:")

        /** The characters no path may hold: the separator of Windows, and NUL. */
        const val FORBIDDEN = "\\\u0000"

        /** The segments of a path that is not normalized: an empty one (`a//b`), `.` and `..`. */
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
 * The result of one run: the files, sorted by path, what the passes contributed, and every finding of the checks
 * and passes. A rejected run has no files (C5.5).
 */
data class PipelineResult(
    val files: List<GeneratedFile>,
    val contributions: Contributions,
    /** The warnings of validation. */
    val warnings: List<Diagnostic>,
    /** What the checks and then the passes reported, in order. */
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
 * The frontend, the checks, the passes and the emitters: contract → [ContractIr] → checks → passes → emitters →
 * files. Every check runs; when one reported an error, the contract is rejected with all their errors and nothing
 * else runs. Otherwise, the passes run in the order given, then the emitters; a pass that reports an error stops
 * the run as well. A run with the same contract always gives the same files in the same order.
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

    /** The capabilities of every pass, sorted. */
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

    /** The files of every emitter, sorted by path; two emitters may not write the same path. */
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
         * Fabrio's checks, passes and emitters, each given the [options] it needs. Each slice adds the checks and
         * passes of its profile and the emitters of its files (see docs/architecture.md); slice 0 has none yet.
         */
        @Suppress("UNUSED_PARAMETER")
        fun fabrio(options: FabrioOptions): Pipeline = Pipeline()

        /** Fails on the first name of [names] that occurs twice: the [kind] (`passes`, ...) are told apart by name. */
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
