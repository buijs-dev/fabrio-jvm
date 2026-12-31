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

import dev.buijs.fabrio.codegen.api.ApiOptions
import dev.buijs.fabrio.codegen.types.KotlinType
import dev.buijs.rialto.core.document.api.LocatedDocument
import dev.buijs.rialto.core.model.api.SourceKind
import dev.buijs.rialto.core.sources.api.SchemaDialect
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Path

/** Tests the wire models of an OpenAPI document, with the properties and types of each schema. */
class WireModelReaderTest {
    private val naming = WireNaming(ApiOptions(apiPackage = "a", modelPackage = "m"))

    @Test
    fun `a nullable reference is one schema with null, in anyOf or oneOf, and null is a type of its own`() {
        // when
        val note =
            read(
                """
                "Note": {"type": "object", "properties": {
                  "plain": {"${'$'}ref": "#/components/schemas/Tag"},
                  "anyOf": {"anyOf": [{"${'$'}ref": "#/components/schemas/Tag"}, {"type": "null"}]},
                  "oneOf": {"oneOf": [{"${'$'}ref": "#/components/schemas/Tag"}]},
                  "inner": {"oneOf": [{"type": "string", "nullable": true}]},
                  "either": {"oneOf": [{"${'$'}ref": "#/components/schemas/Tag"}, {"type": "string"}]},
                  "legacy": {"type": "string", "nullable": true},
                  "listed": {"type": ["null", "string"]},
                  "untyped": {"type": ["null"]}}},
                "Tag": {"type": "object", "properties": {"name": {"type": "string"}}}
                """,
            ).getValue("Note")

        // then
        val tag = KotlinType.Model("Tag", "m.Tag")
        assertThat(note.properties.map { it.specName to (it.type to it.nullable) }).containsExactly(
            entry("plain", tag, false),
            entry("anyOf", tag, true),
            // A oneOf of one schema without null adds nothing (M2.8).
            entry("oneOf", KotlinType.Simple("kotlin.Any"), false),
            entry("inner", KotlinType.Simple("kotlin.Any"), false),
            entry("either", KotlinType.Simple("kotlin.Any"), false),
            entry("legacy", KotlinType.Simple("kotlin.String"), true),
            entry("listed", KotlinType.Simple("kotlin.String"), true),
            entry("untyped", KotlinType.Simple("kotlin.Any"), true),
        )
        assertThat(note.property("legacy")).isNotNull()
        assertThat(note.property("missing")).isNull()
    }

    @Test
    fun `a reference names the model of its schema, an object or one composed with allOf, an enum, or what it holds`() {
        // when
        val models =
            read(
                """
                "Note": {"allOf": [{"${'$'}ref": "#/components/schemas/Base"}], "properties": {
                  "base": {"${'$'}ref": "#/components/schemas/Base"},
                  "composed": {"${'$'}ref": "#/components/schemas/Composed"},
                  "level": {"${'$'}ref": "#/components/schemas/Level"},
                  "code": {"${'$'}ref": "#/components/schemas/Code"},
                  "missing": {"${'$'}ref": "#/components/schemas/Missing"},
                  "none": {"enum": []},
                  "listed": {"${'$'}ref": "#/components/schemas/Listed"},
                  "empty": {"${'$'}ref": "#/components/schemas/Empty"}}},
                "Base": {"type": "object", "properties": {"id": {"type": "string"}}},
                "Composed": {"allOf": [{"${'$'}ref": "#/components/schemas/Base"}]},
                "Level": {"type": "string", "enum": ["low", "high"]},
                "Code": {"type": "string"},
                "Listed": {"type": ["null", "object"]},
                "Empty": {"type": "string", "enum": []}
                """,
            )

        // then
        val note = models.getValue("Note")
        assertThat(note.properties.map { it.specName to it.type }).containsExactly(
            "base" to KotlinType.Model("Base", "m.Base"),
            "composed" to KotlinType.Model("Composed", "m.Composed"),
            "level" to KotlinType.InlineEnum("m.Level", listOf("low", "high")),
            "code" to KotlinType.Simple("kotlin.String"),
            "missing" to KotlinType.Simple("kotlin.Any"),
            "none" to KotlinType.Simple("kotlin.Any"),
            "listed" to KotlinType.Model("Listed", "m.Listed"),
            "empty" to KotlinType.Simple("kotlin.String"),
            // The properties of what it is composed of follow its own.
            "id" to KotlinType.Simple("kotlin.String"),
        )
        assertThat(models.getValue("Composed").properties.map { it.specName }).containsExactly("id")
    }

    @Test
    fun `a document without components has no models`() {
        // when
        val models = read(LocatedDocument.parse(Path.of("api.json"), """{"openapi": "3.1.0"}"""))

        // then
        assertThat(models).isEmpty()
    }

    @Test
    fun `OpenAPI 3_0 writes a nullable reference as the only schema of an allOf, also for the elements of an array`() {
        // when
        val note =
            read(
                """
                "Note": {"type": "object", "properties": {
                  "tag": {"allOf": [{"${'$'}ref": "#/components/schemas/Tag"}], "nullable": true},
                  "tags": {"type": "array", "items": {"allOf": [{"${'$'}ref": "#/components/schemas/Tag"}], "nullable": true}},
                  "refs": {"type": "array", "items": {"anyOf": [{"${'$'}ref": "#/components/schemas/Tag"}, {"type": "null"}]}},
                  "untyped": {"type": "array"}}},
                "Tag": {"type": "object", "properties": {"name": {"type": "string"}}}
                """,
                version = "3.0.3",
            ).getValue("Note")

        // then
        val tag = KotlinType.Model("Tag", "m.Tag")
        assertThat(note.properties.map { it.specName to (it.type to it.nullable) }).containsExactly(
            // With nullable next to it, the one schema of an allOf is a nullable reference: Tag applies to a value that is
            // not null, and the whole admits null (M2.8).
            entry("tag", tag, true),
            entry("tags", KotlinType.ListOf(tag, nullableItems = true), false),
            entry("refs", KotlinType.ListOf(tag, nullableItems = true), false),
            entry("untyped", KotlinType.ListOf(KotlinType.Simple("kotlin.Any")), false),
        )
    }

    @Test
    fun `a property that the schemas of an allOf declare again is one property, with what all of them admit`() {
        // when
        val note =
            read(
                """
                "Note": {"allOf": [{"${'$'}ref": "#/components/schemas/Base"}, {"properties": {
                  "level": {"enum": ["low"]},
                  "code": {"type": "string"}}}]},
                "Base": {"type": "object", "required": ["code"], "properties": {
                  "level": {"type": "string"},
                  "code": {"type": ["string", "null"]}}}
                """,
            ).getValue("Note")

        // then
        assertThat(note.properties.map { it.specName to (it.type to it.nullable) }).containsExactly(
            entry("level", KotlinType.InlineEnum("m.Note.LevelEnum", listOf("low")), false),
            entry("code", KotlinType.Simple("kotlin.String"), false),
        )
        assertThat(note.property("code")!!.required).isTrue()
    }

    @Test
    fun `the keywords next to a ref count from OpenAPI 3_1 on, and not in OpenAPI 3_0`() {
        // given
        val schemas =
            """
            "Note": {"type": "object", "properties": {
              "id": {"${'$'}ref": "#/components/schemas/Code", "format": "uuid"}}},
            "Code": {"type": "string"}
            """

        // expect
        assertThat(read(schemas, version = "3.0.3").getValue("Note").property("id")!!.type)
            .isEqualTo(KotlinType.Simple("kotlin.String"))
        assertThat(read(schemas).getValue("Note").property("id")!!.type).isEqualTo(KotlinType.Simple("java.util.UUID"))
    }

    @Test
    fun `an enum is one of text, also without a type, and otherwise what its first type is`() {
        // when
        val note =
            read(
                """
                "Note": {"type": "object", "properties": {
                  "level": {"${'$'}ref": "#/components/schemas/Level"},
                  "size": {"type": ["string", "integer"], "enum": ["a", 1]},
                  "mark": {"enum": ["a"]}}},
                "Level": {"type": "integer", "enum": [1, 2]}
                """,
            ).getValue("Note")

        // then
        assertThat(note.properties.map { it.type })
            .containsExactly(
                KotlinType.Simple("kotlin.Long"),
                KotlinType.Simple("kotlin.String"),
                KotlinType.InlineEnum("m.Note.MarkEnum", listOf("a")),
            )
    }

    @Test
    fun `an array with uniqueItems is a list that rejects duplicates, also through a ref`() {
        // when
        val note =
            read(
                """
                "Note": {"type": "object", "properties": {
                  "codes": {"${'$'}ref": "#/components/schemas/Codes"}}},
                "Codes": {"type": "array", "uniqueItems": true, "items": {"type": "string"}}
                """,
            ).getValue("Note")

        // then
        assertThat(
            note.property("codes")!!.type,
        ).isEqualTo(KotlinType.ListOf(KotlinType.Simple("kotlin.String"), unique = true))
    }

    @Test
    fun `an object with additionalProperties is a map from text to its values, also behind a ref`() {
        // when
        val note =
            read(
                """
                "Note": {"type": "object", "properties": {
                  "counts": {"type": "object", "additionalProperties": {"type": "integer", "format": "int32"}},
                  "tags": {"${'$'}ref": "#/components/schemas/Tags"},
                  "lines": {"type": "object", "additionalProperties": {"anyOf": [{"${'$'}ref": "#/components/schemas/Tag"}, {"type": "null"}]}},
                  "open": {"type": "object", "additionalProperties": true},
                  "plain": {"type": "object"}}},
                "Tags": {"type": "object", "additionalProperties": {"type": "string"}},
                "Tag": {"type": "object", "properties": {"name": {"type": "string"}}}
                """,
            ).getValue("Note")

        // then
        val text = KotlinType.Simple("kotlin.String")
        assertThat(note.properties.map { it.specName to it.type }).containsExactly(
            "counts" to KotlinType.MapOf(text, KotlinType.Simple("kotlin.Int")),
            "tags" to KotlinType.MapOf(text, text),
            "lines" to KotlinType.MapOf(text, KotlinType.Model("Tag", "m.Tag"), nullableValues = true),
            "open" to KotlinType.Simple("kotlin.Any"),
            "plain" to KotlinType.Simple("kotlin.Any"),
        )
    }

    private fun entry(
        name: String,
        type: KotlinType,
        nullable: Boolean,
    ) = name to (type to nullable)

    private fun read(
        schemas: String,
        version: String = "3.1.0",
    ): Map<String, WireModel> {
        val text = """{"openapi": "$version", "components": {"schemas": {$schemas}}}"""
        return read(LocatedDocument.parse(Path.of("api.json"), text))
    }

    private fun read(document: LocatedDocument): Map<String, WireModel> =
        WireModelReader(naming, document, SchemaDialect.of(SourceKind.OPENAPI, document.root)).read()
}
