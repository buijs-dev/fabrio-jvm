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

import dev.buijs.fabrio.codegen.api.GenerationDiagnostic
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.document.api.LocatedDocument
import kotlin.reflect.KClass

/**
 * Identifies one contribution of a pass and says which type its value has.
 *
 * Two keys are only equal when they are the same object. Declare each key once as a constant, and use that constant to
 * write and to read the value. For example:
 *
 * ```kotlin
 * val ENTITY_CLASSES = ContributionKey.of<Map<String, EntityClass>>("domain.entity-classes")
 * ```
 *
 * A name may belong to one key only. Writing a second key with the same name fails, and reading it does not return the
 * value of the first key.
 */
internal class ContributionKey<T : Any>(
    /** The name of this key in messages, in the form `<profile>.<what>`. */
    val name: String,
    val type: KClass<T>,
) {
    override fun toString(): String = name

    companion object {
        /** Creates a key with [name] for a value of type [T]. */
        inline fun <reified T : Any> of(name: String): ContributionKey<T> = ContributionKey(name, T::class)
    }
}

/** Gives read access to what the passes contributed so far. */
internal interface Contributions {
    /** Returns the value of [key], or `null` when no pass wrote it. */
    operator fun <T : Any> get(key: ContributionKey<T>): T?

    /**
     * Returns the value of [key].
     *
     * @throws IllegalStateException if no pass wrote [key]
     */
    fun <T : Any> getValue(key: ContributionKey<T>): T = get(key) ?: error("No pass contributed '$key'")
}

/** Receives the errors and warnings that a check or pass finds in the contract or the options of the build. */
internal interface Reporter {
    /**
     * Reports a finding about the element of the contract at the JSON Pointer [pointer].
     *
     * An example is `/types/Order`, and `""` stands for the whole contract. The finding gets the file and line of that
     * element, also when the contract consists of several files.
     *
     * A finding about the options of the build has no place in the contract. Its [pointer] is `null`, and it gets no
     * location.
     *
     * After a finding with [Severity.ERROR] the run generates no files. The [id] is a stable code, for example
     * `RIALTO-G007`.
     */
    fun report(
        severity: Severity,
        id: String,
        message: String,
        pointer: String?,
    )
}

/**
 * Lets one pass write its contributions, read those of earlier passes, and report findings.
 *
 * After an error that the pass reports, no later pass and no emitter runs.
 */
internal interface ContributionWriter :
    Contributions,
    Reporter {

    /**
     * Writes [value] for [key].
     *
     * @throws IllegalStateException if [key] already has a value, or if another key with the same name has one
     */
    fun <T : Any> put(
        key: ContributionKey<T>,
        value: T,
    )

    /**
     * Replaces the value of [key] with the result of [change].
     *
     * Several passes can build one value together this way, such as the members of one generated class. When [key] has
     * no value yet, [change] gets the value that [initial] returns.
     *
     * @throws IllegalStateException if another key with the same name has a value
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
 * The [document] is the parsed contract, which gives each finding its file and line.
 */
internal class ContributionStore(
    private val document: LocatedDocument,
) : Contributions {
    private val values = mutableMapOf<ContributionKey<*>, Any>()

    /** The name of the pass that first wrote each key, for the message when another pass writes it again. */
    private val writers = mutableMapOf<ContributionKey<*>, String>()

    /** The keys that have a value by their name, to detect two keys with the same name. */
    private val keys = mutableMapOf<String, ContributionKey<*>>()

    private val reported = mutableListOf<GenerationDiagnostic>()

    /** The findings of the checks and then of the passes, in the order in which they were reported. */
    val diagnostics: List<GenerationDiagnostic>
        get() = reported.toList()

    override fun <T : Any> get(key: ContributionKey<T>): T? = values[key]?.let(key.type.javaObjectType::cast)

    /** Returns a reporter whose findings carry the [name] of a check or pass. */
    fun reporter(name: String): Reporter =
        object : Reporter {
            override fun report(
                severity: Severity,
                id: String,
                message: String,
                pointer: String?,
            ) {
                reported += GenerationDiagnostic(severity, id, message, pointer?.let(document::locate), name)
            }
        }

    /** Returns the writer for the pass with the name [pass]. */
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

    /**
     * Stores [value] for [key], and [writer] as the pass that first wrote it.
     *
     * @throws IllegalStateException if another key has the same name, or if [value] does not have the type of [key]
     */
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
