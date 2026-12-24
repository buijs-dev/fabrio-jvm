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

package dev.buijs.fabrio.codegen.domain

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.frontend.validContract
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** Tests that a contract with a part that Fabrio does not generate yet is rejected (`RIALTO-G007`). */
class DomainSupportCheckTest {
    @TempDir
    lateinit var directory: Path

    @TestFactory
    fun `a construct contract-first does not generate yet is rejected`(): List<DynamicTest> =
        listOf(
            property("{type: string, format: email}") to "`format` is not generated yet",
            property("{type: string, default: {value: x, phase: decode}}") to "`default` is not generated yet",
            property("{type: binary, maxSize: 10, mediaTypes: [image/png]}") to
                "`maxSize`, `mediaTypes` is not generated yet",
            property("{type: int32, nullable: true, minimumOf: other}", "other: {type: int32}") to
                "`minimumOf` is not generated yet",
            property("{type: int32, nullable: true, maximumOf: other}", "other: {type: int32}") to
                "`maximumOf` is not generated yet",
            property("{type: Mode, nullable: true, requiredWhen: {mode: [a]}}", "mode: {type: Mode}") to
                "`requiredWhen` is not generated yet",
            property("{type: Mode, nullable: true, absentWhen: {mode: [a]}}", "mode: {type: Mode}") to
                "`absentWhen` is not generated yet",
            property("{type: string, pattern: '\\p{L}'}") to
                "the pattern '\\p{L}' has no faithful Java translation (K2.6)",
            property("{type: \"list<decimal(5,2)>\"}") to "a collection or map of decimal(p,s) is not generated yet",
            property("{type: \"map<string, decimal(5,2)>\"}") to
                "a collection or map of decimal(p,s) is not generated yet",
            property("{type: Pair, relation: reference}") to
                "a reference to an entity whose identity is not one property is not generated yet",
        ).map { (yaml, message) ->
            DynamicTest.dynamicTest(message) {
                assertThat(errors(yaml)).containsExactly("RIALTO-G007 Thing.p: $message in contract-first")
            }
        }

    @Test
    fun `every reason to reject a property is reported at once`() {
        // given
        val yaml = property("{type: string, format: email, pattern: '\\p{L}'}")

        // expect
        assertThat(errors(yaml)).containsExactly(
            "RIALTO-G007 Thing.p: `format` is not generated yet in contract-first",
            "RIALTO-G007 Thing.p: the pattern '\\p{L}' has no faithful Java translation (K2.6) in contract-first",
        )
    }

    @TestFactory
    fun `an enum without distinct Kotlin names is rejected`(): List<DynamicTest> =
        listOf(
            "{kind: enum, members: [1st, 2nd]}" to "the members 1st, 2nd give no Kotlin name",
            "{kind: enum, members: [a-b, a_b]}" to "two members give the same Kotlin name",
            "{kind: enum, members: [other], extensible: true}" to
                "an extensible enum holds another value in `Other`, so no member is named so",
            "{kind: enum, members: [low, companion]}" to
                "an enum has `of(wire)` in its companion object, so no member is named `Companion`",
            "{kind: enum, members: [companion], extensible: true}" to
                "an enum has `of(wire)` in its companion object, so no member is named `Companion`",
        ).map { (yaml, message) ->
            DynamicTest.dynamicTest(message) {
                assertThat(
                    errors("types:\n  Odd: $yaml"),
                ).containsExactly("RIALTO-G007 Enum Odd: $message in contract-first")
            }
        }

    @Test
    fun `a type that is a variant of two unions with the same discriminator but another value is rejected`() {
        // given
        val yaml =
            """
            types:
              A: {kind: value, properties: {n: {type: string}}}
              B: {kind: value, properties: {n: {type: string}}}
              One: {kind: union, discriminator: kind, variants: {a: A, b: B}}
              Two: {kind: union, discriminator: kind, variants: {x: A, b: B}}
            """

        // expect
        assertThat(errors(yaml)).containsExactly(
            "RIALTO-G007 A: a variant of unions with another value of `kind` in contract-first",
        )
    }

    @Test
    fun `unique elements that hold a union with a decimal or json are rejected, also through a value, but not others`() {
        // given
        val yaml =
            """
            types:
              Dot: {kind: value, properties: {size: {type: decimal}}}
              Pin: {kind: value, properties: {at: {type: string}}}
              Tag: {kind: value, properties: {name: {type: string}, size: {type: float64}}}
              Meta: {kind: value, properties: {data: {type: json}}}
              Part: {kind: union, discriminator: kind, variants: {meta: Meta, pin: Pin}}
              Shape: {kind: union, discriminator: kind, variants: {dot: Dot, pin: Pin}}
              Flag: {kind: union, discriminator: kind, variants: {pin: Pin, tag: Tag}}
              Holder: {kind: value, properties: {shape: {type: Shape}, next: {type: Holder, nullable: true}}}
              Thing:
                kind: entity
                identity: [id]
                properties:
                  id: {type: uuid}
                  shapes: {type: "list<Shape>", uniqueItems: true}
                  holders: {type: "list<Holder>", uniqueItems: true}
                  parts: {type: "list<Part>", uniqueItems: true}
                  flags: {type: "list<Flag>", uniqueItems: true}
                  all: {type: "list<Shape>"}
            """

        // expect
        val message =
            "`uniqueItems` on elements that hold a union with a decimal, bytes or json is not generated yet (D3.8)"
        assertThat(errors(yaml)).containsExactly(
            "RIALTO-G007 Thing.shapes: $message in contract-first",
            "RIALTO-G007 Thing.holders: $message in contract-first",
            "RIALTO-G007 Thing.parts: $message in contract-first",
        )
    }

    @Test
    fun `nothing is rejected without a domain package, or with a type index`() {
        // given
        val yaml = property("{type: string, format: email}")
        val index = directory.resolve("contract.jvm.json")
        index.writeText("""{"types" : {}, "shapes" : {}}""")

        // expect
        assertThat(errors(yaml, FabrioOptions())).isEmpty()
        assertThat(errors(yaml, FabrioOptions(domainPackage = "q", typeIndex = index))).isEmpty()
    }

    /** Returns the types of a contract with the property `Thing.p` of [declaration], and with [others] next to it. */
    private fun property(
        declaration: String,
        others: String = "",
    ): String =
        """
        types:
          Mode: {kind: enum, members: [a, b]}
          Pair: {kind: entity, identity: [a, b], properties: {a: {type: string}, b: {type: string}}}
          Thing:
            kind: entity
            identity: [id]
            properties:
              id: {type: uuid}
              p: $declaration
        """.trimIndent() + if (others.isEmpty()) "" else "\n      $others"

    /**
     * Returns the diagnostics of the contract with [yaml] as its body.
     *
     * The build is contract-first unless [options] say otherwise.
     */
    private fun errors(
        yaml: String,
        options: FabrioOptions = FabrioOptions(domainPackage = "q"),
    ): List<String> {
        val contract = directory.resolve("check.rialto.yaml")
        contract.writeText("rialto: \"1.0.0\"\ninfo: {name: check, version: 1.0.0}\n" + yaml.trimIndent() + "\n")
        return FabrioPipeline(options)
            .run(validContract(contract))
            .diagnostics
            .map { "${it.id} ${it.message}" }
    }
}
