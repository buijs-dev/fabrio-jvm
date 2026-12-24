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

package dev.buijs.fabrio.codegen.pipeline

import dev.buijs.fabrio.codegen.api.GenerationDiagnostic
import dev.buijs.fabrio.codegen.api.hasErrors
import dev.buijs.rialto.core.diagnostics.api.Location
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.document.api.LocatedDocument
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.nio.file.Path

/** Tests how the passes write the contributions of one run, and how the emitters read them. */
class ContributionsTest {
    private val names = ContributionKey.of<List<String>>("test.names")
    private val count = ContributionKey.of<Int>("test.count")

    private val file = Path.of("test.rialto.yaml")
    private val store = ContributionStore(LocatedDocument.parse(file, "types:\n  A: {kind: value}\n"))

    @Test
    fun `a key is named and typed`() {
        // expect
        assertThat(names.name).isEqualTo("test.names")
        assertThat(names.type).isEqualTo(List::class)
        assertThat(names.toString()).isEqualTo("test.names")
    }

    @Test
    fun `keys are compared by identity, and two keys with one name fail`() {
        // given
        val other = ContributionKey.of<List<String>>("test.names")

        // when
        store.writer("test.a").put(names, listOf("a"))

        // then
        assertThat(store[other]).isNull()
        assertThatThrownBy { store.writer("test.b").put(other, listOf("b")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Two contribution keys are named 'test.names'")
        assertThat(store[names]).containsExactly("a")
    }

    @Test
    fun `an unwritten key has no value, and requiring it fails`() {
        // expect
        assertThat(store[names]).isNull()
        assertThatThrownBy { store.getValue(names) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("No pass contributed 'test.names'")
    }

    @Test
    fun `a pass reads what it and earlier passes wrote, through its writer`() {
        // given
        store.writer("test.a").put(count, 1)
        val writer = store.writer("test.b")

        // when
        writer.put(names, listOf("b"))

        // then
        assertThat(writer[count]).isEqualTo(1)
        assertThat(writer.getValue(names)).containsExactly("b")
    }

    @Test
    fun `several passes add to one key with update`() {
        // when
        store.writer("test.a").update(count, { 0 }) { it + 1 }
        store.writer("test.b").update(count, { 0 }) { it + 1 }

        // then
        assertThat(store[count]).isEqualTo(2)
    }

    @Test
    fun `a pass writes a key once`() {
        // given
        val writer = store.writer("test.a")
        writer.put(count, 1)

        // expect
        assertThatThrownBy { writer.put(count, 2) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Pass 'test.a' writes 'test.count', which pass 'test.a' already wrote")
        assertThat(store[count]).isEqualTo(1)
    }

    @Test
    fun `a key that one pass updated cannot be put by another`() {
        // given
        store.writer("test.a").update(count, { 1 }) { it }

        // expect
        assertThatThrownBy { store.writer("test.b").put(count, 2) }
            .hasMessage("Pass 'test.b' writes 'test.count', which pass 'test.a' already wrote")
    }

    @Test
    fun `update changes a value that another pass put, which no pass can put again`() {
        // given
        store.writer("test.a").put(names, listOf("a"))

        // when
        store.writer("test.b").update(names, { error("not called: the key has a value") }) { it + "b" }

        // then
        assertThat(store[names]).containsExactly("a", "b")
        assertThatThrownBy { store.writer("test.c").put(names, emptyList()) }
            .hasMessage("Pass 'test.c' writes 'test.names', which pass 'test.a' already wrote")
    }

    @Test
    fun `update writes the initial value through the change`() {
        // when
        store.writer("test.a").update(names, { listOf("initial") }) { it + "changed" }

        // then
        assertThat(store[names]).containsExactly("initial", "changed")
    }

    @Test
    fun `a value of another type than its key is rejected`() {
        // given
        @Suppress("UNCHECKED_CAST")
        val untyped = count as ContributionKey<Any>

        // expect
        assertThatThrownBy { store.writer("test.a").put(untyped, "one") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("'test.count' takes Int, not String")
        assertThatThrownBy { store.writer("test.a").update(untyped, { 0 }) { "one" } }
            .hasMessage("'test.count' takes Int, not String")
        assertThat(store[count]).isNull()
    }

    @Test
    fun `a check reports through a reporter of its own`() {
        // when
        store.reporter("test.check").report(Severity.ERROR, "TEST-1", "an error", "/types/A")

        // then
        val error = store.diagnostics.single()
        assertThat(error.reporter).isEqualTo("test.check")
        assertThat(error.location).isEqualTo(Location(file, 2, 3, "/types/A"))
    }

    @Test
    fun `a finding without a pointer has no location`() {
        // when
        store.reporter("test.check").report(Severity.ERROR, "TEST-1", "an error", pointer = null)

        // then
        val error = store.diagnostics.single()
        assertThat(error.location).isNull()
        assertThat(error.toString()).isEqualTo("TEST-1 an error")
    }

    @Test
    fun `a pass reports findings in order, located in the contract, and only an error rejects`() {
        // when
        store.writer("test.a").report(Severity.WARNING, "TEST-1", "a warning", "/types/A")
        val afterWarning = store.diagnostics.hasErrors()
        store.writer("test.b").report(Severity.ERROR, "TEST-2", "an error", "")

        // then
        val (warning, error) = store.diagnostics
        assertThat(afterWarning).isFalse()
        assertThat(store.diagnostics.hasErrors()).isTrue()
        assertThat(warning).isEqualTo(
            GenerationDiagnostic(Severity.WARNING, "TEST-1", "a warning", Location(file, 2, 3, "/types/A"), "test.a"),
        )
        assertThat(error.location).isEqualTo(Location(file, 1, 1, ""))
        assertThat(error.reporter).isEqualTo("test.b")
        assertThat(error.toString()).isEqualTo("TEST-2 an error (test.rialto.yaml:1:1)")
    }
}
