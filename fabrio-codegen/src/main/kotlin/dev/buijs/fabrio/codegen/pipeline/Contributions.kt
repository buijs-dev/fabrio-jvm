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

import dev.buijs.rialto.core.diagnostics.Location
import dev.buijs.rialto.core.diagnostics.Severity
import dev.buijs.rialto.core.document.LocatedDocument
import kotlin.reflect.KClass

/**
 * The key of one contribution and the type of its value. Keys are compared by identity: declare
 * each once, as a constant next to the pass that writes it. Writing two different keys with the same name in
 * one run fails; reading with a key no pass wrote gives null, also when another key has its name.
 *
 * ```kotlin
 * val ENTITY_CLASSES = ContributionKey.of<Map<String, EntityClass>>("domain.entity-classes")
 * ```
 */
class ContributionKey<T : Any>(
    /** A unique name, for messages: `<profile>.<what>`. */
    val name: String,
    val type: KClass<T>,
) {
    override fun toString(): String = name

    companion object {
        inline fun <reified T : Any> of(name: String): ContributionKey<T> = ContributionKey(name, T::class)
    }
}

/**
 * A finding of generation, with an identifier of Fabrio's own (C5.11), apart from the standard codes of validation.
 * An [Severity.ERROR] rejects the contract: the run generates no files (C5.5).
 */
data class GenerationDiagnostic(
    val severity: Severity,
    /** The stable identifier, such as `RIALTO-G006`. */
    val id: String,
    val message: String,
    /** Where in the contract it is about: the file, also of a fragment, its line and column, and the JSON Pointer. */
    val location: Location,
    /** The check or pass that reported it. */
    val reporter: String,
) {
    override fun toString(): String = "$id $message ($location)"
}

/** Whether one of these findings is an error, which rejects the contract. */
fun Iterable<GenerationDiagnostic>.hasErrors(): Boolean = any { it.severity == Severity.ERROR }

/** What the passes contributed, as emitters read it. */
interface Contributions {
    /** The value of [key], or null when no pass wrote it. */
    operator fun <T : Any> get(key: ContributionKey<T>): T?

    /** The value of [key]; fails when no pass wrote it. */
    fun <T : Any> getValue(key: ContributionKey<T>): T = get(key) ?: error("No pass contributed '$key'")
}

/** Where a check or pass reports its findings. */
interface Reporter {
    /**
     * Reports a finding about the element at [pointer] of the contract (`""` for the contract as a whole), located
     * in the file where it was written. An error rejects the contract.
     */
    fun report(
        severity: Severity,
        id: String,
        message: String,
        pointer: String = "",
    )
}

/**
 * What one pass writes to; it reads what the passes before it contributed. An error it reports stops the run:
 * no later pass and no emitter runs.
 */
interface ContributionWriter :
    Contributions,
    Reporter {

    /** Writes [key], once: no pass may put a key that is already written. */
    fun <T : Any> put(
        key: ContributionKey<T>,
        value: T,
    )

    /**
     * Changes [key], which this pass or an earlier one wrote, or writes it from [initial]: for a
     * value that several passes add to, such as the members of one generated class.
     */
    fun <T : Any> update(
        key: ContributionKey<T>,
        initial: () -> T,
        change: (T) -> T,
    )
}

/** The store of one pipeline run, on the contract [document] that its findings are located in. */
internal class ContributionStore(
    private val document: LocatedDocument,
) : Contributions {
    private val values = mutableMapOf<ContributionKey<*>, Any>()

    /** Per key, the pass that wrote it first. */
    private val writers = mutableMapOf<ContributionKey<*>, String>()

    /** Per name, its key: no two keys may share one. */
    private val keys = mutableMapOf<String, ContributionKey<*>>()

    private val reported = mutableListOf<GenerationDiagnostic>()

    /** What the checks and then the passes reported, in order. */
    val diagnostics: List<GenerationDiagnostic>
        get() = reported.toList()

    override fun <T : Any> get(key: ContributionKey<T>): T? = values[key]?.let(key.type.javaObjectType::cast)

    /** Where the check or pass [name] reports. */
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

    /** The writer of the pass [pass]. */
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
