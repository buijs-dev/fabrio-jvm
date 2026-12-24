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
package dev.buijs.fabrio.codegen.types

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.emit.memberName
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.rialto.core.index.api.TypeIndex

/**
 * Finds the names of the domain classes of the contract.
 *
 * [generatedPackage] is the package of the domain code that Fabrio generates itself, such as commands and mappings.
 *
 * The options choose the mode:
 * - With a [type index][FabrioOptions.typeIndex] the build is code-first. The domain is authored and exported
 *   ([Exported]).
 * - With only a [FabrioOptions.domainPackage] the build is contract-first. Fabrio generates the domain ([Generated]).
 */
internal sealed class DomainNames(
    val generatedPackage: String,
) {
    /** Returns the qualified class of the type or shape [name], or `null` when the build has none for it. */
    abstract fun className(name: String): String?

    /**
     * Returns the Kotlin name of [member] of [enum] after `<Type>.`, or `null` when the build has none for it.
     *
     * For example, the name is `Standard`, or `Standard()` for a Java record.
     */
    abstract fun member(
        enum: TypeIr.Enum,
        member: String,
    ): String?

    /**
     * Returns whether the members of [enum] are classes, rather than the constants of an `enum class`.
     *
     * Each member is then a `data object` or a record, and a value is matched by its class instead of its name.
     */
    abstract fun isSealed(enum: TypeIr.Enum): Boolean

    /** Returns the nested class of [enum] that holds an unknown value, or `null` when it has none. */
    abstract fun holder(enum: TypeIr.Enum): String?

    /**
     * The names of a domain that is written in Kotlin or Java and exported with `rialtoExport`, as [index] has them.
     */
    class Exported(
        generatedPackage: String,
        private val index: TypeIndex,
    ) : DomainNames(generatedPackage) {

        override fun className(name: String): String? = (index.types[name] ?: index.shapes[name])?.className

        override fun member(
            enum: TypeIr.Enum,
            member: String,
        ): String? {
            val indexed =
                index.types[enum.name]
                    ?: return null

            val name =
                indexed.members[member]
                    ?: return null

            return if (indexed.enum == TypeIndex.EnumForm.RECORDS) {
                "$name()"
            } else {
                name
            }
        }

        override fun isSealed(enum: TypeIr.Enum): Boolean {
            val form =
                index.types[enum.name]?.enum
                    ?: return false

            return form == TypeIndex.EnumForm.OBJECTS || form == TypeIndex.EnumForm.RECORDS
        }

        override fun holder(enum: TypeIr.Enum): String? = index.types[enum.name]?.other
    }

    /**
     * The names of a domain that Fabrio generates from the contract into [generatedPackage].
     *
     * A member of an enum is in Pascal case. A closed enum is an `enum class`. An extensible enum has a `data object`
     * for each member, and `Other` for any other value.
     */
    class Generated(
        generatedPackage: String,
    ) : DomainNames(generatedPackage) {

        override fun className(name: String): String = "$generatedPackage.$name"

        override fun member(
            enum: TypeIr.Enum,
            member: String,
        ): String = memberName(member)

        override fun isSealed(enum: TypeIr.Enum): Boolean = enum.declaration.extensible

        override fun holder(enum: TypeIr.Enum): String? =
            if (enum.declaration.extensible) {
                OTHER
            } else {
                null
            }
    }

    companion object {
        /** The class of a generated extensible enum that holds a value outside the contract. */
        const val OTHER: String = "Other"

        /** Returns the names for the mode that [options] choose, or `null` when the build has no domain to map to. */
        fun of(options: FabrioOptions): DomainNames? {
            val domainPackage =
                options.domainPackage
                    ?: return null

            val index =
                options.typeIndex
                    ?: return Generated(domainPackage)

            return Exported(domainPackage, TypeIndex.read(index))
        }
    }
}
