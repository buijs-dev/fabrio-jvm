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

import dev.buijs.fabrio.codegen.emit.constantName
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.ir.PropertyIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.types.HeldTypes
import dev.buijs.rialto.core.model.api.TypeExpression.Scalar
import java.math.BigDecimal

/**
 * Makes the checks for the declarative constraints of one [type], each with a constant of its own.
 *
 * Use one instance for each type, because it remembers which names of constants are taken.
 */
internal class DomainConstraints(
    private val types: DomainTypes,
    private val held: HeldTypes,
    private val uniqueKeys: UniqueKeys,
    private val type: TypeIr,
) {
    /**
     * The names of the constants so far.
     *
     * A property cannot hide a constant, because its name starts with a lower case letter in the contract.
     */
    private val taken = mutableSetOf<String>()

    /** Returns the checks of a single-value object that wraps a value of the type [wraps]. */
    fun wrapped(wraps: TypeRef): List<DomainCheck> =
        listOfNotNull(precision(wraps)).map { DomainCheck(VALUE, "this.$VALUE", constant(VALUE, it)) }

    /**
     * Returns the checks for the constraints of [property], which the class holds as [name].
     *
     * Only the constraints that apply to the type of the property count, as in JSON Schema.
     */
    fun of(
        name: String,
        property: PropertyIr,
    ): List<DomainCheck> {
        val read = "this.${identifier(name)}"
        val value = if (property.isWrapped()) "$read${if (held.nullable(type, name)) "?." else "."}$VALUE" else read
        return constraints(property).map { DomainCheck(name, value, constant(name, it)) }
    }

    /**
     * Returns the key for the elements of [property], a list with `uniqueItems` (D3.8).
     *
     * The result is `null` when the property is no such list, or when its elements need no key.
     */
    fun uniqueKey(property: PropertyIr): UniqueKey? =
        uniqueList(property)?.let { uniqueKeys.of(it.element, it.nullableElements) }

    private fun constraints(property: PropertyIr): List<Constraint> {
        val scalar = property.checkedScalar()
        val type = property.type
        return when {
            scalar == Scalar.STRING -> text(property)
            scalar in Scalar.NUMERIC -> number(property)
            type is TypeRef.ListOf || type is TypeRef.SetOf -> items(property)
            else -> emptyList()
        }
    }

    private fun text(property: PropertyIr): List<Constraint> {
        val declaration = property.declaration
        return listOfNotNull(
            constraint("Constraint.MinLength", declaration.minLength),
            constraint("Constraint.MaxLength", declaration.maxLength),
            constraint("Constraint.Pattern", declaration.pattern?.let(::regex)),
        )
    }

    private fun number(property: PropertyIr): List<Constraint> {
        val declaration = property.declaration
        return listOfNotNull(
            constraint("NumberConstraint.Minimum", declaration.minimum),
            constraint("NumberConstraint.ExclusiveMinimum", declaration.exclusiveMinimum),
            constraint("NumberConstraint.Maximum", declaration.maximum),
            constraint("NumberConstraint.ExclusiveMaximum", declaration.exclusiveMaximum),
            constraint("NumberConstraint.MultipleOf", declaration.multipleOf),
            precision(property.type),
        )
    }

    private fun items(property: PropertyIr): List<Constraint> {
        val declaration = property.declaration
        return listOfNotNull(
            constraint("Constraint.MinItems", declaration.minItems),
            constraint("Constraint.MaxItems", declaration.maxItems),
            uniqueItems(property),
        )
    }

    /** Returns the constraint [name] with its [bound], or `null` when the contract does not declare the bound. */
    private fun constraint(
        name: String,
        bound: Any?,
    ): Constraint? =
        when (bound) {
            null -> null
            is BigDecimal -> Constraint(name, listOf("\"${bound.toPlainString()}\""))
            else -> Constraint(name, listOf(bound.toString()))
        }

    /**
     * Returns the constraint that the list [property] has no equal elements, or `null` without `uniqueItems`.
     *
     * The elements compare by their [uniqueKey], or as they are when they need no key. The constraint names the type
     * of the elements, because Kotlin cannot infer it for a constant.
     */
    private fun uniqueItems(property: PropertyIr): Constraint? =
        uniqueList(property)?.let { list ->
            Constraint(
                name = "Constraint.UniqueItems",
                arguments = listOfNotNull(uniqueKey(property)?.lambda),
                typeArgument = types.kotlin(list.element) + if (list.nullableElements) "?" else "",
            )
        }

    /**
     * Returns the type that the class holds for [property], or `null` when it is no list with `uniqueItems`.
     *
     * A list of references holds the identities themselves, which compare as any other value.
     */
    private fun uniqueList(property: PropertyIr): TypeRef.ListOf? =
        (held.of(property) as? TypeRef.ListOf)?.takeIf { property.declaration.uniqueItems }

    /**
     * Returns the constraint that a value fits `decimal(p,s)` (K2.2).
     *
     * The value may have at most `s` digits after the decimal point, and at most `p - s` digits before it.
     *
     * The result is `null` for any other [type]. That includes a value object that wraps a decimal, because its own
     * class has this check.
     */
    private fun precision(type: TypeRef): Constraint? {
        val scalar = type as? TypeRef.Scalar ?: return null
        val precision = scalar.precision ?: return null
        return Constraint("Constraint.Precision", listOf("$precision", "${scalar.scale}"))
    }

    /** Returns the expression that compiles the ECMA-262 [pattern] as a Kotlin `Regex` (K2.6). */
    private fun regex(pattern: String): String = "kotlin.text.Regex(${kotlinString(EcmaPattern.translate(pattern))})"

    /**
     * Returns the [constraint] of the property [name] in a constant with a free name, such as `CODE_PATTERN`.
     *
     * The name leaves out the class around the constraint. When a constant already has that name, the new one gets a
     * number after it.
     */
    private fun constant(
        name: String,
        constraint: Constraint,
    ): DomainConstraint {
        val constant = "${constantName(name)}_${constantName(constraint.name.substringAfter('.'))}"
        val numbered = generateSequence(2) { it + 1 }.map { "${constant}_$it" }
        return DomainConstraint(
            constant = (sequenceOf(constant) + numbered).first(taken::add),
            name = constraint.name,
            arguments = constraint.arguments,
            typeArgument = constraint.typeArgument,
        )
    }

    /**
     * Returns the scalar that the constraints of this property apply to, also when a value object wraps that scalar.
     */
    private fun PropertyIr.checkedScalar(): String? =
        when (val type = type) {
            is TypeRef.Scalar -> type.name
            is TypeRef.Named -> (types.wrapped(type) as? TypeRef.Scalar)?.name
            else -> null
        }

    private fun PropertyIr.isWrapped(): Boolean = (type as? TypeRef.Named)?.let(types::wrapped) != null

    /** A constraint that has no constant yet, with the same properties as [DomainConstraint]. */
    private class Constraint(
        val name: String,
        val arguments: List<String>,
        val typeArgument: String? = null,
    )

    private companion object {
        /** The property of a single-value object. */
        const val VALUE = "value"
    }
}
