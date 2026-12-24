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

import dev.buijs.fabrio.codegen.emit.FileNames

/**
 * The names of the locals and parameters in a mapper.
 *
 * A local hides a package of the same name in the expressions of the mapper. With a local `index`, the expression
 * `index.model.Item` reads a property of that local instead of naming the class.
 */
internal object MapperLocals {
    /** The index of an element in a list or set. */
    const val INDEX = "index"

    /** The key of an entry in a map. */
    const val KEY = "key"

    private val FIXED = setOf("source", "mapping", "it", "value")

    /** Matches the local of an element at any depth, in the form that [element] returns. */
    private val ELEMENT = Regex("($INDEX|$KEY)\\d*")

    /**
     * Returns the local for the [name] of an element that is [depth] collections deep.
     *
     * Each collection inside another has a local of its own, so `index` is followed by `index2` and `index3`.
     */
    fun element(
        name: String,
        depth: Int,
    ): String = if (depth == 1) name else "$name$depth"

    /** Returns the names of a file with these locals, where the [properties] in scope also hide a package. */
    fun names(properties: Set<String>): FileNames = FileNames { it in properties || isLocal(it) }

    private fun isLocal(name: String): Boolean = name in FIXED || ELEMENT.matches(name)
}
