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
import dev.buijs.fabrio.codegen.frontend.validContract
import dev.buijs.fabrio.codegen.pipeline.Pipeline
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/** Tests the forms of a mapping, such as either side as its source, path keys, two schemas and its directions. */
class MappingFormsTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `a contract type as the source maps its names, members and converters toward the schema it targets`() {
        // when
        val mappers = files(NOTE, reversed("both")).getValue("NoteMappers.kt")

        // then
        assertThat(mappers).contains(
            "internal fun q.Note.toNote(): $MODEL.Note {",
            "        title = source.name,",
            "        level = when (source.level.name) { \"Low\" -> $MODEL.Note.LevelEnum.LO; " +
                "\"High\" -> $MODEL.Note.LevelEnum.HI;",
            "        count = $REQUIRE_MAPPED(narrow.convert(source.count), " +
                "\"Note.count (mapping Note -> Note, toDto)\"),",
            "internal fun $MODEL.Note.toNote(): q.Note =",
            "        name = $REQUIRE_MAPPED(this.title, ",
            "        level = when ($REQUIRE_MAPPED(this.level, " +
                "\"Note.level (mapping Note -> Note, toTarget)\").name) { \"LO\" -> q.Level.Low; \"HI\" -> q.Level.High;",
            "        count = $REQUIRE_MAPPED(this.count?.let { widen.convert(it) }, ",
        )
    }

    @Test
    fun `a contract type as the source maps toward the schema, or back from it, as its direction says`() {
        // when
        val toTarget = files(NOTE, reversed("toTarget")).getValue("NoteMappers.kt")
        val toSource = files(NOTE, reversed("toSource")).getValue("NoteMappers.kt")

        // then
        assertThat(toTarget).contains("fun q.Note.toNote(): $MODEL.Note").doesNotContain("fun $MODEL.Note.toNote()")
        assertThat(toSource).contains("fun $MODEL.Note.toNote(): q.Note").doesNotContain("fun q.Note.toNote()")
    }

    @Test
    fun `an entity maps only toward the wire, as toward the domain the command of a shape makes it`() {
        // when
        val files =
            files(
                """"Thing": {"type": "object", "required": ["id"], "properties": {"id": {"type": "string"}}}""",
                """
                types:
                  Thing: {kind: entity, identity: [id], properties: {id: {type: string}}}
                mappings:
                  - source: api#/components/schemas/Thing
                    target: Thing
                    direction: toTarget
                    properties:
                      id: {source: id}
                """,
            )

        // then
        assertThat(files).isEmpty()
    }

    @Test
    fun `the emitters of the mapping profile write nothing without the contributions of its passes`() {
        // given
        directory.resolve("api.json").writeText(api(NOTE))
        val contract = contract(reversed("both"))
        val emitters = listOf(PropertyConstantsEmitter, MapperEmitter, MappingsEmitter)

        // when
        val result = Pipeline(emitters = emitters).run(validContract(contract))

        // then
        assertThat(result.files).isEmpty()
    }

    @Test
    fun `a model nested in one with custom mappings takes the mapping of its parent, which extends its own`() {
        // when
        val files =
            files(
                TITLED + ""","Holder": {"type": "object", "required": ["note"], "properties": {
                  "note": {"${'$'}ref": "#/components/schemas/Note"}}}""",
                """
                types:
                  Note: {kind: value, properties: {title: {type: string}}}
                  Holder: {kind: value, properties: {note: {type: Note}}}
                mappings:
                  - source: api#/components/schemas/Holder
                    target: Holder
                    direction: both
                    properties:
                      note: {source: note}
                  - source: api#/components/schemas/Note
                    target: Note
                    direction: both
                    properties:
                      title: {custom: true}
                """,
            )

        // then
        assertThat(files.getValue("HolderMappers.kt")).contains(
            "internal interface HolderMapping : $MODEL.mapper.NoteMapping {",
            "        note = source.note.toNote(mapping),",
        )
        assertThat(files.getValue("NoteMappers.kt")).contains("internal interface NoteMapping {\n")
    }

    @Test
    fun `a model nested in itself takes its own mapping, and its interface extends none`() {
        // when
        val files =
            files(
                """"Node": {"type": "object", "required": ["title"], "properties": {"title": {"type": "string"},
                  "next": {"${'$'}ref": "#/components/schemas/Node"}}}""",
                """
                types:
                  Node: {kind: value, properties: {title: {type: string}, next: {type: Node, nullable: true}}}
                mappings:
                  - source: api#/components/schemas/Node
                    target: Node
                    direction: both
                    properties:
                      title: {custom: true}
                      next: {source: next}
                """,
            )

        // then
        assertThat(files.getValue("NodeMappers.kt")).contains(
            "internal interface NodeMapping {\n",
            "        next = this.next.orElse(null)?.let { it.toNode(mapping) },",
        )
    }

    @Test
    fun `a model nested in itself without custom mappings takes no mapping`() {
        // when
        val files =
            files(
                """"Node": {"type": "object", "required": ["title"], "properties": {"title": {"type": "string"},
                  "next": {"${'$'}ref": "#/components/schemas/Node"}}}""",
                """
                types:
                  Node: {kind: value, properties: {title: {type: string}, next: {type: Node, nullable: true}}}
                mappings:
                  - source: api#/components/schemas/Node
                    target: Node
                    direction: both
                    properties:
                      title: {source: title}
                      next: {source: next}
                """,
            )

        // then
        assertThat(files.getValue("NodeMappers.kt"))
            .contains("        next = this.next.orElse(null)?.let { it.toNode() },")
            .doesNotContain("interface", "mapping:")
    }

    @Test
    fun `a custom property only the wire has maps toward the wire alone`() {
        // when
        val files =
            files(
                """"Note": {"type": "object", "required": ["title", "summary"], "properties": {
                  "title": {"type": "string"}, "summary": {"type": "string"}}}""",
                """
                types:
                  Note: {kind: value, properties: {title: {type: string}}}
                mappings:
                  - source: Note
                    target: api#/components/schemas/Note
                    direction: both
                    properties:
                      title: {source: title}
                      summary: {custom: true}
                """,
            )

        // then
        assertThat(files.getValue("NoteMappers.kt"))
            .contains(
                "    fun summaryToDto(source: q.Note): kotlin.String\n",
                "        summary = mapping.summaryToDto(source),",
            ).doesNotContain("summaryToTarget")
    }

    @Test
    fun `a property maps to the contract property of its name as the schema has it, not its Kotlin name`() {
        // when
        val files =
            files(
                """"Note": {"type": "object", "required": ["order_note", "order_id"], "properties": {
                  "order_note": {"type": "string"}, "order_id": {"type": "string"}}}""",
                """
                types:
                  Note: {kind: value, properties: {order_note: {type: string}, order_id: {type: string}}}
                mappings:
                  - source: api#/components/schemas/Note
                    target: Note
                    direction: both
                    properties:
                      order_note: {custom: true}
                      order_id: {source: order_id}
                """,
            )

        // then
        assertThat(files.getValue("NoteMappers.kt")).contains(
            "        orderNote = mapping.orderNoteToDto(source),",
            "        orderId = source.order_id,",
            "        order_note = mapping.order_noteToTarget(this),",
            "        order_id = $REQUIRE_MAPPED(this.orderId, ",
        )
    }

    @Test
    fun `a reference a replace sends as identity is a custom mapping of the identity field of the command`() {
        // when
        val files =
            files(
                """"PutSheet": {"type": "object", "required": ["zone"], "properties": {
                  "zone": {"type": "string", "format": "uuid"}}}""",
                """
                types:
                  Zone: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
                  Sheet: {kind: entity, identity: [id], properties: {id: {type: uuid}, zone: {type: Zone, relation: reference}}}
                shapes:
                  PutSheet:
                    source: Sheet
                    command: update
                    strategy: replace
                    properties:
                      zone: {role: caller, as: identity}
                mappings:
                  - source: api#/components/schemas/PutSheet
                    target: PutSheet
                    direction: toTarget
                    properties:
                      zone: {source: zone}
                """,
            )

        // then
        assertThat(files.getValue("PutSheetMappers.kt")).contains("        zoneId = mapping.zoneIdToTarget(this),")
        assertThat(files.getValue("PutSheetMappings.kt")).contains("override fun zoneIdToTarget(")
    }

    @Test
    fun `a converter toward a field that admits null gives its null as it is`() {
        // when
        val files =
            files(
                """"Note": {"type": "object", "required": ["count"], "properties": {
                  "count": {"type": ["integer", "null"], "format": "int32"}}}""",
                """
                types:
                  Note: {kind: value, properties: {count: {type: int64, nullable: true}}}
                mappings:
                  - source: api#/components/schemas/Note
                    target: Note
                    direction: both
                    properties:
                      count: {source: count, converter: {toTarget: widen, toSource: narrow}}
                """,
            )

        // then
        assertThat(files.getValue("NoteMappers.kt")).contains(
            // Without `nulls: pass` the converter is not called with null (M3.9).
            "        count = dev.buijs.fabrio.http.wire.Presence.of(source.count?.let { narrow.convert(it) }),",
            "        count = this.count.orElse(null)?.let { widen.convert(it) },",
        )
    }

    @Test
    fun `an entity field converts as a field of a value does, an enum by its members, without an injected converter, and a custom field may be null`() {
        // when
        val files =
            files(
                """"Thing": {"type": "object", "required": ["id", "low", "level"], "properties": {
                  "id": {"type": "string"}, "low": {"type": "integer", "format": "int32"},
                  "level": {"type": "string", "enum": ["L", "H"]}, "label": {"type": "string"}}}""",
                """
                types:
                  Level: {kind: enum, members: [low, high]}
                  Thing:
                    kind: entity
                    identity: [id]
                    properties: {id: {type: string}, low: {type: int64}, level: {type: Level}, label: {type: string, nullable: true}}
                mappings:
                  - source: api#/components/schemas/Thing
                    target: Thing
                    direction: both
                    properties:
                      id: {source: id}
                      low: {source: low}
                      level: {source: level, members: {L: low, H: high}}
                      label: {custom: true}
                """,
            )

        // then
        // A custom mapping still has its Mappings, which the application implements.
        assertThat(files.getValue("ThingMappings.kt")).doesNotContain("TypeConverter")
        assertThat(files.getValue("ThingMappers.kt")).contains(
            "low = dev.buijs.fabrio.mapping.Converters.longToInt(source.low, \"Thing.low (mapping Thing -> Thing, toDto)\"),",
            "level = when (source.level.name) { \"Low\" -> com.example.api.model.Thing.LevelEnum.L; " +
                "\"High\" -> com.example.api.model.Thing.LevelEnum.H; else -> throw",
            "fun labelToDto(source: q.Thing): kotlin.String?",
        )
    }

    /** Returns a mapping from the value `Note` to the schema `Note` in [direction]. */
    private fun reversed(direction: String) =
        """
        types:
          Level: {kind: enum, members: [low, high]}
          Note: {kind: value, properties: {name: {type: string}, level: {type: Level}, count: {type: int64}}}
        mappings:
          - source: Note
            target: api#/components/schemas/Note
            direction: $direction
            properties:
              title: {source: name}
              level: {source: level, members: {low: lo, high: hi}}
              count: {source: count, converter: {toTarget: narrow, toSource: widen}}
        """

    /**
     * Returns the generated files by name, for a contract with [sections] after its `sources` and the OpenAPI
     * [schemas].
     */
    private fun files(
        schemas: String,
        sections: String,
    ): Map<String, String> {
        directory.resolve("api.json").writeText(api(schemas))
        val options = FabrioOptions(api = ApiSettings("com.example.api", MODEL), domainPackage = "q")
        val pipeline = Pipeline(passes = listOf(MapperPass(options)), emitters = listOf(MapperEmitter, MappingsEmitter))
        val result = pipeline.run(validContract(contract(sections)))
        assertThat(result.diagnostics).isEmpty()
        return result.files.associate { it.path.substringAfterLast('/') to it.content }
    }

    private fun api(schemas: String) =
        """{"openapi": "3.1.0", "info": {"title": "test", "version": "1.0.0"}, "paths": {},
          "components": {"schemas": {$schemas}}}"""

    private fun contract(sections: String): Path {
        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(
            "rialto: \"1.0.0\"\ninfo: {name: test, version: 1.0.0}\n" +
                "sources:\n  api: {kind: openapi, path: api.json, version: 1.0.0, status: current}\n" +
                sections.trimIndent() + "\n",
        )
        return contract
    }

    private companion object {
        const val MODEL = "com.example.api.model"
        const val REQUIRE_MAPPED = "dev.buijs.fabrio.mapping.requireMapped"

        const val TITLED = """"Note": {"type": "object", "required": ["title"], "properties": {
              "title": {"type": "string"}}}"""

        const val NOTE = """"Note": {"type": "object", "required": ["title", "level", "count"], "properties": {
              "title": {"type": "string"},
              "level": {"type": "string", "enum": ["lo", "hi"]},
              "count": {"type": "integer", "format": "int32"}}}"""
    }
}
