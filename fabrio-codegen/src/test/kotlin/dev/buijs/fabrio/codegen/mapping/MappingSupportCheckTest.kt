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
package dev.buijs.fabrio.codegen.mapping

import dev.buijs.fabrio.codegen.api.ApiSettings
import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.api.FabrioPipeline
import dev.buijs.fabrio.codegen.frontend.validContract
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * Tests that a mapping that Fabrio does not generate yet is rejected before any pass runs.
 *
 * This is a capability of the mapping profile that no pass implements (`RIALTO-G002`), or a mapping of an OpenAPI
 * schema that has no mapper (`RIALTO-G009`).
 */
class MappingSupportCheckTest {
    @TempDir
    lateinit var directory: Path

    private val api = ApiSettings("com.example.api", "com.example.api.model")

    @Test
    fun `a path key is a capability no pass implements yet`() {
        // when
        val findings =
            findings(
                """
                types:
                  Inner: {kind: value, properties: {name: {type: string}}}
                  Holder: {kind: value, properties: {label: {type: string}, inner: {type: Inner}}}
                mappings:
                  - source: $BOX
                    target: Holder
                    direction: toTarget
                    properties:
                      label: {source: label}
                      inner.name: {source: label}
                    ignore: [inner]
                """,
            )

        // then
        assertThat(findings).containsExactly(
            "RIALTO-G002 Fabrio does not generate the capability mapping.nested.path yet " +
                "/mappings/0/properties/inner.name mapping.capabilities",
        )
    }

    @Test
    fun `a mapping of two schemas maps nothing yet`() {
        // when
        val findings =
            findings(
                """
                types:
                  Holder: {kind: value, properties: {label: {type: string}}}
                mappings:
                  - source: $BOX
                    target: $INNER
                    direction: toTarget
                    properties: {name: {source: label}}
                    ignore: [inner]
                """,
            )

        // then
        assertThat(findings).containsExactly(
            "RIALTO-G009 Mapping $BOX to $INNER maps two schemas: Fabrio maps a schema only to a contract type or " +
                "shape yet /mappings/0 mapping.support",
        )
    }

    @Test
    fun `a binary has no Kotlin type yet, so neither its type nor a shape of it maps`() {
        // when
        val findings =
            findings(
                """
                types:
                  Photo: {kind: value, properties: {name: {type: string}, image: {type: binary, maxSize: 1000}}}
                shapes:
                  PhotoName: {source: Photo, properties: {name: {role: caller}}}
                mappings:
                  - {source: $PHOTO, target: Photo, direction: toTarget, properties: {name: {source: name}, image: {source: image}}}
                  - {source: $PHOTO, target: PhotoName, direction: toTarget, properties: {name: {source: name}}, ignore: [image]}
                """,
            )

        // then
        assertThat(findings).containsExactly(
            "RIALTO-G009 Mapping $PHOTO to Photo maps the binary property Photo.image: Fabrio has no Kotlin type " +
                "for a binary yet /mappings/0 mapping.support",
            "RIALTO-G009 Mapping $PHOTO to PhotoName maps the binary property Photo.image: Fabrio has no Kotlin " +
                "type for a binary yet /mappings/1 mapping.support",
        )
    }

    @Test
    fun `a value object that wraps a scalar maps only as the value of a property, not to a schema`() {
        // when
        val findings =
            findings(
                """
                types:
                  Label: {kind: value, wraps: string}
                mappings:
                  - {source: $INNER, target: Label, direction: toTarget, ignore: [name]}
                """,
            )

        // then
        assertThat(findings).containsExactly(
            "RIALTO-G009 Mapping $INNER to Label maps Label, which wraps a scalar, to a schema: Fabrio maps it only " +
                "as the value of a property yet /mappings/0 mapping.support",
        )
    }

    @Test
    fun `a reference linked or created is not generated yet, also when its shape is not mapped`() {
        // when
        val findings =
            findings(
                """
                types:
                  Inner: {kind: entity, identity: [name], properties: {name: {type: string}}}
                  Holder:
                    kind: entity
                    identity: [label]
                    properties:
                      label: {type: string}
                      inner: {type: Inner, relation: reference}
                shapes:
                  CreateInner: {source: Inner, command: create, properties: {name: {role: caller}}}
                  CreateHolder:
                    source: Holder
                    command: create
                    properties:
                      label: {role: caller}
                      inner: {role: caller, as: [identity, command], shape: CreateInner}
                mappings:
                  - {source: $INNER, target: CreateInner, direction: toTarget, properties: {name: {source: name}}}
                """,
            )

        // then
        assertThat(findings).containsExactly(
            "RIALTO-G002 Fabrio does not generate the capability lifecycle.reference-or-create yet " +
                "/shapes/CreateHolder/properties/inner/as mapping.capabilities",
        )
    }

    @Test
    fun `a mapping without an OpenAPI schema belongs to a later slice and is not checked`() {
        // given
        directory.resolve("label.schema.json").writeText(LABEL)

        // when
        val findings =
            findings(
                """
                  label: {kind: jsonschema, path: label.schema.json, version: 1.0.0, status: current}
                types:
                  Photo:
                    kind: value
                    properties:
                      name: {type: string}
                      image: {type: binary, maxSize: 1000, nullable: true}
                mappings:
                  - {source: label#/${'$'}defs/Label, target: Photo, direction: toTarget, properties: {name: {source: name}}, ignore: [image]}
                """,
            )

        // then
        assertThat(findings).isEmpty()
    }

    @Test
    fun `without a domain package nothing is mapped, so nothing is rejected`() {
        // when
        val findings =
            findings(
                """
                types:
                  Inner: {kind: value, properties: {name: {type: string}}}
                  Holder: {kind: value, properties: {label: {type: string}, inner: {type: Inner}}}
                mappings:
                  - source: $BOX
                    target: $INNER
                    direction: toTarget
                    properties: {name: {source: label}}
                    ignore: [inner]
                  - source: $BOX
                    target: Holder
                    direction: toTarget
                    properties:
                      label: {source: label}
                      inner.name: {source: label}
                    ignore: [inner]
                """,
                domainPackage = null,
            )

        // then
        assertThat(findings).isEmpty()
    }

    /**
     * Returns the findings of the mapping checks, in the form `<id> <message> <pointer> <reporter>`.
     *
     * The contract has [sections] after its source `api`, which may start with more sources.
     */
    private fun findings(
        sections: String,
        domainPackage: String? = "q",
    ): List<String> {
        directory.resolve("api.json").writeText(API)
        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(
            "rialto: \"1.0.0\"\ninfo: {name: test, version: 1.0.0}\n" +
                "sources:\n  api: {kind: openapi, path: api.json, version: 1.0.0, status: current}\n" +
                sections.trimIndent() + "\n",
        )
        val result =
            FabrioPipeline(
                FabrioOptions(api = api, domainPackage = domainPackage),
            ).run(validContract(contract))
        // A `binary` has a `maxSize`, which the domain does not generate yet either (DomainSupportCheckTest).
        return result.diagnostics
            .filter { it.reporter != "domain.support" }
            .map { "${it.id} ${it.message} ${it.location?.pointer} ${it.reporter}" }
    }

    private companion object {
        const val BOX = "api#/components/schemas/Box"
        const val INNER = "api#/components/schemas/Inner"
        const val PHOTO = "api#/components/schemas/Photo"

        const val LABEL = $$"""
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "$defs": {"Label": {"type": "object",
              "required": ["name"], "properties": {"name": {"type": "string"}}}}}
            """

        const val API = $$"""
            {"openapi": "3.1.0", "info": {"title": "test", "version": "1.0.0"}, "paths": {}, "components": {"schemas": {
              "Box": {"type": "object", "required": ["label", "inner"], "properties": {
                "label": {"type": "string"}, "inner": {"$ref": "#/components/schemas/Inner"}}},
              "Inner": {"type": "object", "required": ["name"], "properties": {"name": {"type": "string"}}},
              "Photo": {"type": "object", "required": ["name", "image"], "properties": {
                "name": {"type": "string"}, "image": {"type": "string", "format": "binary"}}}}}}
            """
    }
}
