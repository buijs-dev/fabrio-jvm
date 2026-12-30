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
import dev.buijs.rialto.core.model.api.MappingConverterScope

/**
 * Decides how often an external converter is called between the types [wire] and [domain] (M3.9).
 *
 * The [declared] scope decides when there is one. Otherwise the converter is called for each element when the domain
 * has a collection, unless the wire has a single value there. Any other value is converted once.
 */
internal class ConverterScope(
    wire: KotlinType,
    domain: KotlinType,
    declared: MappingConverterScope?,
) {
    private val wire = Form.of(wire)

    private val domain = Form.of(domain)

    /** Whether the converter is called once, with the whole value. */
    val whole: Boolean =
        when (declared) {
            MappingConverterScope.WHOLE -> true
            MappingConverterScope.ELEMENT -> false
            null -> !this.domain.hasElements || this.wire == Form.ONE
        }

    /**
     * Why the converter cannot be called for each element as its scope asks, or `null` when it can.
     *
     * Both sides need the same kind of elements. A side that takes any value also works, because the mapper checks that
     * value.
     */
    val problem: String?
        get() {
            val typed = setOf(wire, domain) - Form.ANY
            val shared = typed.singleOrNull()?.hasElements == true
            return if (whole || shared) null else "the wire has ${wire.text} and the domain ${domain.text}"
        }

    /** What a type is for a converter that is called for each element, with [text] to describe it. */
    private enum class Form(
        val text: String,
        val hasElements: Boolean,
    ) {
        LIST("a list", hasElements = true),
        MAP("a map", hasElements = true),
        ANY("any value", hasElements = false),
        ONE("one value", hasElements = false),
        ;

        companion object {
            fun of(type: KotlinType): Form =
                when (type) {
                    is KotlinType.ListOf, is KotlinType.SetOf -> LIST
                    is KotlinType.MapOf -> MAP
                    KotlinType.ANY -> ANY
                    else -> ONE
                }
        }
    }
}
