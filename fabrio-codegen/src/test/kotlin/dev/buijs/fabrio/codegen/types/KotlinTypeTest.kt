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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory

/** Tests how a Kotlin type is written in the generated code, and whether its elements may be null. */
class KotlinTypeTest {
    @TestFactory
    fun `a Kotlin type is written as Kotlin declares it, with the nullability of its elements`(): List<DynamicTest> =
        listOf(
            KotlinType.ListOf(TEXT, nullableItems = true) to "kotlin.collections.List<kotlin.String?>",
            KotlinType.SetOf(TEXT) to "kotlin.collections.Set<kotlin.String>",
            KotlinType.MapOf(TEXT, TEXT, nullableValues = true) to
                "kotlin.collections.Map<kotlin.String, kotlin.String?>",
            KotlinType.Model("Item", "com.example.ItemV1") to "com.example.ItemV1",
        ).map { (type, source) ->
            dynamicTest(source) {
                assertThat(type.source).isEqualTo(source)
            }
        }

    @TestFactory
    fun `the elements of a list or set, and the values of a map, may be null, and nothing else holds any`(): List<DynamicTest> =
        listOf(
            KotlinType.ListOf(TEXT, nullableItems = true) to true,
            KotlinType.SetOf(TEXT, nullableItems = true) to true,
            KotlinType.MapOf(TEXT, TEXT, nullableValues = true) to true,
            TEXT to false,
        ).map { (type, nullable) ->
            dynamicTest("${type.source}: $nullable") {
                assertThat(type.elementNullable).isEqualTo(nullable)
            }
        }

    private companion object {
        val TEXT = KotlinType.Simple("kotlin.String")
    }
}
