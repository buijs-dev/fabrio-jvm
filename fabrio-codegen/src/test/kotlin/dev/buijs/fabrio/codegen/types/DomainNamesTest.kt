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
package dev.buijs.fabrio.codegen.types

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.frontend.ContractFrontend
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.rialto.core.index.api.TypeIndex
import dev.buijs.rialto.core.index.api.TypeIndex.EnumForm
import dev.buijs.rialto.core.index.api.TypeIndex.IndexedClass
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** Tests the names of the domain classes in a code-first and in a contract-first build. */
class DomainNamesTest {
    @TempDir
    lateinit var directory: Path

    private val index =
        TypeIndex(
            types =
                mapOf(
                    "Order" to IndexedClass("q.Order"),
                    "Size" to IndexedClass("q.Size", EnumForm.CONSTANTS, mapOf("small" to "small")),
                    "Priority" to IndexedClass("q.Priority", EnumForm.OBJECTS, mapOf("same-day" to "SameDay")),
                    "Speed" to IndexedClass("q.Speed", EnumForm.RECORDS, mapOf("fast" to "Fast")),
                ),
            shapes = mapOf("NewOrder" to IndexedClass("q.shapes.NewOrder")),
        )

    @Test
    fun `an exported domain names the class of each type and shape in its index, and no other`() {
        // when
        val names = DomainNames.Exported("q.generated", index)

        // then
        assertThat(names.generatedPackage).isEqualTo("q.generated")
        assertThat(names.className("Order")).isEqualTo("q.Order")
        assertThat(names.className("NewOrder")).isEqualTo("q.shapes.NewOrder")
        assertThat(names.className("Missing")).isNull()
    }

    @Test
    fun `an exported domain names a member by its constant, object or record, and no member it lacks`() {
        // given
        val ir = ir()
        val speed = ir.enum("Speed")
        val missing = ir.enum("Missing")

        // when
        val names = DomainNames.Exported("q.generated", index)

        // then
        assertThat(names.member(ir.enum("Size"), "small")).isEqualTo("small")
        assertThat(names.member(ir.enum("Priority"), "same-day")).isEqualTo("SameDay")
        assertThat(names.member(speed, "fast")).isEqualTo("Fast()")
        assertThat(names.member(speed, "slow")).isNull()
        assertThat(names.member(missing, "fast")).isNull()
        assertThat(names.isSealed(missing)).isFalse()
        assertThat(names.holder(missing)).isNull()
    }

    @Test
    fun `a generated domain names each class in its package, each member in PascalCase, and seals an extensible enum`() {
        // given
        val ir = ir()
        val priority = ir.enum("Priority")
        val speed = ir.enum("Speed")

        // when
        val names = DomainNames.of(FabrioOptions(domainPackage = "q.domain")) ?: error("no names")

        // then
        assertThat(names.className("Order")).isEqualTo("q.domain.Order")
        assertThat(names.member(priority, "same-day")).isEqualTo("SameDay")
        assertThat(names.isSealed(priority)).isFalse()
        assertThat(names.holder(priority)).isNull()
        assertThat(names.isSealed(speed)).isTrue()
        assertThat(names.holder(speed)).isEqualTo("Other")
    }

    @Test
    fun `the options choose no domain, a generated one, or an exported one`() {
        // given
        val file = directory.resolve("contract.jvm.json")
        file.writeText("""{"types" : {"Order" : {"class" : "q.Order"}}, "shapes" : {}}""")

        // when
        val none = DomainNames.of(FabrioOptions())
        val generated = DomainNames.of(FabrioOptions(domainPackage = "q.domain"))
        val exported = DomainNames.of(FabrioOptions(domainPackage = "q.domain", typeIndex = file))

        // then
        assertThat(none).isNull()
        assertThat(generated).isInstanceOf(DomainNames.Generated::class.java)
        assertThat(exported).isInstanceOf(DomainNames.Exported::class.java)
        assertThat(exported?.className("Order")).isEqualTo("q.Order")
        assertThat(exported?.generatedPackage).isEqualTo("q.domain")
    }

    private fun ContractIr.enum(name: String): TypeIr.Enum = types.getValue(name) as TypeIr.Enum

    /**
     * Returns the IR of a contract with closed enums and the extensible enum `Speed`.
     *
     * The type index does not have the enum `Missing`.
     */
    private fun ir(): ContractIr {
        val contract = directory.resolve("enums.rialto.yaml")
        contract.writeText(
            """
            rialto: "1.0.0"
            info: {name: enums, version: 1.0.0}
            types:
              Size: {kind: enum, members: [small]}
              Priority: {kind: enum, members: [same-day]}
              Speed: {kind: enum, members: [fast], extensible: true}
              Missing: {kind: enum, members: [fast]}
            """.trimIndent(),
        )
        return ContractFrontend.build(validContract(contract))
    }
}
