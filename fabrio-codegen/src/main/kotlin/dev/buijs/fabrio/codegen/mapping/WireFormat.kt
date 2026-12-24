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

import dev.buijs.fabrio.codegen.types.KotlinType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.UUID

/**
 * A [format] of a `string` schema for which the wire models have their own class [type] (M3.1).
 *
 * A schema with another format, such as `time` or `email`, is a `kotlin.String`. The formats `time-local` and
 * `date-time-local` are those of the OpenAPI registry without an offset (M3.13).
 */
internal enum class WireFormat(
    val format: String,
    val type: String,
    private val parse: (String) -> Any,
) {
    UUID("uuid", "java.util.UUID", ::wholeUuid),
    DATE_TIME("date-time", "java.time.OffsetDateTime", OffsetDateTime::parse),
    DATE("date", "java.time.LocalDate", LocalDate::parse),
    TIME_LOCAL("time-local", "java.time.LocalTime", LocalTime::parse),
    DATE_TIME_LOCAL("date-time-local", "java.time.LocalDateTime", LocalDateTime::parse),
    URI("uri", "java.net.URI", ::absoluteUri),
    ;

    /**
     * Returns the value that [text] stands for, or `null` when [text] does not have this format.
     *
     * Two texts can stand for one value. For example, `10:00` and `10:00:00` are the same `time-local`.
     */
    fun read(text: String): Any? = runCatching { parse(text) }.getOrNull()

    companion object {
        /** Returns the format whose values are a [type], or `null` when no format has that type. */
        fun of(type: KotlinType): WireFormat? = entries.firstOrNull { it.type == type.source }
    }
}

/**
 * Returns the UUID that [text] writes in full, in upper or lower case.
 *
 * `UUID.fromString` also takes groups of another length, and drops the digits that do not fit. For example, it reads
 * `100000000-0-0-0-0` as the UUID of only zeros.
 *
 * @throws IllegalArgumentException if [text] is no UUID, or does not write it in full
 */
private fun wholeUuid(text: String): UUID {
    val uuid = UUID.fromString(text)
    require(uuid.toString().equals(text, ignoreCase = true)) { "'$text' is no UUID in full" }
    return uuid
}

/**
 * Returns the URI that [text] writes, which starts with a scheme such as `https:` or `urn:`.
 *
 * `URI.create` also takes a relative reference, such as `../pending` or an empty text. OpenAPI has the format
 * `uri-reference` for those.
 *
 * @throws IllegalArgumentException if [text] is no URI, or has no scheme
 */
private fun absoluteUri(text: String): java.net.URI {
    val uri = java.net.URI.create(text)
    require(uri.isAbsolute) { "'$text' has no scheme" }
    return uri
}
