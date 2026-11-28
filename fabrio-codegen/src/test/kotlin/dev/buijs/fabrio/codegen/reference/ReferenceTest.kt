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

package dev.buijs.fabrio.codegen.reference

import dev.buijs.fabrio.codegen.pipeline.GeneratedFile
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes

/**
 * The reference itself: complete, consistent with its outcomes, and made of files that a
 * [GeneratedFile] can reproduce byte for byte. Without this, the safety net could pass on a
 * reference that went missing or that no pipeline can ever match.
 */
class ReferenceTest {
    @Test
    fun `the reference has its 35 cases and 822 files`() {
        // given
        val examples = Reference.cases.filter { it.name.startsWith("example-") }

        // expect
        assertThat(Reference.cases).hasSize(35)
        assertThat(Reference.cases.map { it.name }).doesNotHaveDuplicates()
        assertThat(Reference.cases.sumOf { it.expected.size }).isEqualTo(822)
        assertThat(examples.associate { it.name to it.expected.size }).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "example-shipment" to 380,
                "example-shipment-rabbitmq" to 380,
                "example-shipment-identify-type" to 2,
            ),
        )
    }

    @Test
    fun `every case has its contract and an outcome that matches its files`() {
        // expect
        Reference.cases.forEach { case ->
            assertThat(case.contract).`as`(case.name).isRegularFile()

            if (case.rejected) {
                assertThat(case.expected).`as`(case.name).isEmpty()
                assertThat(case.rejection).`as`(case.name).isNotEmpty().allMatch { it.startsWith("RIALTO-G") }
            } else {
                assertThat(case.rejection).`as`(case.name).isEmpty()
                assertThat(case.outcome).`as`(case.name).isEqualTo("generated ${case.expected.size} files")
            }
        }
    }

    @Test
    fun `every reference file is UTF-8 text at a path a generated file can have`() {
        // given
        val files = Reference.cases.flatMap { it.expected.entries }
        val decoder =
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)

        // expect
        assertThat(files).isNotEmpty()
        files.forEach { (path, file) ->
            assertThat(file.isRegularFile()).isTrue()
            val bytes = file.readBytes()
            val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()

            assertThat(GeneratedFile(path, text).bytes).`as`(path).isEqualTo(bytes)
        }
    }

    @Test
    fun `no files compare as nothing matching, different or unexpected`() {
        // given
        val case = Reference.cases.first { it.expected.isNotEmpty() }

        // when
        val comparison = Reference.compare(case, emptyList())

        // then
        assertThat(comparison.matching).isEmpty()
        assertThat(comparison.different).isEmpty()
        assertThat(comparison.unexpected).isEmpty()
    }

    @Test
    fun `the ratchet of a case lies between zero and its number of files`() {
        // expect
        assertThat(Reference.coverage.values).allMatch { it >= 0 }
        Reference.cases.forEach { case ->
            val ratchet = Reference.coverage.getValue(case.name)
            assertThat(ratchet).`as`(case.name).isLessThanOrEqualTo(case.expected.size)
        }
    }

    @Test
    fun `every case has the options of its generation`() {
        // given
        val shipment = Reference.cases.single { it.name == "example-shipment" }
        val minimal = Reference.cases.single { it.name == "contract-minimal" }

        // expect
        assertThat(shipment.options.api).isNull()
        assertThat(shipment.options.api("apiV1").basePath).isEqualTo("/v1")
        assertThat(shipment.options.api("api").modelNameSuffix).isEqualTo("V2")
        assertThat(shipment.options.sources).allMatch { it.startsWith(Reference.root) && it.isDirectory() }
        assertThat(minimal.options.api("api").apiPackage).isEqualTo("com.example.api")
        assertThat(minimal.options.sources).isEmpty()
    }

    @Test
    fun `only a rejected case of the reference can be marked rejected`() {
        // given
        val rejectedCases = Reference.cases.filter { it.rejected }.map { it.name }

        // expect
        assertThat(rejectedCases).containsAll(Reference.rejecting)
    }
}
