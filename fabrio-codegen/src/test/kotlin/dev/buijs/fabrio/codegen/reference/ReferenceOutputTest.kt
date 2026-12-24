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

import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.rialto.core.diagnostics.api.Severity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.TestInstance
import java.io.File

/**
 * Tests that the pipeline generates the files of the reference byte for byte, for each reference case.
 *
 * **Generated cases.** A file that the reference does not have fails the test. A reference file that the pipeline does
 * not generate yet only counts as missing coverage. The coverage of a case may not become lower than
 * `coverage.properties`, which each slice raises.
 *
 * **Rejected cases.** Once `coverage.properties` marks a case as `rejected`, the pipeline must reject it with the
 * errors of the reference. Until then the pipeline may generate the case, because the checks for those errors do not
 * exist yet. Its files are not compared, because the reference has none.
 *
 * The pipeline may never reject a case that the reference generates.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReferenceOutputTest {
    private val covered = sortedMapOf<String, Int>()
    private val rejected = sortedSetOf<String>()

    @Test
    fun `every case has a ratchet and every ratchet a case`() {
        // given
        val cases = Reference.cases.map { it.name }

        // expect
        assertThat(Reference.coverage.keys).containsExactlyInAnyOrderElementsOf(cases)
    }

    @TestFactory
    fun `the pipeline produces the reference output byte for byte`(): List<DynamicTest> =
        Reference.cases.map { case ->
            DynamicTest.dynamicTest(case.name) {
                // when
                val result = FabrioPipeline(case.options).run(validContract(case.contract))
                val comparison = Reference.compare(case, result.files)

                // then
                if (case.name in Reference.rejecting) {
                    assertThat(result.rejected).`as`("${case.name}: no longer rejected (coverage.properties)").isTrue()
                }

                if (result.rejected) {
                    val errors = result.diagnostics.filter { it.severity == Severity.ERROR }
                    val messages = errors.map { "${it.id} ${it.message}" }
                    assertThat(case.rejected).`as`("${case.name}: rejected, but the reference generates it").isTrue()
                    assertThat(messages).`as`("${case.name}: the errors of the reference").isEqualTo(case.rejection)
                    rejected += case.name
                }

                // A case the reference rejects has no files to compare with until the pipeline rejects it too.
                if (case.rejected) {
                    covered[case.name] = 0
                    return@dynamicTest
                }

                assertThat(comparison.unexpected).`as`("${case.name}: files the reference does not have").isEmpty()
                assertThat(comparison.different).`as`("${case.name}: files that differ from the reference").isEmpty()

                val produced = comparison.matching.size
                val ratchet = Reference.coverage.getValue(case.name)
                val description = "${case.name}: reference files produced (coverage.properties)"
                covered[case.name] = produced
                assertThat(produced).`as`(description).isGreaterThanOrEqualTo(ratchet)
            }
        }

    /** Writes the coverage to `build/reports/reference/coverage.txt` and prints it. */
    @AfterAll
    fun `report the coverage`() {
        val produced = covered.values.sum()
        val total = Reference.cases.sumOf { it.expected.size }
        val rejections = Reference.cases.count { it.rejected }

        val report =
            buildString {
                appendLine("Reference coverage: $produced of $total reference files produced byte for byte")
                appendLine("Rejections: ${rejected.size} of $rejections rejected cases rejected with their errors")
                Reference.cases.forEach { case ->
                    val count = covered[case.name]?.toString() ?: "?"
                    val outcome = if (case.name in rejected) "rejected" else "$count of ${case.expected.size}"
                    appendLine("  ${case.name}: $outcome (reference: ${case.outcome})")
                }
            }

        println(report)
        System.getProperty("fabrio.referenceReport")?.let { path ->
            File(path).apply {
                parentFile.mkdirs()
                writeText(report)
            }
        }
    }
}
