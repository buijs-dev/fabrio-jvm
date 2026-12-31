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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Tests how a mapper of a contract-first build converts a union by its variants. */
class MapperUnionTest : MapperFixture() {
    @Test
    fun `a variant without properties is an object, and gives its discriminator as a constant toward the wire`() {
        // when
        val files =
            mappers(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                    "box": "#/components/schemas/Box"}}},
                  "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
                  "Box": {"type": "object", "required": ["kind", "size"], "properties": {"kind": {"type": "string"},
                    "size": {"type": "integer"}}}""",
                "  Dot: {kind: value, properties: {}}\n  Box: {kind: value, properties: {size: {type: int32}}}\n" +
                    "  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}",
                "- source: api#/components/schemas/Shape\n  target: Shape\n  direction: both\n" +
                    "  variants: {dot: dot, box: box}\n" +
                    "- {source: api#/components/schemas/Dot, target: Dot, direction: both}\n" +
                    "- {source: api#/components/schemas/Box, target: Box, direction: both, " +
                    "properties: {size: {source: size}}}",
            )

        // then
        assertThat(files.getValue("DotMappers.kt")).contains(
            "kind = \"dot\",",
            "internal fun $MODEL.Dot.toDot(): q.Dot =\n    q.Dot\n",
        )
        assertThat(files.getValue("BoxMappers.kt")).contains("kind = \"box\",").doesNotContain("kind = this")
        assertThat(files.getValue("ShapeMappers.kt")).contains(
            "is $MODEL.Dot -> q.Dot\n",
            // A variant without properties maps through its own mapper, which sets its discriminator.
            "is q.Dot -> this.toDot()\n",
            "is q.Box -> this.toBox()\n",
        )
    }

    @Test
    fun `a union as the source maps toward the schema its wire value names, also without a discriminator mapping`() {
        // when
        val files =
            mappers(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind"}},""" + DOT_BOX,
                SHAPE,
                "- source: Shape\n  target: api#/components/schemas/Shape\n  direction: toTarget\n" +
                    "  variants: {dot: Dot, box: Box}\n" +
                    "- {source: Box, target: api#/components/schemas/Box, direction: toTarget, " +
                    "properties: {size: {source: size}}}\n" +
                    "- {source: Dot, target: api#/components/schemas/Dot, direction: toTarget}",
            )

        // then
        assertThat(files.keys).containsExactly("BoxMappers.kt", "DotMappers.kt", "ShapeMappers.kt")
        assertThat(files.getValue("BoxMappers.kt")).contains("kind = \"Box\",")
        assertThat(files.getValue("ShapeMappers.kt")).contains(
            "fun q.Shape.toShape(): $MODEL.Shape =",
            // A variant without properties maps through its own mapper, which sets its discriminator.
            "is q.Dot -> this.toDot()\n",
            "is q.Box -> this.toBox()\n",
        )
    }

    @Test
    fun `toward the domain only, a variant without a wire value is never made, so it has no branch`() {
        // when
        val files =
            mappers(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind", "mapping": {"box": "#/components/schemas/Box"}}},""" +
                    DOT_BOX,
                SHAPE,
                "- source: api#/components/schemas/Shape\n  target: Shape\n  direction: toTarget\n" +
                    "  variants: {box: box}\n" +
                    "- {source: api#/components/schemas/Box, target: Box, direction: toTarget, " +
                    "properties: {size: {source: size}}}",
            )

        // then
        assertThat(files.getValue("ShapeMappers.kt"))
            .contains("is $MODEL.Box -> this.toBox()\n")
            .doesNotContain("Dot")
    }

    @Test
    fun `a union of entities maps only toward the wire`() {
        // when
        val files =
            mappers(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                    "box": "#/components/schemas/Box"}}},
                  "Dot": {"type": "object", "required": ["kind", "id"], "properties": {"kind": {"type": "string"},
                    "id": {"type": "string"}}},
                  "Box": {"type": "object", "required": ["kind", "id"], "properties": {"kind": {"type": "string"},
                    "id": {"type": "string"}}}""",
                "  Dot: {kind: entity, identity: [id], properties: {id: {type: string}}}\n" +
                    "  Box: {kind: entity, identity: [id], properties: {id: {type: string}}}\n" +
                    "  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}",
                "- source: api#/components/schemas/Shape\n  target: Shape\n  direction: both\n" +
                    "  variants: {dot: dot, box: box}\n" +
                    "- {source: api#/components/schemas/Dot, target: Dot, direction: both, " +
                    "properties: {id: {source: id}}}\n" +
                    "- {source: api#/components/schemas/Box, target: Box, direction: both, " +
                    "properties: {id: {source: id}}}",
            )

        // then
        assertThat(files.getValue("ShapeMappers.kt"))
            .contains("fun q.Shape.toShape(): $MODEL.Shape =", "is q.Dot -> this.toDot()\n")
            .doesNotContain("fun $MODEL.Shape.toShape()")
    }

    @Test
    fun `a union nested in a mapped type maps through the mapping of the union`() {
        // when
        val result =
            run(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                    "box": "#/components/schemas/Box"}}},
                  "Holder": {"type": "object", "required": ["shape"], "properties": {
                    "shape": {"${'$'}ref": "#/components/schemas/Shape"}}},""" + DOT_BOX,
                SHAPE + "\n  Holder: {kind: value, properties: {shape: {type: Shape}}}",
                "- {source: api#/components/schemas/Holder, target: Holder, direction: toTarget, " +
                    "properties: {shape: {source: shape}}}\n" +
                    "- {source: api#/components/schemas/Shape, target: Shape, direction: toTarget, " +
                    "variants: {dot: dot, box: box}}\n" +
                    "- {source: api#/components/schemas/Dot, target: Dot, direction: toTarget}\n" +
                    "- {source: api#/components/schemas/Box, target: Box, direction: toTarget, " +
                    "properties: {size: {source: size}}}",
            )

        // then
        assertThat(result.diagnostics).isEmpty()
        assertThat(result.files.single { it.path.endsWith("/HolderMappers.kt") }.content)
            .contains(
                "shape = $REQUIRE_MAPPED(this.shape, \"Holder.shape (mapping Holder -> Holder, toTarget)\").toShape(),",
            )
    }

    @Test
    fun `a union of entities maps toward the wire only, also as the property of a value`() {
        // when
        val result =
            run(
                """"Cat": {"type": "object", "required": ["id", "kind"], "properties": {
                    "id": {"type": "string", "format": "uuid"}, "kind": {"type": "string"}}},
                  "Dog": {"type": "object", "required": ["id", "kind"], "properties": {
                    "id": {"type": "string", "format": "uuid"}, "kind": {"type": "string"}}},
                  "Pet": {"oneOf": [{"${'$'}ref": "#/components/schemas/Cat"}, {"${'$'}ref": "#/components/schemas/Dog"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"cat": "#/components/schemas/Cat",
                      "dog": "#/components/schemas/Dog"}}},
                  "Holder": {"type": "object", "required": ["pet"], "properties": {
                    "pet": {"${'$'}ref": "#/components/schemas/Pet"}}}""",
                "  Cat: {kind: entity, identity: [id], properties: {id: {type: uuid}}}\n" +
                    "  Dog: {kind: entity, identity: [id], properties: {id: {type: uuid}}}\n" +
                    "  Pet: {kind: union, discriminator: kind, variants: {cat: Cat, dog: Dog}}\n" +
                    "  Holder: {kind: value, properties: {pet: {type: Pet}}}",
                "- {source: api#/components/schemas/Holder, target: Holder, direction: both, " +
                    "properties: {pet: {source: pet}}}\n" +
                    "- {source: api#/components/schemas/Pet, target: Pet, direction: both, " +
                    "variants: {cat: cat, dog: dog}}\n" +
                    "- {source: api#/components/schemas/Cat, target: Cat, direction: both, " +
                    "properties: {id: {source: id}}}\n" +
                    "- {source: api#/components/schemas/Dog, target: Dog, direction: both, " +
                    "properties: {id: {source: id}}}",
            )

        // then
        assertThat(result.diagnostics.map { "${it.id} ${it.message} ${it.location?.pointer}" }).containsExactly(
            "RIALTO-G010 Holder.pet (mapping Holder -> Holder, toTarget) holds the model Pet, which Fabrio does " +
                "not map with q.Pet toward the domain yet /mappings/0",
        )
    }

    @Test
    fun `a union of entities toward the domain only maps nothing, as an entity does`() {
        // when
        val files =
            mappers(
                """"Cat": {"type": "object", "required": ["id", "kind"], "properties": {
                    "id": {"type": "string", "format": "uuid"}, "kind": {"type": "string"}}},
                  "Dog": {"type": "object", "required": ["id", "kind"], "properties": {
                    "id": {"type": "string", "format": "uuid"}, "kind": {"type": "string"}}},
                  "Pet": {"oneOf": [{"${'$'}ref": "#/components/schemas/Cat"}, {"${'$'}ref": "#/components/schemas/Dog"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"cat": "#/components/schemas/Cat",
                      "dog": "#/components/schemas/Dog"}}}""",
                "  Cat: {kind: entity, identity: [id], properties: {id: {type: uuid}}}\n" +
                    "  Dog: {kind: entity, identity: [id], properties: {id: {type: uuid}}}\n" +
                    "  Pet: {kind: union, discriminator: kind, variants: {cat: Cat, dog: Dog}}",
                "- {source: api#/components/schemas/Pet, target: Pet, direction: toTarget, " +
                    "variants: {cat: cat, dog: dog}}\n" +
                    "- {source: api#/components/schemas/Cat, target: Cat, direction: toTarget, " +
                    "properties: {id: {source: id}}}\n" +
                    "- {source: api#/components/schemas/Dog, target: Dog, direction: toTarget, " +
                    "properties: {id: {source: id}}}",
            )

        // then
        assertThat(files).isEmpty()
    }

    @Test
    fun `a union property that the contract marks custom is the application's to map, without the union's mapping`() {
        // when
        val files =
            mappers(
                """"Holder": {"type": "object", "properties": {"shape": {"${'$'}ref": "#/components/schemas/Shape"}}},
                  "Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                    "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                      "box": "#/components/schemas/Box"}}},""" + DOT_BOX,
                SHAPE + "\n  Holder: {kind: value, properties: {shape: {type: Shape, nullable: true}}}",
                "- {source: api#/components/schemas/Holder, target: Holder, direction: toTarget, " +
                    "properties: {shape: {custom: true}}}",
            )

        // then
        assertThat(files.getValue("HolderMappers.kt"))
            .contains("fun shapeToTarget(source: $MODEL.Holder): q.Shape?")
            .doesNotContain("toShape")
    }

    @Test
    fun `a union whose variant has custom mappings takes the interface of the variant, and passes it on`() {
        // when
        val files =
            mappers(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                    "box": "#/components/schemas/Box"}}},
                  "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
                  "Box": {"type": "object", "required": ["kind", "size"], "properties": {"kind": {"type": "string"},
                    "size": {"type": "integer"}}},
                  "Holder": {"type": "object", "required": ["shape"], "properties": {
                    "shape": {"${'$'}ref": "#/components/schemas/Shape"}}}""",
                "  Dot: {kind: value, properties: {}}\n  Box: {kind: value, properties: {size: {type: int32}}}\n" +
                    "  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}\n" +
                    "  Holder: {kind: value, properties: {shape: {type: Shape}}}",
                "- source: api#/components/schemas/Shape\n  target: Shape\n  direction: both\n" +
                    "  variants: {dot: dot, box: box}\n" +
                    "- {source: api#/components/schemas/Dot, target: Dot, direction: both}\n" +
                    "- source: api#/components/schemas/Box\n  target: Box\n  direction: both\n" +
                    "  properties:\n    size: {custom: true}\n" +
                    "- {source: api#/components/schemas/Holder, target: Holder, direction: both, " +
                    "properties: {shape: {source: shape}}}",
            )

        // then
        val union = "com.example.api.model.mapper.ShapeMapping"
        assertThat(files.getValue("ShapeMappers.kt")).contains(
            "internal interface ShapeMapping : com.example.api.model.mapper.BoxMapping\n",
            "internal fun $MODEL.Shape.toShape(mapping: $union): q.Shape =",
            "is $MODEL.Box -> this.toBox(mapping)\n",
            "internal fun q.Shape.toShape(mapping: $union): $MODEL.Shape =",
            "is q.Dot -> this.toDot()\n",
            "is q.Box -> this.toBox(mapping)\n",
        )
        assertThat(files.getValue("HolderMappers.kt")).contains(
            "internal interface HolderMapping : $union {",
            "shape = source.shape.toShape(mapping),",
        )
        assertThat(files.getValue("ShapeMappings.kt")).contains(
            "    private val boxMappings: BoxMappings,",
            "    : $union, com.example.api.model.mapper.BoxMapping by boxMappings {",
        )
        assertThat(files.getValue("HolderMappings.kt")).contains("$union by shapeMappings")
    }

    @Test
    fun `a union mapped twice to one schema is RIALTO-G008`() {
        // when
        val result =
            run(
                """"Shape": {"oneOf": [{"${'$'}ref": "#/components/schemas/Dot"}, {"${'$'}ref": "#/components/schemas/Box"}],
                  "discriminator": {"propertyName": "kind", "mapping": {"dot": "#/components/schemas/Dot",
                    "box": "#/components/schemas/Box"}}},
                  "Dot": {"type": "object", "required": ["kind"], "properties": {"kind": {"type": "string"}}},
                  "Box": {"type": "object", "required": ["kind", "size"], "properties": {"kind": {"type": "string"},
                    "size": {"type": "integer"}}},
                  "Holder": {"type": "object", "required": ["shape"], "properties": {
                    "shape": {"${'$'}ref": "#/components/schemas/Shape"}}}""",
                "  Dot: {kind: value, properties: {}}\n  Box: {kind: value, properties: {size: {type: int32}}}\n" +
                    "  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}",
                "- source: api#/components/schemas/Shape\n  target: Shape\n  direction: toTarget\n" +
                    "  variants: {dot: dot, box: box}\n" +
                    "- source: Shape\n  target: api#/components/schemas/Shape\n  direction: toTarget\n" +
                    "  variants: {dot: dot, box: box}\n" +
                    "- {source: api#/components/schemas/Dot, target: Dot, direction: both}\n" +
                    "- {source: api#/components/schemas/Box, target: Box, direction: both, " +
                    "properties: {size: {source: size}}}",
            )

        // then
        assertThat(
            result.diagnostics.map { it.id to it.location?.pointer },
        ).containsExactly("RIALTO-G008" to "/mappings/1")
    }
}
