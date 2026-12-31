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
import kotlin.io.path.writeText

/** Tests how a mapper of a contract-first build converts each kind of value between the wire model and the domain. */
class MapperConversionTest : MapperFixture() {
    @Test
    fun `a scalar converts through the runtime when the classes differ, and fails when a value does not fit`() {
        // when
        val files =
            mappers(
                """"Clock": {"type": "object", "required": ["at", "count", "small", "plain"], "properties": {
                  "at": {"type": "string", "format": "date-time"},
                  "count": {"type": "integer", "format": "int32"},
                  "small": {"type": "integer", "format": "int64"},
                  "plain": {"type": "integer"}}}""",
                "  Clock: {kind: value, properties: {at: {type: instant}, count: {type: int64}, " +
                    "small: {type: int32}, plain: {type: int32}}}",
                "- {source: api#/components/schemas/Clock, target: Clock, direction: both, " +
                    "properties: {at: {source: at}, count: {source: count}, small: {source: small}, plain: {source: plain}}}",
            )

        // then
        assertThat(files.getValue("ClockMappers.kt")).contains(
            "at = $CONVERTERS.instantToOffsetDateTime(source.at),",
            "count = $CONVERTERS.longToInt(source.count, \"Clock.count (mapping Clock -> Clock, toDto)\"),",
            "small = $CONVERTERS.intToLong(source.small),",
            "at = $CONVERTERS.offsetDateTimeToInstant($REQUIRE_MAPPED(this.at, ",
            "count = $CONVERTERS.intToLong($REQUIRE_MAPPED(this.count, ",
            "small = $CONVERTERS.longToInt($REQUIRE_MAPPED(this.small, ",
            // An integer without a format is a Long on the wire: it can hold any int64.
            "plain = $CONVERTERS.intToLong(source.plain),",
            "plain = $CONVERTERS.longToInt($REQUIRE_MAPPED(this.plain, ",
        )
    }

    @Test
    fun `text converts to the class of its scalar, guarded only toward the side that holds less, and json as it is`() {
        // when
        val files =
            mappers(
                """"Note": {"type": "object", "required": ["link", "id", "body", "loose"], "properties": {
                  "link": {"type": "string", "format": "uri"},
                  "id": {"type": "string"},
                  "body": {"type": "string"},
                  "loose": {}}}""",
                "  Note: {kind: value, properties: {link: {type: string}, id: {type: uuid}, body: {type: json}, " +
                    "loose: {type: string}}}",
                "- {source: api#/components/schemas/Note, target: Note, direction: both, " +
                    "properties: {link: {source: link}, id: {source: id}, body: {source: body}, loose: {source: loose}}}",
            )

        // then
        assertThat(files.getValue("NoteMappers.kt")).contains(
            "link = $CONVERTERS.stringToUri(source.link, \"Note.link (mapping Note -> Note, toDto)\"),",
            "id = $CONVERTERS.uuidToString(source.id),",
            "body = $REQUIRE_MAPPED(source.body as? kotlin.String, \"Note.body (mapping Note -> Note, toDto)\"),",
            "loose = source.loose,",
            "link = $CONVERTERS.uriToString($REQUIRE_MAPPED(this.link, ",
            "id = $CONVERTERS.stringToUuid($REQUIRE_MAPPED(this.id, ",
            "body = $REQUIRE_MAPPED(this.body, ",
        )
    }

    @Test
    fun `an equal name maps nothing, also when one of the two properties maps to another`() {
        // when
        val files =
            mappers(
                """"Note": {"type": "object", "required": ["text"], "properties": {
                  "text": {"type": "string"}, "old": {"type": "string"}, "extra": {"type": "string"}}}""",
                "  Note: {kind: value, properties: {text: {type: string, nullable: true}, old: {type: string}, " +
                    "extra: {type: string, nullable: true}}}",
                "- source: api#/components/schemas/Note\n  target: Note\n  direction: toTarget\n" +
                    "  properties:\n    old: {source: text}\n  ignore: [text, old, extra]",
            )

        // then
        assertThat(files.getValue("NoteMappers.kt")).contains(
            "text = null,",
            "old = $REQUIRE_MAPPED(this.text, \"Note.text (mapping Note -> Note, toTarget)\"),",
            "extra = null,",
        )
    }

    @Test
    fun `a list becomes a set by its duplicate policy, which rejects by default, and a set becomes a list`() {
        // when
        val files =
            mappers(
                """"Tags": {"type": "object", "required": ["first", "all"], "properties": {
                  "first": {"type": "array", "items": {"type": "string"}},
                  "all": {"type": "array", "items": {"type": "string"}}}}""",
                "  Tags: {kind: value, properties: {first: {type: 'set<string>'}, all: {type: 'set<string>'}}}",
                "- source: api#/components/schemas/Tags\n  target: Tags\n  direction: both\n" +
                    "  properties:\n    first: {source: first, onDuplicate: keepFirst}\n    all: {source: all}",
            )

        // then
        assertThat(files.getValue("TagsMappers.kt")).contains(
            "first = source.first.toList(),",
            "all = source.all.toList(),",
            "first = $REQUIRE_MAPPED(this.first, \"Tags.first (mapping Tags -> Tags, toTarget)\").toSet(),",
            "all = dev.buijs.fabrio.mapping.requireDistinct($REQUIRE_MAPPED(this.all, ",
        )
    }

    @Test
    fun `a converter of scope element converts each element, and its null is no element`() {
        // when
        val files =
            mappers(
                """"Stamps": {"type": "object", "required": ["at"], "properties": {
                  "at": {"type": "array", "items": {"type": "string"}}}}""",
                "  Stamps: {kind: value, properties: {at: {type: 'list<instant>'}}}",
                "- source: api#/components/schemas/Stamps\n  target: Stamps\n  direction: both\n" +
                    "  properties:\n    at:\n      source: at\n" +
                    "      converter: {toTarget: q.Parse, toSource: q.Format, nulls: pass, scope: element}",
            )

        // then
        assertThat(files.getValue("StampsMappers.kt")).contains(
            // A failing element is reported with its index (M4.4).
            "at = source.at.mapIndexed { index, it -> $REQUIRE_MAPPED(q.Format.convert(it), " +
                "\"Stamps.at[\$index] (mapping Stamps -> Stamps, toDto)\") },",
            ".mapIndexed { index, it -> $REQUIRE_MAPPED(q.Parse.convert(it), " +
                "\"Stamps.at[\$index] (mapping Stamps -> Stamps, toTarget)\") },",
        )
    }

    @Test
    fun `a nested model whose mapper Fabrio does not generate in a direction its parent maps is rejected`() {
        // when
        val result =
            run(
                """"Part": {"type": "object", "required": ["id"], "properties": {
                    "id": {"type": "string", "format": "uuid"}}},
                  "Holder": {"type": "object", "required": ["part", "shapes"], "properties": {
                    "part": {"${'$'}ref": "#/components/schemas/Part"},
                    "shapes": {"type": "array", "items": {"${'$'}ref": "#/components/schemas/Shape"}}}},
                  "Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                      "box": "#/components/schemas/Box"}}},""" + DOT_BOX,
                SHAPE +
                    "\n  Part: {kind: entity, identity: [id], properties: {id: {type: uuid}}}" +
                    "\n  Holder: {kind: value, properties: {part: {type: Part}, shapes: {type: list<Shape>}}}",
                "- {source: api#/components/schemas/Holder, target: Holder, direction: both, " +
                    "properties: {part: {source: part}, shapes: {source: shapes}}}\n" +
                    "- {source: api#/components/schemas/Part, target: Part, direction: both, " +
                    "properties: {id: {source: id}}}\n" +
                    "- {source: api#/components/schemas/Shape, target: Shape, direction: both, " +
                    "variants: {dot: dot, box: box}}\n" +
                    "- {source: api#/components/schemas/Dot, target: Dot, direction: both}\n" +
                    "- {source: api#/components/schemas/Box, target: Box, direction: both, " +
                    "properties: {size: {source: size}}}",
            )

        // then: an entity maps toward the wire only; a union maps by its variants, also as an element
        assertThat(result.diagnostics.map { "${it.id} ${it.message} ${it.location?.pointer}" }).containsExactly(
            "RIALTO-G010 Holder.part (mapping Holder -> Holder, toTarget) holds the model Part, which Fabrio does " +
                "not map with q.Part toward the domain yet /mappings/0",
        )
    }

    @Test
    fun `toward the wire a map passes as it is to an object schema, and a property the domain lacks stays absent`() {
        // when
        val files =
            mappers(
                """"Bag": {"type": "object", "required": ["attrs"], "properties": {
                  "attrs": {"type": "object", "additionalProperties": {"type": "string"}},
                  "extra": {"type": "string"}}}""",
                "  Bag: {kind: value, properties: {attrs: {type: 'map<string, string>'}}}",
                "- {source: api#/components/schemas/Bag, target: Bag, direction: toSource, " +
                    "properties: {attrs: {source: attrs}}, ignore: [extra]}",
            )

        // then
        assertThat(files.getValue("BagMappers.kt"))
            .contains("    return $MODEL.Bag(\n        attrs = source.attrs,\n    )")
            .doesNotContain("extra")
    }

    @Test
    fun `a patch takes a plain property as set when present, and a set of child commands element by element`() {
        // when
        val files =
            mappers(
                """"PatchSheet": {"type": "object", "required": ["name"], "properties": {
                  "name": {"type": "string"},
                  "entries": {"type": "array", "items": {"${'$'}ref": "#/components/schemas/CreateEntry"}}}},
                  "CreateEntry": {"type": "object", "required": ["label"], "properties": {
                    "label": {"type": "string"}}}""",
                "  Entry: {kind: entity, identity: [id], properties: {id: {type: uuid}, label: {type: string}}}\n" +
                    "  Sheet: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}, " +
                    "entries: {type: 'set<Entry>'}}}\n" +
                    "shapes:\n" +
                    "  PatchSheet:\n    source: Sheet\n    command: update\n    strategy: merge-patch\n" +
                    "    properties:\n      name: {role: caller}\n" +
                    "      entries: {role: caller, as: command, shape: CreateEntry}\n" +
                    "  CreateEntry:\n    source: Entry\n    command: create\n    properties:\n" +
                    "      id: {role: application, provider: newId}\n      label: {role: caller}",
                "- {source: api#/components/schemas/PatchSheet, target: PatchSheet, direction: toTarget, " +
                    "properties: {name: {source: name}, entries: {source: entries}}}\n" +
                    "- {source: api#/components/schemas/CreateEntry, target: CreateEntry, direction: toTarget, " +
                    "properties: {label: {source: label}}}",
            )

        // then
        assertThat(files.getValue("PatchSheetMappers.kt")).contains(
            "name = this.name?.let { $PATCH_FIELD.Value(it) } ?: $PATCH_FIELD.Unset,",
            "entries = if (this.entries.isPresent) $PATCH_FIELD.Value(dev.buijs.fabrio.mapping.requireDistinct(",
            ".map { it.toCreateEntryCommand() }, ",
        )
    }

    @Test
    fun `a patch converts a plain property when present, and a required field takes no null from its converter`() {
        // when
        val files =
            mappers(
                """"PatchNote": {"type": "object", "required": ["at", "seen"], "properties": {
                  "at": {"type": "string"}, "seen": {"type": "string"}}}""",
                "  Note: {kind: entity, identity: [id], properties: {id: {type: uuid}, at: {type: instant}, " +
                    "seen: {type: instant, nullable: true}}}\n" +
                    "shapes:\n" +
                    "  PatchNote:\n    source: Note\n    command: update\n    strategy: merge-patch\n" +
                    "    properties:\n      at: {role: caller}\n      seen: {role: caller}",
                "- source: api#/components/schemas/PatchNote\n  target: PatchNote\n  direction: toTarget\n" +
                    "  properties:\n" +
                    "    at: {source: at, converter: {toTarget: q.ParseLenient}}\n" +
                    "    seen: {source: seen, converter: {toTarget: q.ParseLenient}}",
            )

        // then
        assertThat(files.getValue("PatchNoteMappers.kt")).contains(
            "at = this.at?.let { $PATCH_FIELD.Value($REQUIRE_MAPPED(q.ParseLenient.convert(it), " +
                "\"PatchNote.at (mapping PatchNote -> UpdateNote, toTarget)\")) } ?: $PATCH_FIELD.Unset,",
            "seen = this.seen?.let { $PATCH_FIELD.Value(q.ParseLenient.convert(it)) } ?: $PATCH_FIELD.Unset,",
        )
    }

    @Test
    fun `identities sent as a list become the set of the command by the duplicate policy, which rejects by default`() {
        // given
        fun files(
            command: String,
            zones: String,
            policy: String,
        ) = mappers(
            """"SendSheet": {"type": "object", "required": ["zones"], "properties": {
              "zones": {"type": "array", $zones"items": {"type": "string", "format": "uuid"}}}}""",
            "  Zone: {kind: entity, identity: [id], properties: {id: {type: uuid}}}\n" +
                "  Sheet: {kind: entity, identity: [id], properties: {id: {type: uuid}, " +
                "zones: {type: 'set<Zone>', relation: reference}}}\n" +
                "shapes:\n  SendSheet:\n    source: Sheet\n    command: $command\n    properties:\n" +
                "      id: {role: application, provider: newId}\n      zones: {role: caller, as: identity}",
            "- {source: api#/components/schemas/SendSheet, target: SendSheet, direction: toTarget, " +
                "properties: {zones: {source: zones$policy}}}",
        ).getValue("SendSheetMappings.kt")

        // when
        val patch = files("update\n    strategy: merge-patch", "", "")
        val create = files("create", "", "")
        val kept = files("create", "", ", onDuplicate: keepFirst")
        val unique = files("create", "\"uniqueItems\": true, ", "")

        // then
        val located = "\"SendSheet.zones (mapping SendSheet -> UpdateSheet, toTarget)\""
        assertThat(patch).contains(
            "source.zones?.let { $PATCH_FIELD.Value($REQUIRE_DISTINCT(it, $located)) } ?: $PATCH_FIELD.Unset",
        )
        assertThat(create).contains(
            "$REQUIRE_DISTINCT(checkNotNull(source.zones), \"SendSheet.zones (mapping SendSheet -> " +
                "CreateSheetCommand, toTarget)\")",
        )
        assertThat(kept).contains("checkNotNull(source.zones).toSet()")
        assertThat(unique).contains("checkNotNull(source.zones).toSet()")
    }

    @Test
    fun `a shape maps only toward its command`() {
        // when
        val files =
            mappers(
                """"CreateEntry": {"type": "object", "required": ["label"], "properties": {
                  "label": {"type": "string"}}}""",
                "  Entry: {kind: entity, identity: [id], properties: {id: {type: uuid}, label: {type: string}}}\n" +
                    "shapes:\n" +
                    "  CreateEntry:\n    source: Entry\n    command: create\n    properties:\n" +
                    "      id: {role: application, provider: newId}\n      label: {role: caller}",
                "- {source: api#/components/schemas/CreateEntry, target: CreateEntry, direction: toSource, " +
                    "properties: {label: {source: label}}}",
            )

        // then
        assertThat(files).isEmpty()
    }

    @Test
    fun `a scalar sent as identity is its own identity, so it maps as its value`() {
        // when
        val files =
            mappers(
                """"CreateEntry": {"type": "object", "required": ["label"], "properties": {
                  "label": {"type": "string"}}}""",
                "  Entry: {kind: entity, identity: [id], properties: {id: {type: uuid}, label: {type: string}}}\n" +
                    "shapes:\n" +
                    "  CreateEntry:\n    source: Entry\n    command: create\n    properties:\n" +
                    "      id: {role: application, provider: newId}\n      label: {role: caller, as: identity}",
                "- {source: api#/components/schemas/CreateEntry, target: CreateEntry, direction: toTarget, " +
                    "properties: {label: {source: label}}}",
            )

        // then
        assertThat(files.getValue("CreateEntryMappers.kt"))
            .contains("        label = $REQUIRE_MAPPED(this.label, ")
            .doesNotContain("labelId")
    }

    @Test
    fun `an entity field of value classes in a list holds their values, and needs no converter`() {
        // when
        val files =
            mappers(
                """"Thing": {"type": "object", "required": ["id", "tags"], "properties": {"id": {"type": "string"},
                  "tags": {"type": "array", "items": {"type": "string"}}}}""",
                "  Tag: {kind: value, wraps: string}\n" +
                    "  Thing: {kind: entity, identity: [id], " +
                    "properties: {id: {type: string}, tags: {type: list<Tag>}}}",
                "- {source: api#/components/schemas/Thing, target: Thing, direction: both, " +
                    "properties: {id: {source: id}, tags: {source: tags}}}",
            )

        // then
        assertThat(files.keys).containsExactly("ThingMappers.kt")
        assertThat(files.getValue("ThingMappers.kt"))
            .contains("        tags = source.tags.map { it.value },")
            .doesNotContain("mapping: ")
    }

    @Test
    fun `a schema maps to each type its mappings name, with a mapper of its own per type`() {
        // when
        val files =
            mappers(
                """"Note": {"type": "object", "required": ["text"], "properties": {"text": {"type": "string"}}},
                  "Board": {"type": "object", "required": ["note"], "properties": {
                    "note": {"${'$'}ref": "#/components/schemas/Note"}}}""",
                "  Note: {kind: value, properties: {text: {type: string}}}\n" +
                    "  Memo: {kind: value, properties: {text: {type: string}}}\n" +
                    "  Board: {kind: value, properties: {note: {type: Memo}}}",
                "- {source: api#/components/schemas/Note, target: Note, direction: both, " +
                    "properties: {text: {source: text}}}\n" +
                    "- {source: api#/components/schemas/Note, target: Memo, direction: both, " +
                    "properties: {text: {source: text}}}\n" +
                    "- {source: api#/components/schemas/Board, target: Board, direction: both, " +
                    "properties: {note: {source: note}}}",
            )

        // then
        assertThat(
            files.keys,
        ).containsExactlyInAnyOrder("NoteToNoteMappers.kt", "NoteToMemoMappers.kt", "BoardMappers.kt")
        assertThat(files.getValue("NoteToMemoMappers.kt")).contains(
            "internal fun q.Memo.toNote(): $MODEL.Note {",
            "internal fun $MODEL.Note.toMemo(): q.Memo =",
        )
        assertThat(files.getValue("NoteToNoteMappers.kt")).contains("internal fun $MODEL.Note.toNote(): q.Note =")
        assertThat(files.getValue("BoardMappers.kt")).contains(
            "note = source.note.toNote(),",
            "note = $REQUIRE_MAPPED(this.note, \"Board.note (mapping Board -> Board, toTarget)\").toMemo(),",
        )
    }

    @Test
    fun `a pair that a mapping before it maps already is rejected, also in the other direction`() {
        // given
        directory.resolve("api.json").writeText(
            """{"openapi": "3.1.0", "info": {"title": "test", "version": "1.0.0"}, "paths": {},
              "components": {"schemas": {"Note": {"type": "object", "required": ["text"],
                "properties": {"text": {"type": "string"}}}}}}""",
        )
        val contract = directory.resolve("test.rialto.yaml")
        contract.writeText(
            "rialto: \"1.0.0\"\ninfo: {name: test, version: 1.0.0}\n" +
                "sources:\n  api: {kind: openapi, path: api.json, version: 1.0.0, status: current}\n" +
                "types:\n  Note: {kind: value, properties: {text: {type: string}}}\nmappings:\n" +
                "- {source: api#/components/schemas/Note, target: Note, direction: toTarget, " +
                "properties: {text: {source: text}}}\n" +
                "- {source: Note, target: api#/components/schemas/Note, direction: toTarget, " +
                "properties: {text: {source: text}}}\n",
        )
        val options = FabrioOptions(api = ApiSettings("com.example.api", MODEL), domainPackage = "q")

        // when
        val result =
            Pipeline(
                passes = listOf(MapperPass(options)),
                emitters = listOf(MapperEmitter),
            ).run(validContract(contract))

        // then
        assertThat(result.diagnostics.map { "${it.id} ${it.message} ${it.location?.pointer}" }).containsExactly(
            "RIALTO-G008 'Note' and 'Note' are mapped already: one mapping maps a pair, in one or both directions " +
                "/mappings/1",
        )
    }

    @Test
    fun `an element that can fail is reported with its index, and a list of elements that cannot is as it is`() {
        // when
        val files =
            mappers(
                """"Grid": {"type": "object", "required": ["cells", "names"], "properties": {
                  "cells": {"type": "array", "items": {"type": "integer"}},
                  "names": {"type": "array", "items": {"type": "string"}}}}""",
                "  Grid: {kind: value, properties: {cells: {type: 'list<int32>'}, names: {type: 'list<string>'}}}",
                "- {source: api#/components/schemas/Grid, target: Grid, direction: both, " +
                    "properties: {cells: {source: cells}, names: {source: names}}}",
            )

        // then
        assertThat(files.getValue("GridMappers.kt")).contains(
            // Toward the domain a Long can be out of range for an Int: the element that is fails with its index.
            ".mapIndexed { index, it -> $CONVERTERS.longToInt(it, " +
                "\"Grid.cells[\$index] (mapping Grid -> Grid, toTarget)\") },",
            // Toward the wire an Int always fits, and a list of text needs no conversion.
            "cells = source.cells.map { $CONVERTERS.intToLong(it) },",
            "names = $REQUIRE_MAPPED(this.names, \"Grid.names (mapping Grid -> Grid, toTarget)\"),",
        )
    }

    @Test
    fun `a mapping of one direction names the converter of that direction only`() {
        // when
        val files =
            mappers(
                """"Stamp": {"type": "object", "required": ["at"], "properties": {"at": {"type": "string"}}}""",
                "  Stamp: {kind: value, properties: {at: {type: instant}}}",
                "- source: api#/components/schemas/Stamp\n  target: Stamp\n  direction: toTarget\n" +
                    "  properties:\n    at: {source: at, converter: {toTarget: q.Parse}}",
            )

        // then
        val mappers = files.getValue("StampMappers.kt")
        assertThat(mappers).contains("at = $REQUIRE_MAPPED(this.at?.let { q.Parse.convert(it) }, ")
        assertThat(mappers).doesNotContain("internal fun q.Stamp.toStamp()")
    }

    @Test
    fun `a converter skips null unless it declares nulls pass, and converts a collection whole by its scope`() {
        // when
        val files =
            mappers(
                """"Stamp": {"type": "object", "required": ["required", "all", "unique"], "properties": {
                  "skipped": {"type": "string"},
                  "required": {"type": "string"},
                  "passed": {"type": "string"},
                  "all": {"type": "array", "items": {"type": "string"}},
                  "unique": {"type": "array", "uniqueItems": true, "items": {"type": "string"}}}}""",
                "  Stamp: {kind: value, properties: {skipped: {type: instant, nullable: true}, " +
                    "required: {type: instant}, passed: {type: instant, nullable: true}, " +
                    "all: {type: 'list<instant>'}, unique: {type: 'set<instant>'}}}",
                "- source: api#/components/schemas/Stamp\n  target: Stamp\n  direction: both\n" +
                    "  properties:\n" +
                    "    skipped: {source: skipped, converter: {toTarget: q.Parse, toSource: q.Format}}\n" +
                    "    required: {source: required, converter: {toTarget: q.Parse, toSource: q.Format}}\n" +
                    "    passed: {source: passed, " +
                    "converter: {toTarget: q.ParseOrNull, toSource: q.FormatOrNull, nulls: pass}}\n" +
                    "    all: {source: all, converter: {toTarget: q.ParseAll, toSource: q.FormatAll, scope: whole}}\n" +
                    "    unique: {source: unique, converter: {toTarget: q.ParseSet, toSource: q.FormatSet, scope: whole}}",
            )

        // then
        fun located(
            property: String,
            direction: String,
        ) = "\"Stamp.$property (mapping Stamp -> Stamp, $direction)\""
        assertThat(files.getValue("StampMappers.kt")).contains(
            // Without `nulls`, null stays null and the converter is not called (`skip`).
            "skipped = this.skipped.orElse(null)?.let { q.Parse.convert(it) },",
            "skipped = dev.buijs.fabrio.http.wire.Presence.NonNull.of(source.skipped?.let { q.Format.convert(it) }),",
            // Toward a required target a null, before or after the converter, fails (M3.2).
            "required = $REQUIRE_MAPPED(this.required?.let { q.Parse.convert(it) }, ${located(
                "required",
                "toTarget",
            )}),",
            "required = $REQUIRE_MAPPED(q.Format.convert(source.required), ${located("required", "toDto")}),",
            // `nulls: pass` calls the converter with null.
            "passed = q.ParseOrNull.convert(this.passed.orElse(null)),",
            "passed = dev.buijs.fabrio.http.wire.Presence.NonNull.of(q.FormatOrNull.convert(source.passed)),",
            // `scope: whole` calls the converter once, with the list or the set.
            "all = $REQUIRE_MAPPED(this.all?.let { q.ParseAll.convert(it) }, ${located("all", "toTarget")}),",
            "all = $REQUIRE_MAPPED(q.FormatAll.convert(source.all), ${located("all", "toDto")}),",
            "unique = $REQUIRE_MAPPED(this.unique?.let { q.ParseSet.convert(it) }, ${located("unique", "toTarget")}),",
            "unique = $REQUIRE_MAPPED(q.FormatSet.convert(source.unique), ${located("unique", "toDto")}),",
        )
    }

    @Test
    fun `an element that may be null stays null toward one that may, and fails with its index toward one that may not`() {
        // when
        val files =
            mappers(
                """
                  "Order": {"type": "object", "required": ["lines", "ids", "tags"], "properties": {
                    "lines": {"type": "array", "items": {"anyOf": [{"${'$'}ref": "#/components/schemas/Line"}, {"type": "null"}]}},
                    "ids": {"type": "array", "items": {"type": ["string", "null"], "format": "uuid"}},
                    "tags": {"type": "array", "items": {"type": ["string", "null"]}}}},
                  "Line": {"type": "object", "required": ["qty"], "properties": {"qty": {"type": "integer", "format": "int32"}}}
                """,
                "  Line: {kind: value, properties: {qty: {type: int32}}}\n" +
                    "  Order: {kind: value, properties: {lines: {type: 'list<Line?>'}, ids: {type: 'list<uuid?>'}, " +
                    "tags: {type: 'list<string>'}}}",
                "- {source: api#/components/schemas/Order, target: Order, direction: both, " +
                    "properties: {lines: {source: lines}, ids: {source: ids}, tags: {source: tags}}}\n" +
                    "- {source: api#/components/schemas/Line, target: Line, direction: both, " +
                    "properties: {qty: {source: qty}}}",
            )

        // then
        assertThat(files.getValue("OrderMappers.kt")).contains(
            "lines = source.lines.map { it?.let { it.toLine() } },",
            "ids = source.ids,",
            "tags = source.tags,",
            ".map { it?.let { it.toLine() } },",
            "ids = $REQUIRE_MAPPED(this.ids, \"Order.ids (mapping Order -> Order, toTarget)\"),",
            ".mapIndexed { index, it -> $REQUIRE_MAPPED(it, \"Order.tags[\$index] (mapping Order -> Order, toTarget)\") },",
        )
    }

    @Test
    fun `an element that may be null passes to a converter with nulls pass, skips it otherwise, and is required toward one that may not`() {
        // when
        val files =
            mappers(
                """"Stamps": {"type": "object", "required": ["at", "on", "counts"], "properties": {
                  "at": {"type": "array", "items": {"type": ["string", "null"]}},
                  "on": {"type": "array", "items": {"type": ["string", "null"]}},
                  "counts": {"type": "array", "items": {"type": ["integer", "null"]}}}}""",
                "  Stamps: {kind: value, properties: {at: {type: 'list<instant?>'}, on: {type: 'list<instant?>'}, " +
                    "counts: {type: 'list<int32>'}}}",
                "- source: api#/components/schemas/Stamps\n  target: Stamps\n  direction: both\n" +
                    "  properties:\n    at:\n      source: at\n" +
                    "      converter: {toTarget: q.Parse, toSource: q.Format, nulls: pass, scope: element}\n" +
                    "    counts: {source: counts}\n    on:\n      source: on\n" +
                    "      converter: {toTarget: q.Parse, toSource: q.Format, scope: element}",
            )

        // then
        val at = "\"Stamps.counts[\$index] (mapping Stamps -> Stamps, toTarget)\""
        assertThat(files.getValue("StampsMappers.kt")).contains(
            // A converter with nulls pass takes the null, and toward an element that may be null gives one (M3.9).
            "at = source.at.map { q.Format.convert(it) },",
            ".map { q.Parse.convert(it) },",
            "on = source.on.map { it?.let { q.Format.convert(it) } },",
            ".map { it?.let { q.Parse.convert(it) } },",
            ".mapIndexed { index, it -> $REQUIRE_MAPPED(it, $at).let { $CONVERTERS.longToInt(it, $at) } },",
        )
    }

    @Test
    fun `a map maps value by value and key by key through its string form, a failure naming the key`() {
        // when
        val files =
            mappers(
                """"Tally": {"type": "object", "required": ["byColour", "byId", "byDay", "byCount", "byName", "lines"],
                  "properties": {
                  "byColour": {"type": "object", "additionalProperties": {"type": "integer"}},
                  "byId": {"type": "object", "additionalProperties": {"type": "string"}},
                  "byDay": {"type": "object", "additionalProperties": {"type": ["string", "null"]}},
                  "byCount": {"type": "object", "additionalProperties": {"type": "string"}},
                  "byName": {"type": "object", "additionalProperties": {"type": "string"}},
                  "lines": {"type": "object", "additionalProperties": {"${'$'}ref": "#/components/schemas/Line"}}}},
                  "Line": {"type": "object", "required": ["qty"], "properties": {"qty": {"type": "integer", "format": "int32"}}}""",
                "  Colour: {kind: enum, members: [red, blue]}\n" +
                    "  Line: {kind: value, properties: {qty: {type: int32}}}\n" +
                    "  Tally: {kind: value, properties: {byColour: {type: 'map<Colour, int32>'}, " +
                    "byId: {type: 'map<uuid, string>'}, byDay: {type: 'map<date, string?>'}, " +
                    "byCount: {type: 'map<int32, string>'}, byName: {type: 'map<string, string>'}, " +
                    "lines: {type: 'map<string, Line>'}}}",
                "- source: api#/components/schemas/Tally\n  target: Tally\n  direction: both\n" +
                    "  properties:\n    byColour: {source: byColour}\n    byId: {source: byId}\n" +
                    "    byDay: {source: byDay}\n" +
                    "    byCount: {source: byCount, onDuplicate: keepFirst}\n    byName: {source: byName}\n" +
                    "    lines: {source: lines}\n" +
                    "- {source: api#/components/schemas/Line, target: Line, direction: both, " +
                    "properties: {qty: {source: qty}}}",
            )

        // then
        fun at(name: String) = "\"Tally.$name[\$key] (mapping Tally -> Tally, toTarget)\""
        val whole = "\"Tally.byColour (mapping Tally -> Tally, toTarget)\""
        assertThat(files.getValue("TallyMappers.kt")).contains(
            // Toward the wire distinct keys stay distinct.
            "byColour = source.byColour.entries.associate { (key, it) -> " +
                "when (key.name) { \"Red\" -> \"red\"; \"Blue\" -> \"blue\"; else -> " +
                "throw dev.buijs.fabrio.mapping.MappingException(" +
                "\"Tally.byColour[\$key] (mapping Tally -> Tally, toDto): " +
                "unknown enum member\") } to $CONVERTERS.intToLong(it) },",
            "byId = source.byId.entries.associate { (key, it) -> $CONVERTERS.uuidToString(key) to it },",
            "byName = source.byName,",
            "lines = source.lines.mapValues { (key, it) -> it.toLine() },",
            // Toward the domain two wire keys of one domain key are rejected, unless the mapping keeps the first.
            "$REQUIRE_DISTINCT_KEYS($REQUIRE_MAPPED(this.byColour, $whole).entries.map { (key, it) -> " +
                "when (key) { \"red\" -> q.Colour.Red; \"blue\" -> q.Colour.Blue; else -> " +
                "throw dev.buijs.fabrio.mapping.MappingException(" +
                "\"Tally.byColour[\$key] (mapping Tally -> Tally, toTarget): " +
                "unknown enum member\") } to $CONVERTERS.longToInt(it, ${at("byColour")}) }, $whole)",
            ".entries.map { (key, it) -> $CONVERTERS.stringToUuid(key, ${at("byId")}) to it }",
            ".entries.map { (key, it) -> $CONVERTERS.stringToLocalDate(key, ${at("byDay")}) to it }",
            ".entries.map { (key, it) -> $CONVERTERS.stringToInt(key, ${at(
                "byCount",
            )}) to it }.distinctBy { it.first }.toMap()",
            "byName = $REQUIRE_MAPPED(this.byName, \"Tally.byName (mapping Tally -> Tally, toTarget)\"),",
            ".mapValues { (key, it) -> it.toLine() },",
        )
    }
}
