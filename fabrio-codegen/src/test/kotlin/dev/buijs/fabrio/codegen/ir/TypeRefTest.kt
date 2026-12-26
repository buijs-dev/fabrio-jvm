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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Tests the type inside a collection, for the elements of a list or set and the values of a map. */
class TypeRefTest {
    @TestFactory
    fun `a list, set and map hold a content that may be null`(): List<DynamicTest> =
        listOf(
            TypeRef.ListOf(TEXT, nullableElements = true),
            TypeRef.SetOf(TEXT, nullableElements = true),
            TypeRef.MapOf(TypeRef.Scalar("uuid"), TEXT, nullableValues = true),
        ).map { collection ->
            dynamicTest(collection.javaClass.simpleName) {
                assertThat(collection.content).isEqualTo(TEXT)
                assertThat(collection.nullableContent).isTrue()
                assertThat(collection.innermost).isEqualTo(TEXT)
            }
        }

    @Test
    fun `a type that is no collection holds no content`() {
        // expect
        assertThat(TEXT.content).isNull()
        assertThat(TEXT.nullableContent).isFalse()
        assertThat(TEXT.innermost).isEqualTo(TEXT)
    }

    private companion object {
        val TEXT = TypeRef.Scalar("string")
    }
}
