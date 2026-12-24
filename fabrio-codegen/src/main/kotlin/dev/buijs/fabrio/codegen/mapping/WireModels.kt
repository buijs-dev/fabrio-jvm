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

import dev.buijs.fabrio.codegen.emit.PRESENCE
import dev.buijs.fabrio.codegen.emit.PRESENCE_NON_NULL
import dev.buijs.fabrio.codegen.types.KotlinType

/**
 * A property of a wire model.
 *
 * [specName] is its name in the schema, and [name] is its name in Kotlin. [nullable] is whether the schema allows null,
 * which is separate from [required].
 */
internal data class WireProperty(
    val specName: String,
    val name: String,
    val type: KotlinType,
    val required: Boolean,
    val nullable: Boolean,
) {
    /** Whether the Kotlin property can hold null, because it is optional or the schema allows null. */
    val kotlinNullable: Boolean
        get() = !required || nullable

    /**
     * The type that tells an absent property from a null, or `null` when the model holds the value itself.
     *
     * An optional property has such a type, and so has every property that takes null. The type has the functions `of`,
     * `isPresent`, `get` and `orElse`. For a property that does not take null, it is [PRESENCE_NON_NULL].
     *
     * The model holds any other required property itself. That property is still nullable in Kotlin, so that a missing
     * value reaches validation.
     */
    val presence: String?
        get() =
            when {
                nullable -> PRESENCE
                required -> null
                else -> PRESENCE_NON_NULL
            }
}

/** The wire model [className], which is generated from [schema] and has [properties]. */
internal data class WireModel(
    val schema: String,
    val className: String,
    val properties: List<WireProperty>,
) {
    val simpleName: String
        get() = className.substringAfterLast('.')

    /** Returns the property that is named [name] in the schema, or `null` when there is none. */
    fun property(name: String): WireProperty? = properties.firstOrNull { it.specName == name }
}
