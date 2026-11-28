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

package dev.buijs.fabrio.codegen.frontend

import dev.buijs.fabrio.codegen.ir.DeclarationRef
import dev.buijs.fabrio.codegen.ir.DocumentRef
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.ir.SourceIr.Document
import dev.buijs.fabrio.codegen.ir.SourceIr.Sql
import dev.buijs.fabrio.codegen.ir.TableRef
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.ir.typeKind
import dev.buijs.rialto.core.model.Contract
import dev.buijs.rialto.core.model.TypeExpression
import dev.buijs.rialto.core.sources.ExternalRef
import dev.buijs.rialto.core.sources.LoadedSource
import dev.buijs.rialto.core.sources.Sources
import java.nio.file.Path

/**
 * Looks up the references of one contract that rialto-core validated. Validation already resolved every
 * reference (K1.2) and checked every type expression, so the resolver only looks them up; it checks nothing again
 * (K1.7). A lookup that still fails is a gap in the checks of rialto-core, not a mistake of the author, and is an
 * [IllegalStateException].
 */
internal class ContractResolver(
    val contract: Contract,
    private val file: Path,
    private val sources: Sources,
) {
    fun source(name: String): SourceIr {
        val source =
            sources.loaded[name]
                ?: unresolved("the source '$name' was not loaded")

        val declaration = contract.sources.getValue(name)
        return when (source) {
            is LoadedSource.Document -> {
                Document(name, declaration, source.file, source.document)
            }
            is LoadedSource.Sql -> {
                Sql(name, declaration, source.file, source.schema)
            }
        }
    }

    fun document(reference: String): DocumentRef {
        val ref = ExternalRef.of(reference)
        val element =
            sources.element(reference)
                ?: unresolved("'$reference' does not resolve")
        return DocumentRef(reference, ref.source, ref.location, element)
    }

    fun table(reference: String): TableRef {
        val ref = ExternalRef.of(reference)
        val table =
            sources.table(reference)
                ?: unresolved("'$reference' does not resolve")
        val column =
            ref.column?.let {
                table.columns[it]
                    ?: unresolved("'$reference' does not resolve")
            }

        return TableRef(reference, ref.source, table, column)
    }

    fun typeRef(text: String): TypeRef =
        typeRef(
            TypeExpression.parse(text)
                ?: unresolved("'$text' is not a type expression"),
        )

    fun typeRef(expression: TypeExpression): TypeRef =
        when (expression) {
            is TypeExpression.Scalar -> {
                TypeRef.Scalar(expression.name, expression.precision, expression.scale)
            }
            is TypeExpression.Named -> {
                named(expression.name)
            }
            is TypeExpression.ListOf -> {
                TypeRef.ListOf(typeRef(expression.element), expression.nullableElements)
            }
            is TypeExpression.SetOf -> {
                TypeRef.SetOf(typeRef(expression.element), expression.nullableElements)
            }
            is TypeExpression.MapOf -> {
                TypeRef.MapOf(typeRef(expression.key), typeRef(expression.value), expression.nullableValues)
            }
        }

    fun named(name: String): TypeRef.Named {
        val type =
            contract.types[name]
                ?: unresolved("no type '$name'")
        return TypeRef.Named(name, type.typeKind)
    }

    /** A type or shape name; names are unique over both (K1.3). */
    fun declaration(name: String): DeclarationRef =
        when (name) {
            in contract.types -> DeclarationRef.Type(named(name))
            in contract.shapes -> DeclarationRef.ShapeOf(name)
            else -> unresolved("no type or shape '$name'")
        }

    fun unresolved(message: String): Nothing =
        error("$file: $message, although rialto-core validated the contract: a gap in its checks")
}
