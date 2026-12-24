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

import dev.buijs.fabrio.codegen.api.GeneratedFile
import dev.buijs.fabrio.codegen.domain.DomainEmitter.constraint
import dev.buijs.fabrio.codegen.emit.CONSTRAINTS
import dev.buijs.fabrio.codegen.emit.FileNames
import dev.buijs.fabrio.codegen.emit.KotlinFile
import dev.buijs.fabrio.codegen.emit.VALIDATION
import dev.buijs.fabrio.codegen.emit.generatedHeader
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kdocText
import dev.buijs.fabrio.codegen.emit.kotlinPath
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.emit.nested
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.pipeline.Contributions
import dev.buijs.fabrio.codegen.pipeline.Emitter
import dev.buijs.fabrio.codegen.types.DomainNames

/** Writes the file `<domainPackage>/<Type>.kt` for each domain class of [DOMAIN_TYPES]. */
internal object DomainEmitter : Emitter {
    override val name: String = "domain.types"

    /** The property of a single-value object. */
    private const val WRAPPED = "value"

    override fun emit(
        ir: ContractIr,
        contributions: Contributions,
    ): List<GeneratedFile> {
        val contract =
            ir.document.file.fileName
                .toString()
        return contributions.getValue(DOMAIN_TYPES).map { type ->
            GeneratedFile(kotlinPath(type.packageName, type.name), render(contract, type))
        }
    }

    private fun render(
        contract: String,
        type: DomainType,
    ): String {
        val names = FileNames(inScope(type.form)::contains)
        val header = generatedHeader(contract, origin = "the contract")
        val body = documented(type.description, declaration(type, names))
        return KotlinFile(header, type.packageName, names).content(body)
    }

    /**
     * Returns the names of the properties of a class of [form].
     *
     * These names hide a package in the expressions of the `init` block.
     */
    private fun inScope(form: DomainForm): Set<String> =
        when (form) {
            is DomainForm.Record -> form.fields.map { it.name }.toSet() + form.constants.map { it.name }
            is DomainForm.Wrapper -> setOf(WRAPPED)
            else -> emptySet()
        }

    private fun declaration(
        type: DomainType,
        names: FileNames,
    ): String =
        when (val form = type.form) {
            is DomainForm.Enum -> if (form.extensible) extensible(type, form) else closed(type, form)
            is DomainForm.Wrapper -> wrapper(type, form, names)
            is DomainForm.Record -> record(type, form, names)
            is DomainForm.Union -> union(type, form)
        }

    private fun closed(
        type: DomainType,
        form: DomainForm.Enum,
    ): String {
        val members = form.members.map { (constant, wire) -> "$constant(${kotlinString(wire)})," }.joinToString("\n")

        return """
            |enum class ${type.name}(
            |    /** The value of the member in the contract. */
            |    val wire: kotlin.String,
            |) {
            |    ${members.nested(4)}
            |    ;
            |
            |    companion object {
            |        /** The member whose value in the contract is [wire]; null for a value that is no member. */
            |        fun of(wire: kotlin.String): ${type.className}? = entries.firstOrNull { it.wire == wire }
            |    }
            |}
            """.trimMargin()
    }

    private fun extensible(
        type: DomainType,
        form: DomainForm.Enum,
    ): String {
        val objects = form.members.map { (constant, wire) -> memberObject(type, constant, wire) }.joinToString("\n\n")
        val branches = form.members.map { (constant, wire) -> "${kotlinString(wire)} -> $constant" }.joinToString("\n")
        val other = DomainNames.OTHER

        return """
            |sealed interface ${type.name} {
            |    /** The value of the member in the contract. */
            |    val wire: kotlin.String
            |
            |    ${objects.nested(4)}
            |
            |    /** A value the contract does not list, kept as it is (`extensible: true`); only [of] and [other] make one. */
            |    @ConsistentCopyVisibility
            |    data class $other internal constructor(
            |        override val wire: kotlin.String,
            |    ) : ${type.className}
            |
            |    companion object {
            |        /** The member whose value in the contract is [wire]; [Other] for a value that is no member. */
            |        fun of(wire: kotlin.String): ${type.className} =
            |            when (wire) {
            |                ${branches.nested(16)}
            |                else -> $other(wire)
            |            }
            |
            |        /** The value [wire] as one the contract does not list, also when it is the value of a member. */
            |        fun other(wire: kotlin.String): ${type.className} = $other(wire)
            |    }
            |}
            """.trimMargin()
    }

    private fun memberObject(
        type: DomainType,
        constant: String,
        wire: String,
    ): String =
        """
        |data object $constant : ${type.className} {
        |    override val wire: kotlin.String
        |        get() = ${kotlinString(wire)}
        |}
        """.trimMargin()

    private fun wrapper(
        type: DomainType,
        form: DomainForm.Wrapper,
        names: FileNames,
    ): String {
        val members =
            listOfNotNull(
                initializer(type, form.checks, form.invariant, names),
                companion(form.checks, keys = emptyList()),
            )

        return """
            |@JvmInline
            |value class ${type.name}(
            |    val $WRAPPED: ${form.type},
            |)${body(members).nested(0)}
            """.trimMargin()
    }

    /**
     * Returns the class of an object with several properties.
     *
     * For example, a type with a constraint and an invariant becomes:
     * ```
     * data class Thing(
     *     val note: kotlin.String?,
     * ) : com.example.domain.Item {
     *     init {
     *         dev.buijs.fabrio.validation.api.Constraints()
     *             .check("note", this.note, NOTE_MAX_LENGTH)
     *             .throwIfFailed()
     *         com.example.domain.ThingInvariants.noteIsPolite(this)
     *     }
     *
     *     private companion object {
     *         val NOTE_MAX_LENGTH = dev.buijs.fabrio.validation.api.Constraint.MaxLength(280)
     *     }
     * }
     * ```
     *
     * A type without properties becomes a `data object`.
     */
    private fun record(
        type: DomainType,
        form: DomainForm.Record,
        names: FileNames,
    ): String {
        val declaration = if (form.fields.isEmpty()) "data object ${type.name}" else dataClass(type, form)
        val supertypes = if (form.supertypes.isEmpty()) "" else " : ${form.supertypes.joinToString()}"
        val constants =
            form.constants.map { constant ->
                """
                |override val ${identifier(constant.name)}: kotlin.String
                |    get() = ${kotlinString(constant.value)}
                """.trimMargin()
            }

        val members =
            constants +
                listOfNotNull(
                    initializer(type, form.checks, form.invariant, names),
                    companion(form.checks, form.keys),
                )

        return "$declaration$supertypes${body(members)}"
    }

    private fun dataClass(
        type: DomainType,
        form: DomainForm.Record,
    ): String {
        val properties =
            form.fields.joinToString("\n") { field ->
                val override = if (field.override) "override " else ""
                documented(field.description, "${override}val ${identifier(field.name)}: ${field.type},")
            }

        return """
            |data class ${type.name}(
            |    ${properties.nested(4)}
            |)
            """.trimMargin()
    }

    /**
     * Returns the private companion object with the constraints of [checks] and the functions of [keys].
     *
     * The result is `null` when there are none.
     */
    private fun companion(
        checks: List<DomainCheck>,
        keys: List<UniqueKeyFunction>,
    ): String? {
        val constraints = checks.map { "val ${it.constraint.constant} = ${constraint(it.constraint)}" }
        val functions = keys.map { "fun ${UniqueKeys.KEY}(value: ${it.type}): kotlin.Any = ${it.key}" }
        val members = constraints + functions
        if (members.isEmpty()) {
            return null
        }

        return """
            |private companion object {
            |    ${members.joinToString("\n").nested(4)}
            |}
            """.trimMargin()
    }

    private fun union(
        type: DomainType,
        form: DomainForm.Union,
    ): String {
        val members = form.members.map { documented(it.description, "val ${identifier(it.name)}: ${it.type}") }

        return """
            |sealed interface ${type.name} {
            |    ${members.joinToString("\n").nested(4)}
            |}
            """.trimMargin()
    }

    /**
     * Returns the `init` block, or `null` when the class has no checks and no invariant.
     *
     * The block first checks the constraints and then calls the authored invariant.
     */
    private fun initializer(
        type: DomainType,
        checks: List<DomainCheck>,
        invariant: String?,
        names: FileNames,
    ): String? {
        val statements =
            listOfNotNull(
                checks.takeIf { it.isNotEmpty() }?.let { constraintChecks(it, names) },
                invariant?.let {
                    val invariants = names.expression("${type.packageName}.${type.name}Invariants")
                    "$invariants.${identifier(it)}(this)"
                },
            )

        if (statements.isEmpty()) {
            return null
        }

        return """
            |init {
            |    ${statements.joinToString("\n").nested(4)}
            |}
            """.trimMargin()
    }

    private fun constraintChecks(
        checks: List<DomainCheck>,
        names: FileNames,
    ): String {
        val calls =
            checks.joinToString("\n") { check ->
                ".check(${kotlinString(check.property)}, ${check.value}, ${check.constraint.constant})"
            }

        return """
            |${names.expression(CONSTRAINTS)}()
            |    ${calls.nested(4)}
            |    .throwIfFailed()
            """.trimMargin()
    }

    /**
     * Returns the expression that makes [constraint].
     *
     * The companion object does not see the properties of the class. None of them can hide a package here, so the names
     * need no alias.
     */
    private fun constraint(constraint: DomainConstraint): String {
        // The key of `UniqueItems` is a lambda, written after the class.
        val (lambdas, values) = constraint.arguments.partition { it.startsWith("{") }
        val typeArguments = constraint.typeArgument?.let { "<$it>" }.orEmpty()
        val type = "$VALIDATION.${constraint.name}$typeArguments"
        return if (lambdas.isEmpty()) "$type(${values.joinToString()})" else "$type ${lambdas.single()}"
    }

    /**
     * Returns the [members] of a class between braces, with a blank line between them.
     *
     * The result is empty when there are no members, because the class then has no braces.
     */
    private fun body(members: List<String>): String {
        if (members.isEmpty()) {
            return ""
        }

        return """
            | {
            |    ${members.joinToString("\n\n").nested(4)}
            |}
            """.trimMargin()
    }

    /** Returns the [declaration] with its [description] as KDoc above it, if there is a description. */
    private fun documented(
        description: String?,
        declaration: String,
    ): String = listOfNotNull(description?.let(::kdoc), declaration).joinToString("\n")

    private fun kdoc(text: String): String {
        val lines = kdocText(text.trim()).lines()
        return lines.singleOrNull()?.let { "/** $it */" }
            ?: (listOf("/**") + lines.map { if (it.isBlank()) " *" else " * $it" } + " */").joinToString("\n")
    }
}
