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

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Tests which paths a generated file can have, and how its text is written. */
class GeneratedFileTest {
    @Test
    fun `a generated file keeps a valid relative path and writes its text as UTF-8`() {
        // when
        val file = GeneratedFile("a/.b/c-d.kt", "é€\n")

        // then
        assertThat(file.path).isEqualTo("a/.b/c-d.kt")
        assertThat(file.toString()).isEqualTo("a/.b/c-d.kt")
        assertThat(file.bytes).isEqualTo("é€\n".toByteArray(Charsets.UTF_8))
    }

    @Test
    fun `a colon that names no drive is part of a valid path`() {
        // expect
        assertThat(GeneratedFile("a/b:c.kt", "").path).isEqualTo("a/b:c.kt")
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "/abs.kt", "a\\b.kt", "C:/outside.kt", "c:outside.kt", "a\u0000.kt"])
    fun `a generated file has a path that is relative on every platform`(path: String) {
        // expect
        assertThatThrownBy { GeneratedFile(path, "") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Not a relative path with '/': '$path'")
    }

    @ParameterizedTest
    @ValueSource(strings = ["a/../b.kt", "a//b.kt", "a/./b.kt", "a/", "..", "."])
    fun `a generated file has a normalized path`(path: String) {
        // expect
        assertThatThrownBy { GeneratedFile(path, "") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Not a normalized path: '$path'")
    }
}
