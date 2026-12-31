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
package dev.buijs.fabrio.codegen.compile

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Tests that the fields of a command get converted wire values, as those of a value object do (M3.1, L1). */
class CommandMappingTest : CompileFixture() {
    @Test
    fun `a reference holds the identity of the entity, also in a list, a value class and toward the wire`() {
        // when
        val outcomes =
            outcomes(
                """"Sheet": {"type": "object", "required": ["zone", "zones", "depot", "byName"], "properties": {
                  "zone": {"type": "string", "format": "uuid"},
                  "zones": {"type": "array", "items": {"type": "string"}},
                  "depot": {"type": "string"},
                  "byName": {"type": "object", "additionalProperties": {"type": ["string", "null"]}}}}""",
                """
                types:
                  Zone: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
                  DepotId: {kind: value, wraps: string}
                  Depot: {kind: entity, identity: [id], properties: {id: {type: DepotId}}}
                  Sheet:
                    kind: value
                    properties:
                      zone: {type: Zone, relation: reference}
                      zones: {type: "list<Zone>", relation: reference}
                      depot: {type: Depot, relation: reference}
                      byName: {type: "map<string, Zone?>", relation: reference}
                mappings:
                  - source: api#/components/schemas/Sheet
                    target: Sheet
                    direction: both
                    properties:
                      zone: {source: zone}
                      zones: {source: zones}
                      depot: {source: depot}
                      byName: {source: byName}
                """,
                listOf(
                    "api.model.Sheet($ID, listOf(\"$UUID\"), \"d\", mapOf(\"a\" to \"$UUID\", \"b\" to null)).toSheet()",
                    "api.model.Sheet($ID, listOf(\"$UUID\"), \"d\", mapOf(\"a\" to \"$UUID\", \"b\" to null)).toSheet().toSheet()",
                    "api.model.Sheet($ID, listOf(\"no\"), \"d\", mapOf(\"a\" to \"$UUID\", \"b\" to null)).toSheet()",
                ),
            )

        // then
        assertThat(outcomes).containsExactly(
            "Sheet(zone=$UUID, zones=[$UUID], depot=DepotId(value=d), byName={a=$UUID, b=null})",
            "Sheet(zone=$UUID, zones=[$UUID], depot=d, byName={a=$UUID, b=null})",
            "MappingException: Sheet.zones[0] (mapping Sheet -> Sheet, toTarget)",
        )
    }

    @Test
    fun `a replace converts each value, and reports a required one that is missing`() {
        // when
        val outcomes =
            outcomes(
                PUT_THING_SCHEMAS,
                PUT_THING_SECTIONS,
                listOf(
                    put("5L", "of(q.now)"),
                    put("5L", "absent()"),
                    put("5_000_000_000L", "absent()"),
                    put("null", "absent()"),
                ),
                authored = PUT_THING_AUTHORED,
            )

        // then
        fun thing(seen: String) =
            "UpdateThing(count=Value(value=5), status=Value(value=Draft), at=Value(value=2026-01-02T03:04:05Z), " +
                "addr=Value(value=Addr(city=x!)), addrs=Value(value=[Addr(city=y!)]), code=Value(value=c), " +
                "seen=Value(value=$seen))"
        assertThat(outcomes).containsExactly(
            thing("2026-01-02T03:04:05Z"),
            thing("null"),
            "MappingException: PutThing.count (mapping PutThing -> UpdateThing, toTarget)",
            "ValidationException: Invalid value: count: required",
        )
    }

    @Test
    fun `a replace reports a required value that may be left out, unless a converter takes the null`() {
        // when
        val outcomes =
            outcomes(
                """"PutNote": {"type": "object", "properties": {
                  "title": {"type": "string"}, "body": {"type": "string"}}}""",
                """
                types:
                  Note:
                    kind: entity
                    identity: [id]
                    properties: {id: {type: uuid}, title: {type: string}, body: {type: string}}
                shapes:
                  PutNote:
                    source: Note
                    command: update
                    strategy: replace
                    properties: {title: {role: caller}, body: {role: caller}}
                mappings:
                  - source: api#/components/schemas/PutNote
                    target: PutNote
                    direction: toTarget
                    properties:
                      title: {source: title}
                      body: {source: body, converter: {toTarget: q.OrEmpty, nulls: pass}}
                """,
                listOf(
                    "api.model.PutNote(Presence.of(\"t\")).toUpdateNote(q.PutNoteMappings())",
                    "api.model.PutNote(Presence.of(\"t\"), Presence.of(\"b\")).toUpdateNote(q.PutNoteMappings())",
                    "api.model.PutNote().toUpdateNote(q.PutNoteMappings())",
                ),
                authored =
                    """
                    object OrEmpty { fun convert(value: String?): String = value ?: "empty" }

                    data class UpdateNote(
                        val title: dev.buijs.fabrio.entity.core.api.PatchField<String>,
                        val body: dev.buijs.fabrio.entity.core.api.PatchField<String>,
                    )
                    """.trimIndent(),
            )

        // then
        assertThat(outcomes).containsExactly(
            "UpdateNote(title=Value(value=t), body=Value(value=empty))",
            "UpdateNote(title=Value(value=t), body=Value(value=b))",
            "ValidationException: Invalid value: title: required",
        )
    }

    @Test
    fun `a list of identities converts, when it is optional, text or in a patch`() {
        // when
        val outcomes =
            outcomes(
                SHEETS_SCHEMAS,
                SHEETS_SECTIONS,
                listOf(
                    "api.model.CreateSheet($IDS, $TAGS).toCreateSheetCommand(q.CreateSheetMappings())",
                    "api.model.CreateSheet($IDS).toCreateSheetCommand(q.CreateSheetMappings())",
                    "api.model.PatchSheet($IDS, $TAGS).toUpdateSheet(q.PatchSheetMappings())",
                    "api.model.PatchSheet().toUpdateSheet(q.PatchSheetMappings())",
                    "api.model.PatchSheet(listOf(\"no\")).toUpdateSheet(q.PatchSheetMappings())",
                ),
                authored = SHEETS_AUTHORED,
            )

        // then
        assertThat(outcomes).containsExactly(
            "CreateSheetCommand(fixed=[$UUID], tags=[$UUID], zones=null)",
            "MappingException: CreateSheet.tags (mapping CreateSheet -> CreateSheetCommand, toTarget)",
            "UpdateSheet(fixed=Value(value=[$UUID]), tags=Value(value=[$UUID]), zones=Unset)",
            "UpdateSheet(fixed=Unset, tags=Unset, zones=Unset)",
            "MappingException: PatchSheet.fixed[0] (mapping PatchSheet -> UpdateSheet, toTarget)",
        )
    }

    @Test
    fun `a property sent as identity keeps the source, converter and custom mapping of its entry`() {
        // when
        val outcomes =
            outcomes(
                OWN_SHEET_SCHEMAS,
                OWN_SHEET_SECTIONS,
                listOf(
                    "api.model.CreateSheet($ID, \"d\", \"b\")" +
                        ".toCreateSheetCommand(q.CreateSheetMappings(q.Custom))",
                ),
                authored = OWN_SHEET_AUTHORED,
            )

        // then
        assertThat(outcomes).containsExactly("CreateSheetCommand(zoneId=$UUID, depotId=D, bayId=own b)")
    }

    @Test
    fun `a field the schema lacks is null when it may be, stays unset in a patch, and is rejected otherwise`() {
        // given
        fun sections(
            command: String,
            nullable: Boolean,
        ) = """
            types:
              Thing:
                kind: entity
                identity: [id]
                properties: {id: {type: uuid}, name: {type: string}, note: {type: string, nullable: $nullable}}
            shapes:
              SendThing:
                source: Thing
                command: $command
                properties:
                  ${if (command == "create") "id: {role: application, provider: newId}" else "name: {role: caller}"}
                  ${if (command == "create") "name: {role: caller}" else "note: {role: caller}"}
                  ${if (command == "create") "note: {role: caller}" else ""}
            mappings:
              - source: api#/components/schemas/SendThing
                target: SendThing
                direction: toTarget
                properties:
                  name: {source: name}
                ignore: [note]
            """
        val patch = "update\n                strategy: merge-patch"
        val replace = "update\n                strategy: replace"

        // when
        val create =
            outcomes(
                NAMED,
                sections("create", nullable = true),
                listOf("api.model.SendThing(\"n\").toCreateThingCommand()"),
                authored = "data class CreateThingCommand(val name: String, val note: String?)",
            )
        val patched =
            outcomes(
                NAMED,
                sections(patch, nullable = false),
                listOf("api.model.SendThing(\"n\").toUpdateThing()"),
                authored =
                    """
                    data class UpdateThing(
                        val name: dev.buijs.fabrio.entity.core.api.PatchField<String>,
                        val note: dev.buijs.fabrio.entity.core.api.PatchField<String> =
                            dev.buijs.fabrio.entity.core.api.PatchField.Unset,
                    )
                    """.trimIndent(),
            )

        // then
        assertThat(create).containsExactly("CreateThingCommand(name=n, note=null)")
        assertThat(patched).containsExactly("UpdateThing(name=Value(value=n), note=Unset)")
        assertThat(rejections(NAMED, sections("create", nullable = false))).containsExactly(
            "RIALTO-G009 Mapping api#/components/schemas/SendThing to SendThing gives `note` of CreateThingCommand " +
                "no value: the mapping names no property of the schema for it (M2.1) /mappings/0",
        )
        assertThat(rejections(NAMED, sections(replace, nullable = true))).containsExactly(
            "RIALTO-G009 Mapping api#/components/schemas/SendThing to SendThing gives `note` of UpdateThing no " +
                "value: the mapping names no property of the schema for it (M2.1) /mappings/0",
        )
    }

    private fun put(
        count: String,
        seen: String,
    ) = "api.model.PutThing($count, api.model.PutThing.StatusEnum.D_1, q.now, api.model.Addr(\"x\"), " +
        "listOf(api.model.Addr(\"y\")), \" c \", Presence.$seen).toUpdateThing(q.mappings)"

    private companion object {
        const val UUID = "00000000-0000-0000-0000-000000000001"
        const val ID = "java.util.UUID.fromString(\"$UUID\")"
        const val IDS = "listOf(\"$UUID\")"
        const val TAGS = "Presence.of($IDS)"

        const val NAMED = """"SendThing": {"type": "object", "required": ["name"], "properties": {
              "name": {"type": "string"}}}"""

        val PUT_THING_SCHEMAS =
            """"PutThing": {"type": "object", "required": ["count", "status", "at", "addr", "addrs", "code"],
              "properties": {
                "count": {"type": "integer"}, "status": {"type": "string", "enum": ["d-1", "e"]},
                "at": {"type": "string", "format": "date-time"}, "addr": {"${'$'}ref": "#/components/schemas/Addr"},
                "addrs": {"type": "array", "items": {"${'$'}ref": "#/components/schemas/Addr"}},
                "code": {"type": "string"}, "seen": {"type": ["string", "null"], "format": "date-time"}}},
              "Addr": {"type": "object", "required": ["city"], "properties": {"city": {"type": "string"}}}"""

        const val PUT_THING_SECTIONS =
            """
            types:
              Status: {kind: enum, members: [draft, done]}
              Addr: {kind: value, properties: {city: {type: string}}}
              Thing:
                kind: entity
                identity: [id]
                properties:
                  id: {type: uuid}
                  count: {type: int32}
                  status: {type: Status}
                  at: {type: instant}
                  addr: {type: Addr}
                  addrs: {type: "set<Addr>"}
                  code: {type: string}
                  seen: {type: instant, nullable: true}
            shapes:
              PutThing:
                source: Thing
                command: update
                strategy: replace
                properties:
                  count: {role: caller}
                  status: {role: caller}
                  at: {role: caller}
                  addr: {role: caller}
                  addrs: {role: caller}
                  code: {role: caller}
                  seen: {role: caller}
            mappings:
              - source: api#/components/schemas/PutThing
                target: PutThing
                direction: toTarget
                properties:
                  count: {source: count}
                  status: {source: status, members: {d-1: draft, e: done}}
                  at: {source: at}
                  addr: {source: addr}
                  addrs: {source: addrs}
                  code: {source: code, converter: {toTarget: q.Trim}}
                  seen: {source: seen}
              - {source: api#/components/schemas/Addr, target: Addr, direction: toTarget, properties: {city: {custom: true}}}
            """

        val PUT_THING_AUTHORED =
            """
            object Trim { fun convert(value: String): String? = value.trim() }

            val now: java.time.OffsetDateTime = java.time.OffsetDateTime.parse("2026-01-02T03:04:05Z")

            internal val mappings =
                PutThingMappings(AddrMappings(object : AddrCustomMapping {
                    override fun cityToTarget(source: api.model.Addr) = source.city + "!"
                }))

            data class UpdateThing(
                val count: dev.buijs.fabrio.entity.core.api.PatchField<Int>,
                val status: dev.buijs.fabrio.entity.core.api.PatchField<Status>,
                val at: dev.buijs.fabrio.entity.core.api.PatchField<java.time.Instant>,
                val addr: dev.buijs.fabrio.entity.core.api.PatchField<Addr>,
                val addrs: dev.buijs.fabrio.entity.core.api.PatchField<Set<Addr>>,
                val code: dev.buijs.fabrio.entity.core.api.PatchField<String>,
                val seen: dev.buijs.fabrio.entity.core.api.PatchField<java.time.Instant?>,
            )
            """.trimIndent()

        val SHEETS_SCHEMAS =
            listOf("CreateSheet", "PatchSheet").joinToString { name ->
                """"$name": {"type": "object", "required": ["fixed"], "properties": {
                  "fixed": {"type": "array", "items": {"type": "string"}},
                  "tags": {"type": "array", "items": {"type": "string"}},
                  "zones": {"type": "array", "items": {"type": "string", "format": "uuid"}}}}"""
            }

        const val SHEETS_SECTIONS =
            """
            types:
              Zone: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
              Sheet:
                kind: entity
                identity: [id]
                properties:
                  id: {type: uuid}
                  fixed: {type: "list<Zone>", relation: reference}
                  tags: {type: "set<Zone>", relation: reference}
                  zones: {type: "list<Zone>", relation: reference, nullable: true}
            shapes:
              CreateSheet:
                source: Sheet
                command: create
                properties:
                  id: {role: application, provider: newId}
                  fixed: {role: caller, as: identity}
                  tags: {role: caller, as: identity}
                  zones: {role: caller, as: identity}
              PatchSheet:
                source: Sheet
                command: update
                strategy: merge-patch
                properties:
                  fixed: {role: caller, as: identity}
                  tags: {role: caller, as: identity}
                  zones: {role: caller, as: identity}
            mappings:
              - source: api#/components/schemas/CreateSheet
                target: CreateSheet
                direction: toTarget
                properties:
                  fixed: {source: fixed}
                  tags: {source: tags}
                  zones: {source: zones}
              - source: api#/components/schemas/PatchSheet
                target: PatchSheet
                direction: toTarget
                properties:
                  fixed: {source: fixed}
                  tags: {source: tags}
                  zones: {source: zones}
            """

        val SHEETS_AUTHORED =
            """
            data class CreateSheetCommand(
                val fixed: List<java.util.UUID>,
                val tags: Set<java.util.UUID>,
                val zones: List<java.util.UUID>?,
            )

            data class UpdateSheet(
                val fixed: Patch<List<java.util.UUID>> = Unset,
                val tags: Patch<Set<java.util.UUID>> = Unset,
                val zones: Patch<List<java.util.UUID>?> = Unset,
            )

            typealias Patch<T> = dev.buijs.fabrio.entity.core.api.PatchField<T>
            val Unset = dev.buijs.fabrio.entity.core.api.PatchField.Unset
            """.trimIndent()

        val OWN_SHEET_SCHEMAS =
            """"CreateSheet": {"type": "object", "required": ["zone_ref", "depot", "bay"], "properties": {
              "zone_ref": {"type": "string", "format": "uuid"}, "depot": {"type": "string"},
              "bay": {"type": "string"}}}"""

        const val OWN_SHEET_SECTIONS =
            """
            types:
              Zone: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
              Depot: {kind: entity, identity: [id], properties: {id: {type: string}}}
              Sheet:
                kind: entity
                identity: [id]
                properties:
                  id: {type: uuid}
                  zone: {type: Zone, relation: reference}
                  depot: {type: Depot, relation: reference}
                  bay: {type: Depot, relation: reference}
            shapes:
              CreateSheet:
                source: Sheet
                command: create
                properties:
                  id: {role: application, provider: newId}
                  zone: {role: caller, as: identity}
                  depot: {role: caller, as: identity}
                  bay: {role: caller, as: identity}
            mappings:
              - source: api#/components/schemas/CreateSheet
                target: CreateSheet
                direction: toTarget
                properties:
                  zone: {source: zone_ref}
                  depot: {source: depot, converter: {toTarget: q.Upper}}
                  bay: {custom: true}
            """

        val OWN_SHEET_AUTHORED =
            """
            object Upper { fun convert(value: String): String? = value.uppercase() }

            object Custom : CreateSheetCustomMapping {
                override fun bayIdToTarget(source: api.model.CreateSheet) = "own " + source.bay
            }

            data class CreateSheetCommand(val zoneId: java.util.UUID, val depotId: String, val bayId: String)
            """.trimIndent()
    }
}
