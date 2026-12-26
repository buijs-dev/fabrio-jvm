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

import dev.buijs.fabrio.codegen.frontend.ContractFrontend
import dev.buijs.fabrio.codegen.frontend.ContractLoadException
import dev.buijs.fabrio.codegen.reference.Reference
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowableOfType
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** Tests the IR of the reference contracts, with every section and the references of the shipment example resolved. */
class ContractIrTest {
    private val shipment: ContractIr by lazy {
        ContractFrontend.load(Reference.cases.single { it.name == "example-shipment" }.contract)
    }

    @TestFactory
    fun `every reference contract builds an IR with every section`(): List<DynamicTest> =
        Reference.cases.map { case ->
            DynamicTest.dynamicTest(case.name) {
                // when
                val ir = ContractFrontend.load(case.contract)

                // then
                val contract = ir.contract
                assertThat(ir.sources.keys).containsExactlyElementsOf(contract.sources.keys)
                assertThat(ir.types.keys).containsExactlyElementsOf(contract.types.keys)
                assertThat(ir.shapes.keys).containsExactlyElementsOf(contract.shapes.keys)
                assertThat(ir.operations.keys).containsExactlyElementsOf(contract.operations.keys)
                assertThat(ir.mappings).hasSameSizeAs(contract.mappings)
                assertThat(ir.storage.keys).containsExactlyElementsOf(contract.storage.keys)
                assertThat(ir.events.keys).containsExactlyElementsOf(contract.events.keys)
                assertThat(ir.streams.keys).containsExactlyElementsOf(contract.streams.keys)
                assertThat(ir.subscriptions.keys).containsExactlyElementsOf(contract.subscriptions.keys)
                assertThat(ir.presentation.views.keys).containsExactlyElementsOf(contract.views.keys)
                assertThat(ir.auth?.declaration).isEqualTo(contract.auth)
            }
        }

    @Test
    fun `an operation is bound to the OpenAPI operation of each API source`() {
        // when
        val operation = shipment.operation("getShipment")

        // then
        val bindings = operation.rest.map { Triple(it.source, it.method, it.path) }
        val operationIds = operation.rest.map { it.reference.element["operationId"].asString() }
        assertThat(bindings).containsExactly(
            Triple("apiV1", "get", "/shipments/{shipmentId}"),
            Triple("api", "get", "/shipments/{shipmentId}"),
        )
        assertThat(operationIds).allMatch { it.isNotEmpty() }
        assertThat(operation.output).isEqualTo(DeclarationRef.Type(TypeRef.Named("Shipment", TypeKind.ENTITY)))
        assertThat(operation.outputList).isFalse()
    }

    @Test
    fun `types resolve their properties and variants`() {
        // when
        val recipient = shipment.type("Recipient") as TypeIr.Union
        val entity = shipment.type("Shipment") as TypeIr.Entity

        // then
        val types = entity.properties.values.map { it.type }
        val named = types.flatMap { it.named() }.map { it.name }
        val entities =
            shipment.types.values
                .filterIsInstance<TypeIr.Entity>()
                .map { it.name }
        assertThat(recipient.variants).containsExactly(
            entry("person", TypeRef.Named("PersonRecipient", TypeKind.VALUE)),
            entry("company", TypeRef.Named("CompanyRecipient", TypeKind.VALUE)),
        )
        assertThat(entity.identity.map { it.name }).containsExactly("id")
        assertThat(named).contains("Recipient")
        assertThat(entities).contains("Shipment", "Carrier")
    }

    @Test
    fun `storage, events, mappings and auth resolve into their sources`() {
        // when
        val rateSheet = shipment.storage("RateSheet")
        val approved = shipment.event("ShipmentApproved")
        val address = shipment.mappings.first()
        val warehouseKey = shipment.auth?.apiKeySchemes?.getValue("warehouseKey")

        // then
        val zones = rateSheet.tables.getValue("db#rate_sheet_zone").table
        assertThat(rateSheet.table.table.name).isEqualTo("rate_sheet")
        assertThat(rateSheet.tables.keys).containsExactly("db#rate_sheet_zone")
        assertThat(zones.columns).containsKeys("sheet_id", "zone_id")

        assertThat(approved.channel.source).isEqualTo("events")
        assertThat(approved.channel.pointer).isEqualTo("/channels/shipmentEvents")
        assertThat(approved.data.name).isEqualTo("ShipmentApproved")

        val addressSource = (address.source as MappingSide.Element).reference
        val addressType = DeclarationRef.Type(TypeRef.Named("Address", TypeKind.VALUE))
        assertThat(addressSource.element.path("type").asString()).isEqualTo("object")
        assertThat(address.target).isEqualTo(MappingSide.Contract(addressType))

        assertThat(warehouseKey?.element?.path("type")?.asString()).isEqualTo("apiKey")
        assertThat(shipment.source("db")).isInstanceOf(SourceIr.Sql::class.java)
    }

    @Test
    fun `an invalid contract is not read into an IR`(
        @TempDir
        directory: Path,
    ) {
        // given
        val contract = directory.resolve("broken.rialto.yaml")
        contract.writeText(
            "rialto: 1.0.0\ninfo: {name: broken, version: 1.0.0}\n" +
                "types:\n  A: {kind: value, properties: {b: {type: Missing}}}\n",
        )

        // when
        val error = catchThrowableOfType(ContractLoadException::class.java) { ContractFrontend.load(contract) }

        // then
        assertThat(error.diagnostics).isNotEmpty()
    }
}
