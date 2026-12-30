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

/**
 * Returns why the texts that a mapping declares for this enum value do not fit the `format` of its schema.
 *
 * The result is empty when the schema has no format with a class of its own ([WireFormat]). It is also empty for a value
 * with a converter, because the mapper then does not use the declared texts.
 */
internal fun MappedValue.formatProblems(): List<String> {
    val format = WireFormat.of(property.type.innermost)
    return if (format == null || converter != null) emptyList() else malformed(format) + ambiguous(format)
}

/** Returns a problem for each text of the wire that does not have [format], so that no value can equal it (M3.3). */
private fun MappedValue.malformed(format: WireFormat): List<String> {
    val sent = if (toDto) spec.keptMembers.map { it.wire } + listOfNotNull(spec.dtoFallback) else emptyList()
    return (spec.members.map { it.wire } + sent).distinct().mapNotNull { formatProblem(field, it, format) }
}

/**
 * Returns a problem for each group of texts that stand for one value, but that the mapping reads as several members.
 *
 * For example, `2026-01-01T00:00Z` and `2026-01-01T00:00:00Z` are the same `date-time`. Toward the wire this is no
 * problem, because nothing reads the texts back.
 */
private fun MappedValue.ambiguous(format: WireFormat): List<String> {
    val read = if (toDto) emptyList() else spec.members.filter { format.read(it.wire) != null }
    return read
        .groupBy { format.read(it.wire) }
        .values
        .filter { pairs -> pairs.distinctBy { it.member }.size > 1 }
        .map { pairs ->
            val texts = pairs.joinToString(" and ") { "`${it.wire}`" }
            "reads $texts of `$field` as different members, but they are one `${format.format}` (M3.5)"
        }
}

/**
 * Returns the members of this enum value that would come back as another member, with that other member.
 *
 * Texts of a schema with a format compare by their value, as the mapper compares them.
 */
internal fun MappedValue.misreadMembers(): Map<String, String> {
    val format = WireFormat.of(property.type.innermost)
    return spec.misreadMembers { text -> if (format == null) text else format.read(text) }
}

/** Returns the problem that the [text] of [name] does not have [format], or `null` when it has. */
internal fun formatProblem(
    name: String,
    text: String,
    format: WireFormat,
): String? {
    val problem = "gives `$name` the text `$text`, which is no `${format.format}` (M3.3)"
    return problem.takeIf { format.read(text) == null }
}
