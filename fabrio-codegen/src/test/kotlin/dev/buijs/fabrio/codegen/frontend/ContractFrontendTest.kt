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
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.reference.Reference
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.model.api.SourceKind
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.catchThrowableOfType
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.io.path.writeText

/**
 * Tests that only a valid contract becomes an IR, and that a rejected contract says why.
 *
 * The class also tests the IR as a whole. That is what it takes from the contract as it is, where each element was
 * written, and its lookups by name.
 */
class ContractFrontendTest : FrontendFixture() {
    @Test
    fun `a contract that cannot be read is rejected with its diagnostics`() {
        // given
        val missing = directory.resolve("missing.rialto.yaml")

        // when
        val error = catchThrowableOfType(ContractLoadException::class.java) { ContractFrontend.load(missing) }

        // then
        assertThat(error.message).startsWith("Contract $missing is not valid:\n")
        assertThat(error.diagnostics).isNotEmpty().allMatch { it.severity == Severity.ERROR }
        assertThat(error.message).contains(error.diagnostics.first().id)
    }

    @Test
    fun `a contract of another format version is rejected`() {
        // given
        val contract = directory.resolve("old.rialto.yaml")
        contract.writeText("rialto: 0.9.0\ninfo: {name: old, version: 1.0.0}\n")

        // expect
        assertThatThrownBy { ContractFrontend.load(contract) }
            .isInstanceOf(ContractLoadException::class.java)
            .hasMessageContaining("'0.9.0' is not supported")
    }

    @Test
    fun `a contract whose source is missing is rejected`() {
        // given
        val contract = directory.resolve("source.rialto.yaml")
        contract.writeText(
            "rialto: 1.0.0\ninfo: {name: source, version: 1.0.0}\n" +
                "sources:\n  api: {kind: openapi, path: missing.json, version: 1.0.0, status: current}\n",
        )

        // expect
        assertThatThrownBy { ContractFrontend.load(contract) }
            .isInstanceOf(ContractLoadException::class.java)
            .hasMessageContaining("missing.json")
    }

    @Test
    fun `a valid contract becomes the IR of its file`() {
        // given
        val file = Reference.root.resolve("inputs/contracts/valid/minimal.yaml")

        // when
        val ir = ContractFrontend.load(file)

        // then
        assertThat(ir.file).isEqualTo(file)
        assertThat(ir.document.file).isEqualTo(file)
        assertThat(ir.info.name).isEqualTo(ir.contract.info.name)
    }

    @Test
    fun `a contract over several files is read as one, and each element is located in its own file`() {
        // given
        val case = Reference.cases.single { it.name == "contract-fragments" }
        val fragment = case.contract.resolveSibling("parts/thing.rialto.yaml")

        // when
        val ir = ContractFrontend.load(case.contract)

        // then
        assertThat(ir.types).isNotEmpty()
        assertThat(ir.types.keys).containsExactlyElementsOf(ir.contract.types.keys)

        val thing = ir.locate("/types/Thing")
        assertThat(thing.file).isEqualTo(fragment)
        assertThat(thing.line).isEqualTo(3)
        assertThat(thing.pointer).isEqualTo("/types/Thing")

        val whole = ir.locate("")
        assertThat(whole.file).isEqualTo(case.contract)
    }

    @Test
    fun `the IR gives the sources, the info, the errors and the extensions of the contract`() {
        // given
        val yaml =
            """
            x-fabrio-note: kept
            errors:
              format: problem-details
              validationStatus: 400
              identify: member
              wire:
                fieldErrors: /errors
                field: {location: /pointer, code: /code, detail: /detail}
                locationFormat: pointer
            """

        // when
        val ir = build(yaml)

        // then
        assertThat(ir.info.name).isEqualTo("test")
        assertThat(ir.file).isEqualTo(directory.resolve("test.rialto.yaml"))
        assertThat(ir.errors?.format).isEqualTo("problem-details")
        assertThat(ir.extensions).containsEntry("x-fabrio-note", "kept")
        assertThat(ir.auth).isNull()
        assertThat(ir.presentation.navigation).isNull()

        val api = ir.source("api") as SourceIr.Document
        assertThat(api.kind).isEqualTo(SourceKind.OPENAPI)
        assertThat(api.name).isEqualTo("api")
        assertThat(api.file.fileName.toString()).isEqualTo("api.json")
        assertThat(api.document.at("/paths")).isNotNull()

        val db = ir.source("db") as SourceIr.Sql
        assertThat(db.kind).isEqualTo(SourceKind.SQL)
        assertThat(db.declaration.path).isEqualTo("db.sql")
        assertThat(db.tables.keys).containsExactly("item", "tag", "item_tag")

        val events = ir.source("events")
        assertThat(events.kind).isEqualTo(SourceKind.ASYNCAPI)
    }

    @TestFactory
    fun `a lookup of a name the contract does not have fails with the name`(): List<DynamicTest> =
        listOf<Pair<String, (ContractIr) -> Any?>>(
            "No source 'missing' in test" to { it.source("missing") },
            "No type 'Missing' in test" to { it.type("Missing") },
            "No shape 'Missing' in test" to { it.shape("Missing") },
            "No operation 'missing' in test" to { it.operation("missing") },
            "No storage 'Missing' in test" to { it.storage("Missing") },
            "No event 'Missing' in test" to { it.event("Missing") },
            "No stream 'missing' in test" to { it.stream("missing") },
            "No subscription 'missing' in test" to { it.subscription("missing") },
            "No view 'Missing' in test" to { it.view("Missing") },
        ).map { (message, lookup) ->
            dynamicTest(message) {
                val ir = build("")
                assertThatThrownBy { lookup(ir) }.hasMessage(message)
            }
        }
}
