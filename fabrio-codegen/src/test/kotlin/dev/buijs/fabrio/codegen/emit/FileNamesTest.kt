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

package dev.buijs.fabrio.codegen.emit

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Tests the names of classes and functions in the expressions of a file. */
class FileNamesTest {
    @Test
    fun `an alias is free in the file, and stays the same for one name`() {
        // given
        val names = FileNames(setOf("a", "a_b", "a_x_Tag")::contains)

        // when
        val expressions = listOf("a.b_Tag", "a_b.Tag", "a.x.Tag", "a.b_Tag", "other.Tag").map(names::expression)

        // then
        assertThat(expressions).containsExactly("a_b_Tag", "a_b_Tag2", "a_x_Tag2", "a_b_Tag", "other.Tag")
        assertThat(names.imports)
            .containsExactly("a.b_Tag as a_b_Tag", "a.x.Tag as a_x_Tag2", "a_b.Tag as a_b_Tag2")
    }
}
