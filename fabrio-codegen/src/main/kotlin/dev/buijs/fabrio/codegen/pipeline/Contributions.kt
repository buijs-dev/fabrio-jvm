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

import dev.buijs.rialto.core.diagnostics.api.Location
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.document.api.LocatedDocument
import kotlin.reflect.KClass

/**
 * The key of one contribution, with the type of its value.
 *
 * Keys are compared by identity. Declare each key once, as a constant next to the pass that writes it.
 *
 * ```kotlin
 * val ENTITY_CLASSES = ContributionKey.of<Map<String, EntityClass>>("domain.entity-classes")
 * ```
 *
 * **Edge cases:**
 * - Writing two different keys with the same name in one run fails.
 * - Reading a key that no pass wrote returns `null`, also when another key has the same name.
 */
class ContributionKey<T : Any>(
    /** A unique name for messages, in the form `<profile>.<what>`. */
    val name: String,
    val type: KClass<T>,
) {
    override fun toString(): String = name

    companion object {
        inline fun <reified T : Any> of(name: String): ContributionKey<T> = ContributionKey(name, T::class)
    }
}

/**
 * A finding of the generation, with an identifier of Fabrio itself (C5.11).
 *
 * These identifiers are separate from the standard codes of validation. A finding with [Severity.ERROR] rejects the
 * contract, so the run generates no files (C5.5).
 */
data class GenerationDiagnostic(
    val severity: Severity,
    /** The stable identifier, such as `RIALTO-G006`. */
    val id: String,
    val message: String,
    /**
     * The place in the contract that the finding is about.
     *
     * It has the file, also when that is a fragment, the line and column, and the JSON Pointer.
     */
    val location: Location,
    /** The check or pass that reported it. */
    val reporter: String,
) {
    override fun toString(): String = "$id $message ($location)"
}

/** Returns whether one of these findings is an error, which rejects the contract. */
fun Iterable<GenerationDiagnostic>.hasErrors(): Boolean = any { it.severity == Severity.ERROR }

/** What the passes contributed, for the emitters to read. */
interface Contributions {
    /** Returns the value of [key], or `null` when no pass wrote it. */
    operator fun <T : Any> get(key: ContributionKey<T>): T?

    /**
     * Returns the value of [key].
     *
     * @throws IllegalStateException if no pass wrote [key]
     */
    fun <T : Any> getValue(key: ContributionKey<T>): T = get(key) ?: error("No pass contributed '$key'")
}

/** Collects the findings of a check or pass. */
interface Reporter {
    /**
     * Reports a finding about the element at [pointer] of the contract, which is `""` for the whole contract.
     *
     * The finding is located in the file where the element was written. An error rejects the contract.
     */
    fun report(
        severity: Severity,
        id: String,
        message: String,
        pointer: String,
    )
}

/**
 * The place where one pass writes its contributions, and reads those of the passes before it.
 *
 * An error that the pass reports stops the run, so that no later pass and no emitter runs.
 */
interface ContributionWriter :
    Contributions,
    Reporter {

    /** Writes [value] for [key], which no pass may have written before. */
    fun <T : Any> put(
        key: ContributionKey<T>,
        value: T,
    )

    /**
     * Changes the value of [key], or writes it from [initial] when no pass wrote it before.
     *
     * This is for a value that several passes add to, such as the members of one generated class.
     */
    fun <T : Any> update(
        key: ContributionKey<T>,
        initial: () -> T,
        change: (T) -> T,
    )
}

/**
 * Stores the contributions and findings of one run of the pipeline.
 *
 * The findings are located in the contract [document].
 */
internal class ContributionStore(
    private val document: LocatedDocument,
) : Contributions {
    private val values = mutableMapOf<ContributionKey<*>, Any>()

    /** The pass that first wrote each key. */
    private val writers = mutableMapOf<ContributionKey<*>, String>()

    /** The key with each name, because no two keys may share one. */
    private val keys = mutableMapOf<String, ContributionKey<*>>()

    private val reported = mutableListOf<GenerationDiagnostic>()

    /** The findings of the checks and then of the passes, in the order in which they were reported. */
    val diagnostics: List<GenerationDiagnostic>
        get() = reported.toList()

    override fun <T : Any> get(key: ContributionKey<T>): T? = values[key]?.let(key.type.javaObjectType::cast)

    /** Returns the reporter for the check or pass [name]. */
    fun reporter(name: String): Reporter =
        object : Reporter {
            override fun report(
                severity: Severity,
                id: String,
                message: String,
                pointer: String,
            ) {
                reported += GenerationDiagnostic(severity, id, message, document.locate(pointer), name)
            }
        }

    /** Returns the writer for the pass [pass]. */
    fun writer(pass: String): ContributionWriter =
        object : ContributionWriter, Contributions by this, Reporter by reporter(pass) {
            override fun <T : Any> put(
                key: ContributionKey<T>,
                value: T,
            ) {
                writers[key]?.let { error("Pass '$pass' writes '$key', which pass '$it' already wrote") }
                set(key, value, pass)
            }

            override fun <T : Any> update(
                key: ContributionKey<T>,
                initial: () -> T,
                change: (T) -> T,
            ) = set(key, change(get(key) ?: initial()), writers[key] ?: pass)
        }

    private fun <T : Any> set(
        key: ContributionKey<T>,
        value: T,
        writer: String,
    ) {
        val named = keys.getOrPut(key.name) { key }
        check(named === key) { "Two contribution keys are named '$key'" }

        // The type parameter is erased, so a value of another type can only arrive through an unchecked cast.
        check(key.type.isInstance(value)) { "'$key' takes ${key.type.simpleName}, not ${value::class.simpleName}" }

        values[key] = value
        writers[key] = writer
    }
}
