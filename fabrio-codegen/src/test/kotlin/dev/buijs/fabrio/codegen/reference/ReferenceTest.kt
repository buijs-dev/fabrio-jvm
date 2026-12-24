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

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.GeneratedFile
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.readBytes

/**
 * Tests that the reference is complete and consistent with its outcomes.
 *
 * Each file must also be one that a [GeneratedFile] can match byte for byte. Without this test, the comparison could
 * pass on a reference that is gone, or fail on one that no pipeline can match.
 */
class ReferenceTest {
    @Test
    fun `the reference has its 35 cases and 827 files`() {
        // given
        val examples = Reference.cases.filter { it.name.startsWith("example-") }

        // expect
        assertThat(Reference.cases).hasSize(35)
        assertThat(Reference.cases.map { it.name }).doesNotHaveDuplicates()
        assertThat(Reference.cases.sumOf { it.expected.size }).isEqualTo(827)
        assertThat(examples.associate { it.name to it.expected.size }).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "example-shipment" to 377,
                "example-shipment-rabbitmq" to 377,
                "example-shipment-identify-type" to 2,
            ),
        )
    }

    @TestFactory
    fun `every case has its contract and an outcome that matches its files`(): List<DynamicTest> =
        Reference.cases.map { case ->
            dynamicTest(case.name) {
                assertThat(case.contract).isRegularFile()

                if (case.rejected) {
                    assertThat(case.expected).isEmpty()
                    assertThat(case.rejection).isNotEmpty().allMatch { it.startsWith("RIALTO-G") }
                } else {
                    assertThat(case.rejection).isEmpty()
                    assertThat(case.outcome).isEqualTo("generated ${case.expected.size} files")
                }
            }
        }

    @TestFactory
    fun `every reference file is UTF-8 text at a path a generated file can have`(): List<DynamicTest> =
        Reference.cases.map { case ->
            dynamicTest(case.name) {
                val different = case.expected.filterNot { (path, file) -> isGeneratedText(path, file) }
                assertThat(different).isEmpty()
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

    @TestFactory
    fun `the ratchet of a case lies between zero and its number of files`(): List<DynamicTest> =
        Reference.cases.map { case ->
            dynamicTest(case.name) {
                assertThat(Reference.coverage.getValue(case.name)).isBetween(0, case.expected.size)
            }
        }

    @Test
    fun `every case has the options of its generation`() {
        // given
        val shipment = Reference.cases.single { it.name == "example-shipment" }
        val minimal = Reference.cases.single { it.name == "contract-minimal" }

        // expect
        assertThat(shipment.options.api).isEqualTo(ApiSettings())
        assertThat(shipment.options.apiFor("apiV1").basePath).isEqualTo("/v1")
        assertThat(shipment.options.apiFor("api").modelNameSuffix).isEqualTo("V2")
        assertThat(shipment.options.sources).allMatch { it.startsWith(Reference.root) && it.isDirectory() }
        assertThat(minimal.options.apiFor("api").apiPackage).isEqualTo("com.example.api")
        assertThat(minimal.options.sources).isEmpty()
    }

    @Test
    fun `only a rejected case of the reference can be marked rejected`() {
        // given
        val rejectedCases = Reference.cases.filter { it.rejected }.map { it.name }

        // expect
        assertThat(rejectedCases).containsAll(Reference.rejecting)
    }

    /**
     * Returns whether a [GeneratedFile] at [path] with the text of [file] has the same bytes.
     *
     * @throws java.nio.charset.CharacterCodingException when [file] is not UTF-8
     */
    private fun isGeneratedText(
        path: String,
        file: Path,
    ): Boolean {
        val decoder =
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
        val bytes = file.readBytes()
        val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()
        return GeneratedFile(path, text).bytes.contentEquals(bytes)
    }
}
