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

import dev.buijs.fabrio.codegen.api.GeneratedFile
import dev.buijs.fabrio.codegen.api.PipelineResult
import dev.buijs.fabrio.codegen.api.hasErrors
import dev.buijs.fabrio.codegen.frontend.ContractFrontend
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.rialto.core.contract.api.ValidContract

/**
 * Checks whether Fabrio can generate a contract, before any code is generated.
 *
 * A check reads the [ContractIr] and reports an error for each part that Fabrio cannot generate. Such an error has a
 * code that starts with `RIALTO-G`, and it rejects the contract.
 *
 * **All checks run.** A check does not use the result of another check. The author of a contract therefore sees the
 * errors of all checks at once.
 *
 * **Exceptions.** A check does not throw for a mistake in the contract or in the options of the build. An exception
 * means that the run itself failed because of a bug in Fabrio or rialto-core (C5.11).
 */
internal interface Check {
    /**
     * The name of this check in diagnostics, which no other check may have.
     *
     * It has the form `<profile>.<what>`, such as `mapping.support`. A check that belongs to no profile has no prefix.
     */
    val name: String

    /** Checks [ir] and reports what it finds to [reporter]. */
    fun check(
        ir: ContractIr,
        reporter: Reporter,
    )
}

/**
 * Works out one part of what Fabrio generates, such as the mappers.
 *
 * A pass reads the [ContractIr] and the contributions of earlier passes. It stores its own result as a contribution,
 * for later passes and the emitters. A pass must not change the IR, and it writes no files.
 *
 * **Errors.** A pass only runs when no [Check] rejected the contract. It can still report an error itself, for a
 * problem that only shows while it works. No later pass and no emitter runs after that.
 */
internal interface Pass {
    /**
     * The name of this pass in messages, which no other pass may have.
     *
     * It has the form `<profile>.<what>`, such as `mapping.mappers`.
     */
    val name: String

    /**
     * The Rialto capabilities that this pass implements, such as `domain.entity`.
     *
     * A capability is an optional part of a profile. The set is empty when the pass implements none.
     */
    val capabilities: Set<String>

    /** Reads [ir] and stores the result of this pass in [contributions]. */
    fun contribute(
        ir: ContractIr,
        contributions: ContributionWriter,
    )
}

/**
 * Turns the contributions of the passes into the text of the generated files.
 *
 * An emitter only formats. A decision about what to generate belongs in a [Pass].
 */
internal interface Emitter {
    /**
     * The name of this emitter in messages, which no other emitter may have.
     *
     * It has the form `<profile>.<what>`, such as `mapping.mappers`.
     */
    val name: String

    /** Returns the files that this emitter generates from [ir] and [contributions], without writing them to disk. */
    fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile>
}

/**
 * Generates files for a contract by running [checks], [passes] and [emitters], in that order.
 *
 * 1. Every check runs, also when an earlier check reported an error.
 * 2. The passes run in the given order, until one of them reports an error.
 * 3. The emitters run in the given order.
 *
 * An error rejects the contract, and the steps after it do not run. The result then has the errors and no files. A
 * warning does not stop the run.
 */
internal class Pipeline(
    val checks: List<Check> = emptyList(),
    val passes: List<Pass> = emptyList(),
    val emitters: List<Emitter> = emptyList(),
) {
    /** Creates a pipeline that runs [checks] first, and then the checks, passes and emitters of [features] in order. */
    internal constructor(
        features: List<Feature>,
        checks: List<Check>,
    ) : this(
        checks = checks + features.flatMap { it.checks },
        passes = features.flatMap { it.passes },
        emitters = features.flatMap { it.emitters },
    )

    init {
        requireUnique("checks", checks.map { it.name })
        requireUnique("passes", passes.map { it.name })
        requireUnique("emitters", emitters.map { it.name })
    }

    /** The capabilities that the passes implement together, in alphabetical order. */
    val capabilities: Set<String>
        get() = passes.flatMap { it.capabilities }.toSortedSet()

    /** Builds the [ContractIr] of [contract] and runs the pipeline on it. */
    fun run(contract: ValidContract): PipelineResult = run(ContractFrontend.build(contract))

    /**
     * Runs the pipeline on [ir] and returns the files, sorted by path, with all findings.
     *
     * @throws IllegalStateException if two generated files have the same path
     */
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

        return PipelineResult(files, store, store.diagnostics)
    }

    /**
     * Returns the files of every emitter, sorted by path.
     *
     * @throws IllegalStateException if two files have the same path, also when one emitter returns both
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
         * Checks that all [names] are different.
         *
         * [kind] says in the message what the names belong to, such as `passes`.
         *
         * @throws IllegalStateException if a name occurs more than once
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
