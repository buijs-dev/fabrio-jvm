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
import dev.buijs.rialto.core.contract.api.ContractFiles
import dev.buijs.rialto.core.contract.api.ValidContract
import dev.buijs.rialto.core.diagnostics.api.Outcome
import dev.buijs.rialto.core.model.api.Contract
import dev.buijs.rialto.core.sources.api.RemoteMode
import dev.buijs.rialto.core.sources.api.Sources
import org.junit.jupiter.api.io.TempDir
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * Runs the frontend on small contracts that are written for the test.
 *
 * The contracts are read into the model without validation. A test can therefore show what the frontend does when the
 * checks of rialto-core have a gap.
 *
 * Tests of rialto-core itself show that its validation rejects every reference that does not resolve.
 */
abstract class FrontendFixture {
    @TempDir
    lateinit var directory: Path

    /**
     * Writes the contract of [yaml] and returns its file.
     *
     * The sources of every test stand next to the contract, except for [missing].
     */
    private fun write(
        yaml: String,
        missing: String?,
    ): Path {
        mapOf("api.json" to OPENAPI, "v1.json" to OPENAPI, "events.json" to ASYNCAPI, "db.sql" to SQL)
            .filterKeys { it != missing }
            .forEach { (name, text) -> directory.resolve(name).writeText(text) }

        val file = directory.resolve("test.rialto.yaml")
        file.writeText(HEADER + "\n" + yaml.trimIndent() + "\n")
        return file
    }

    /**
     * Returns the IR of [yaml], which is read into the model without validation.
     *
     * The source file [missing] is left out when there is one.
     */
    internal fun build(
        yaml: String,
        missing: String? = null,
    ): ContractIr {
        val file = write(yaml, missing)

        val document =
            when (val read = ContractFiles.read(file)) {
                is Outcome.Nok -> {
                    error(read.diagnostics.toString())
                }
                is Outcome.Ok -> {
                    read.value
                }
            }

        val contract = MAPPER.treeToValue(document.root, Contract::class.java)
        val sources = Sources.load(contract, document, RemoteMode.OFFLINE)
        return ContractFrontend.build(ValidContract(contract, document, sources))
    }

    companion object {
        /**
         * Maps a document to the model without checking it, with the same settings as rialto-core.
         *
         * It has the Kotlin module and leaves out extensions. The tests use contracts that validation would reject, to
         * show what the frontend does with them.
         */
        private val MAPPER =
            JsonMapper
                .builder()
                .findAndAddModules()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build()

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
