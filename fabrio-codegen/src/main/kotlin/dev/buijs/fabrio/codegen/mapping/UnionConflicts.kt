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
 * Finds what the mappers of the unions of one source cannot tell apart (M3.10).
 *
 * The result is a message for each union, by the pointer of the union.
 *
 * **Toward the wire.** A variant maps through one mapper, which does not know for which union it is called. The mapper
 * therefore writes one value for each discriminator. A variant also needs one value when it maps toward the wire but
 * none of its unions does.
 *
 * **Toward the domain.** A union finds its variant by the class of the wire model, not by the value of the
 * discriminator.
 */
internal object UnionConflicts {
    fun of(source: SourceMappers): List<Pair<String, String>> =
        source.unions.flatMap(::read) + written(source.unions) + source.targets.flatMap(::ambiguous)

    /** Returns the discriminators for which [target] does not have exactly one value to write. */
    private fun ambiguous(target: TargetMapping): List<Pair<String, String>> {
        if (!target.direction.toDto) {
            return emptyList()
        }

        // A mapping can also name the discriminator of the contract, whose value then goes to the wire.
        val named = target.links.filter { it.field !in target.customs }.associate { it.wire to it.spec.constants }
        return (named + target.dtoConstants).filterValues { it.size > 1 }.map { (property, values) ->
            target.pointer to
                "The mapper of the schema ${target.schema} writes `$property`, for which its unions give " +
                "${values.joinToString(" and ") { "'$it'" }}, and no mapping of a union toward the wire says which"
        }
    }

    /**
     * Returns the variants of [union] that share a schema.
     *
     * The class of the wire model does not tell which of those variants it is.
     */
    private fun read(union: UnionMapping): List<Pair<String, String>> {
        if (!union.toTarget) {
            return emptyList()
        }

        return union.variants.groupBy { it.apiSchema }.mapNotNull { (schema, same) ->
            val first = same.first()
            same.firstOrNull { it.variant != first.variant }?.let { other ->
                union.pointer to
                    "The values '${first.apiValue}' and '${other.apiValue}' of the union ${union.schema} have one " +
                    "schema, $schema, but the variants ${first.variant} and ${other.variant}, which its " +
                    "mapper cannot tell apart yet"
            }
        }
    }

    /** Returns the variants that get different values of one discriminator from two of [unions] toward the wire. */
    private fun written(unions: List<UnionMapping>): List<Pair<String, String>> =
        unions
            .filter { it.toDto }
            .flatMap { union -> union.variants.map { union to it } }
            .groupBy { (union, variant) -> Triple(variant.apiSchema, variant.variant, union.discriminator) }
            .values
            .mapNotNull { uses ->
                val (union, variant) = uses.first()
                uses.firstOrNull { it.second.apiValue != variant.apiValue }?.let { (other, another) ->
                    other.pointer to
                        "The mapper of the schema ${variant.apiSchema} writes '${variant.apiValue}' to " +
                        "`${union.discriminator}` for the union ${union.schema} and '${another.apiValue}' for the " +
                        "union ${other.schema}, which it cannot tell apart yet"
                }
            }
}
