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

import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.rialto.core.diagnostics.Outcome
import dev.buijs.rialto.core.document.ContractMapper
import dev.buijs.rialto.core.files.ContractFiles
import dev.buijs.rialto.core.model.Contract
import dev.buijs.rialto.core.sources.RemoteMode
import dev.buijs.rialto.core.sources.Sources
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * The frontend on small contracts written for the test. They are read into the model without
 * validation, so the frontend can be shown what a gap in the checks of rialto-core would hand it.
 * That validation rejects every reference that does not resolve is tested in rialto-core itself.
 */
abstract class FrontendFixture {
    @TempDir
    lateinit var directory: Path

    /** The contract of [yaml], with the sources of every test, written next to them. */
    private fun write(yaml: String): Path {
        directory.resolve("api.json").writeText(OPENAPI)
        directory.resolve("v1.json").writeText(OPENAPI)
        directory.resolve("events.json").writeText(ASYNCAPI)
        directory.resolve("db.sql").writeText(SQL)

        val file = directory.resolve("test.rialto.yaml")
        file.writeText(HEADER + "\n" + yaml.trimIndent() + "\n")
        return file
    }

    /** The IR of [yaml], read into the model without validation. */
    protected fun build(yaml: String): ContractIr {
        val file = write(yaml)

        val document =
            when (val read = ContractFiles.read(file)) {
                is Outcome.Nok -> {
                    error(read.diagnostics.toString())
                }
                is Outcome.Ok -> {
                    read.value
                }
            }

        val contract = ContractMapper.json.treeToValue(document.root, Contract::class.java)
        val sources = Sources.load(contract, document, RemoteMode.OFFLINE)
        return ContractFrontend.build(contract, document, sources)
    }

    companion object {
        private val HEADER =
            """
            rialto: 1.0.0
            info: {name: test, version: 1.0.0}
            sources:
              api: {kind: openapi, path: api.json}
              v1: {kind: openapi, path: v1.json}
              events: {kind: asyncapi, path: events.json}
              db: {kind: sql, path: db.sql}
            """.trimIndent() + "\n"

        private val OPENAPI =
            """
            {
              "openapi": "3.1.0",
              "info": {"title": "test", "version": "1.0.0"},
              "paths": {
                "/items": {"get": {"operationId": "listItems"}, "post": {"operationId": "createItem"}},
                "/items/{id}": {"get": {"operationId": "getItem"}},
                "/a~b": {"get": {"operationId": "odd"}}
              },
              "components": {
                "schemas": {"Item": {"type": "object"}},
                "securitySchemes": {"key": {"type": "apiKey"}, "oauth": {"type": "oauth2"}}
              }
            }
            """.trimIndent()

        private val ASYNCAPI =
            """{"asyncapi": "3.0.0", "info": {"title": "test", "version": "1.0.0"}, "channels": {"items": {"address": "items"}}}"""

        private val SQL =
            """
            CREATE TABLE item (id uuid PRIMARY KEY, name text, tag_id uuid);
            CREATE TABLE tag (id uuid PRIMARY KEY, label text);
            CREATE TABLE item_tag (item_id uuid, tag_id uuid);
            """.trimIndent()
    }
}
