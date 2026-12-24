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
package dev.buijs.fabrio.codegen.emit

/**
 * Decides how the expressions of one file name a class or function.
 *
 * A property in scope hides a package of the same name in an expression. For example, with a property `dev`,
 * `dev.buijs.fabrio...` reads that property.
 *
 * A name whose package starts with a name that [isHidden] accepts is imported with an alias. The file writes these
 * aliases as [imports]. Every other name is written in full, and so is a name in the place of a type.
 */
internal class FileNames(
    private val isHidden: (String) -> Boolean,
) {
    private val aliases = sortedMapOf<String, String>()

    /** The imports of the names used so far in sorted order, such as `dev.example.Tag as dev_example_Tag`. */
    val imports: List<String>
        get() = aliases.map { (name, alias) -> "$name as $alias" }

    /** Returns the name of the class or top-level function [name] in an expression. */
    fun expression(name: String): String {
        val root = name.substringBefore('.', missingDelimiterValue = "")
        return if (isHidden(root)) aliases.getOrPut(name) { alias(name) } else name
    }

    /**
     * Returns an alias for [name] that is free in this file, such as `dev_example_Tag` for `dev.example.Tag`.
     *
     * A name in scope or another import can already have that alias. The alias then gets a number after it.
     */
    private fun alias(name: String): String {
        val alias = name.replace('.', '_')
        val numbered = generateSequence(2) { it + 1 }.map { "$alias$it" }
        return (sequenceOf(alias) + numbered).first { !isHidden(it) && it !in aliases.values }
    }
}
