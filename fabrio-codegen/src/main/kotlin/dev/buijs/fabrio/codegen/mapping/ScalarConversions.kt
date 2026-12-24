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
package dev.buijs.fabrio.codegen.mapping

import dev.buijs.fabrio.codegen.emit.CONVERTERS
import dev.buijs.fabrio.codegen.emit.lowerFirst

/**
 * Finds the runtime converter between the Kotlin classes of two values that correspond by the table of M3.13.
 *
 * Each direction has a converter of its own, named `<from>To<To>` by the simple names of the classes.
 *
 * **Guarded.** A conversion toward a class that holds less can fail, such as text toward a `java.util.UUID` or a
 * `kotlin.Long` toward a `kotlin.Int`. The failure names the place of the value (M3.4).
 *
 * **Widening.** A conversion toward text, toward a larger number, or between an instant and a date-time never fails.
 */
internal object ScalarConversions {
    /**
     * Returns how a value of the class [from] converts to the class [to].
     *
     * The two classes must be a pair of the table.
     */
    fun of(
        from: String,
        to: String,
    ): ScalarConversion {
        val name = "$CONVERTERS.${simple(from).lowerFirst()}To${simple(to)}"
        return ScalarConversion(name, guarded = from to to in GUARDED)
    }

    /** Returns the simple name of [type] in the form that a converter has it, such as `Uuid` for `UUID`. */
    private fun simple(type: String): String = WORDS[type] ?: type.substringAfterLast('.')

    private const val STRING = "kotlin.String"
    private const val INT = "kotlin.Int"
    private const val LONG = "kotlin.Long"
    private const val DOUBLE = "kotlin.Double"
    private const val DECIMAL = "java.math.BigDecimal"
    private const val UUID = "java.util.UUID"
    private const val URI = "java.net.URI"
    private const val BYTES = "kotlin.ByteArray"
    private const val INSTANT = "java.time.Instant"
    private const val OFFSET_DATE_TIME = "java.time.OffsetDateTime"

    /**
     * The classes that are text on the wire, also as the key of a map.
     *
     * Reading them is guarded, because a text may not have the right form.
     */
    private val TEXT =
        listOf(
            INT,
            LONG,
            DECIMAL,
            UUID,
            URI,
            BYTES,
            INSTANT,
            OFFSET_DATE_TIME,
            "java.time.LocalDate",
            "java.time.LocalTime",
            "java.time.LocalDateTime",
            "java.time.ZonedDateTime",
            "java.time.Duration",
            "java.time.Period",
        )

    /** The narrowing conversions between numbers, which fail for a value that is out of range or has a fraction. */
    private val NARROWING =
        setOf(
            LONG to INT,
            DECIMAL to INT,
            DECIMAL to LONG,
            DOUBLE to INT,
            DOUBLE to LONG,
            LONG to DOUBLE,
            DECIMAL to DOUBLE,
            DOUBLE to DECIMAL,
        )

    private val WORDS = mapOf(UUID to "Uuid", URI to "Uri")

    private val GUARDED: Set<Pair<String, String>> = NARROWING + TEXT.map { STRING to it }
}

/**
 * The runtime converter [function].
 *
 * When it is [guarded], the function also takes the place of the value for the message of its failure.
 */
internal data class ScalarConversion(
    val function: String,
    val guarded: Boolean,
)
