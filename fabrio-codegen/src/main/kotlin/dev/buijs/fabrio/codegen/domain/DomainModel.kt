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

import dev.buijs.fabrio.codegen.pipeline.ContributionKey

/** The domain classes that Fabrio generates for a contract-first build, one per type in the order of the contract. */
internal val DOMAIN_TYPES: ContributionKey<List<DomainType>> = ContributionKey.of("domain.types")

/** One type of the contract as a Kotlin declaration in [packageName], in the file `<name>.kt`. */
internal data class DomainType(
    val packageName: String,
    val name: String,
    val description: String?,
    val form: DomainForm,
) {
    val className: String
        get() = "$packageName.$name"
}

/** The way in which a type is declared in Kotlin. */
internal sealed class DomainForm {
    /**
     * An enum, where [members] has the constant of each member with its value in the contract.
     *
     * A closed enum is an `enum class`. An extensible enum is a sealed interface with a `data object` for each member,
     * and `Other` for any other value.
     */
    data class Enum(
        val members: Map<String, String>,
        val extensible: Boolean,
    ) : DomainForm()

    /** A single-value object (`wraps`), which is a `@JvmInline value class` with one property `value`. */
    data class Wrapper(
        val type: String,
        val checks: List<DomainCheck>,
        val invariant: String?,
    ) : DomainForm()

    /**
     * An entity, value object or projection.
     *
     * It is a `data class` of its [fields], or a `data object` when it has none. It implements each union that it is a
     * variant of, and holds the discriminator values of those unions as [constants].
     *
     * The companion object holds the constraints of the [checks], and the [keys] that those constraints use.
     */
    data class Record(
        val fields: List<DomainField>,
        val supertypes: List<String>,
        val constants: List<DomainConstant>,
        val checks: List<DomainCheck>,
        val keys: List<UniqueKeyFunction>,
        val invariant: String?,
    ) : DomainForm()

    /** A union, which is a sealed interface with the discriminator and the identity that its variants share. */
    data class Union(
        val members: List<DomainField>,
    ) : DomainForm()
}

/**
 * A property of a class with its Kotlin type.
 *
 * [override] is set for a property that a union declares.
 */
internal data class DomainField(
    val name: String,
    val type: String,
    val description: String? = null,
    val override: Boolean = false,
)

/** The discriminator value of a variant, such as `method = "card"`. */
internal data class DomainConstant(
    val name: String,
    val value: String,
)

/**
 * One check of `dev.buijs.fabrio.validation.api.Constraints`, written as `.check("<property>", <value>, <constant>)`.
 *
 * [value] reads the property from `this`. The constant holds the [constraint].
 */
internal data class DomainCheck(
    val property: String,
    val value: String,
    val constraint: DomainConstraint,
)

/**
 * A constraint as a [constant] of the companion object, so that a class makes it once and not for every object.
 *
 * [name] is a class in `dev.buijs.fabrio.validation.api` with the class around it, such as `Constraint.MaxLength`. An
 * argument that is a lambda follows the class, such as the key `{ it.id }` of `Constraint.UniqueItems`. [typeArgument]
 * is set for a class with a type parameter.
 */
internal data class DomainConstraint(
    val constant: String,
    val name: String,
    val arguments: List<String>,
    val typeArgument: String?,
)
