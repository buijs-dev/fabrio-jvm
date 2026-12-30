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

package dev.buijs.fabrio.codegen.ir

import dev.buijs.rialto.core.document.api.LocatedDocument
import dev.buijs.rialto.core.model.api.Source
import dev.buijs.rialto.core.model.api.SourceKind
import dev.buijs.rialto.core.sources.api.SqlColumn
import dev.buijs.rialto.core.sources.api.SqlTable
import tools.jackson.databind.JsonNode
import java.nio.file.Path

/** A loaded source of the contract (K1.9), which is an OpenAPI or AsyncAPI document or an SQL schema. */
internal sealed class SourceIr {
    /** The name of the source in the section `sources`. */
    abstract val name: String

    /** The source as the contract declares it. */
    abstract val declaration: Source

    /** The file that the source was read from, or the directory of SQL migrations. */
    abstract val file: Path

    val kind: SourceKind
        get() = declaration.kind

    /** An OpenAPI or AsyncAPI document, whose elements have a JSON Pointer as their address. */
    data class Document(
        override val name: String,
        override val declaration: Source,
        override val file: Path,
        val document: LocatedDocument,
    ) : SourceIr()

    /**
     * An SQL schema after all its migrations (K1.9).
     *
     * Its elements have `table` or `table.column` as their address.
     */
    data class Sql(
        override val name: String,
        override val declaration: Source,
        override val file: Path,
        val tables: Map<String, SqlTable>,
    ) : SourceIr()
}

/** A resolved reference `<source>#<JSON Pointer>` into an OpenAPI or AsyncAPI source (K1.2). */
internal data class DocumentRef(
    /** The reference as it is written in the contract. */
    val text: String,
    val source: String,
    val pointer: String,
    /** The element at the pointer. */
    val element: JsonNode,
)

/** A resolved reference `<source>#<table>` or `<source>#<table>.<column>` into an SQL source (K1.2). */
internal data class TableRef(
    /** The reference as it is written in the contract. */
    val text: String,
    val source: String,
    val table: SqlTable,
    /** The column of a reference `<table>.<column>`, or `null` for a reference to a table. */
    val column: SqlColumn?,
)
