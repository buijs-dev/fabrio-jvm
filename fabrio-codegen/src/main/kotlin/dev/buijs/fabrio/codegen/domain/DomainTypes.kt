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

package dev.buijs.fabrio.codegen.domain

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.types.DomainNames
import dev.buijs.fabrio.codegen.types.HeldTypes
import dev.buijs.fabrio.codegen.types.KotlinTypes

/**
 * Finds the Kotlin types of the domain classes that Fabrio generates into [packageName] for a contract-first build.
 *
 * A named type is its class in that package. A property holds what [HeldTypes] returns for it.
 */
internal class DomainTypes(
    private val ir: ContractIr,
    val packageName: String,
) {
    private val held = HeldTypes(ir)

    private val types = KotlinTypes(ir, DomainNames.Generated(packageName))

    /** Returns the Kotlin type of the property [name] in the class of [type], with `?` when it can be null. */
    fun kotlin(
        type: TypeIr,
        name: String,
    ): String =
        types.kotlin(held.of(type.properties.getValue(name))).source + if (held.nullable(type, name)) "?" else ""

    fun kotlin(type: TypeRef): String = types.kotlin(type).source

    /** Returns the type that the value object [type] wraps, or `null` when it is no single-value object. */
    fun wrapped(type: TypeRef.Named): TypeRef? = (ir.types[type.name] as? TypeIr.Value)?.wraps

    companion object {
        /** Returns whether the [options] choose contract-first, with a `domainPackage` and without a type index. */
        fun generates(options: FabrioOptions): Boolean = options.domainPackage != null && options.typeIndex == null
    }
}
