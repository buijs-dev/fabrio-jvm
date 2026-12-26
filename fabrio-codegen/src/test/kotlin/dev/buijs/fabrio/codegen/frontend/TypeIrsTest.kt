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

package dev.buijs.fabrio.codegen.frontend

import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeKind
import dev.buijs.fabrio.codegen.ir.TypeRef
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.Test

/** Tests the types and the shapes of the IR. */
class TypeIrsTest : FrontendFixture() {
    @Test
    fun `type expressions resolve to their structure and the kind of each named type`() {
        // given
        val yaml =
            """
            types:
              Tag: {kind: value, wraps: string}
              Size: {kind: enum, members: [small, large]}
              Item:
                kind: entity
                identity: [id]
                properties:
                  id: {type: uuid}
                  price: {type: 'decimal(8,2)'}
                  tags: {type: 'list<Tag?>'}
                  sizes: {type: set<Size>}
                  stock: {type: 'map<string, Size?>'}
                  byTag: {type: 'map<Tag, int32>'}
                  note: {type: string, nullable: true}
              Choice: {kind: union, discriminator: kind, variants: {tag: Tag}}
            """
        val tagRef = TypeRef.Named("Tag", TypeKind.VALUE)
        val sizeRef = TypeRef.Named("Size", TypeKind.ENUM)

        // when
        val ir = build(yaml)

        // then
        val item = ir.type("Item") as TypeIr.Entity
        val properties = item.properties
        assertThat(properties.mapValues { it.value.type }).containsExactly(
            entry("id", TypeRef.Scalar("uuid")),
            entry("price", TypeRef.Scalar("decimal", 8, 2)),
            entry("tags", TypeRef.ListOf(tagRef, true)),
            entry("sizes", TypeRef.SetOf(sizeRef, false)),
            entry("stock", TypeRef.MapOf(TypeRef.Scalar("string"), sizeRef, true)),
            entry("byTag", TypeRef.MapOf(tagRef, TypeRef.Scalar("int32"), false)),
            entry("note", TypeRef.Scalar("string")),
        )

        val owners = properties.values.map { it.owner }.distinct()
        val namedInByTag = properties.getValue("byTag").type.named()
        val namedInPrice = properties.getValue("price").type.named()
        assertThat(properties.getValue("note").nullable).isTrue()
        assertThat(properties.getValue("id").nullable).isFalse()
        assertThat(owners).containsExactly("Item")
        assertThat(namedInByTag.map { it.name }).containsExactly("Tag")
        assertThat(namedInPrice).isEmpty()

        val tag = ir.type("Tag") as TypeIr.Value
        assertThat(tag.wraps).isEqualTo(TypeRef.Scalar("string"))
        assertThat(tag.properties).isEmpty()

        val size = ir.type(sizeRef) as TypeIr.Enum
        assertThat(size.members).containsExactly("small", "large")
        assertThat(size.properties).isEmpty()

        val choice = ir.type("Choice") as TypeIr.Union
        assertThat(choice.variants).containsExactly(entry("tag", tagRef))
        assertThat(choice.discriminator).isEqualTo("kind")
        assertThat(choice.properties).isEmpty()

        val kinds = ir.types.values.map { it.kind }
        assertThat(kinds).containsExactly(TypeKind.VALUE, TypeKind.ENUM, TypeKind.ENTITY, TypeKind.UNION)
        assertThat(
            ir.types.values
                .filterIsInstance<TypeIr.Value>()
                .map { it.name },
        ).containsExactly("Tag")
    }

    @Test
    fun `a projection property is the property its source path ends in`() {
        // given
        val yaml =
            """
            types:
              Address: {kind: value, properties: {city: {type: string}}}
              Item:
                kind: entity
                identity: [id]
                properties:
                  id: {type: uuid}
                  price: {type: 'decimal(8,2)'}
                  address: {type: Address}
                  addresses: {type: 'list<Address>'}
              Cat: {kind: entity, identity: [id], properties: {id: {type: uuid}, meow: {type: string}}}
              Dog: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
              Animal: {kind: union, discriminator: kind, variants: {cat: Cat, dog: Dog, tag: Address}}
              Summary:
                kind: projection
                source: Item
                properties: {id: id, priceOf: price, city: address.city, cities: addresses.city}
              Row: {kind: projection, source: Summary, properties: [city]}
              AnimalRow: {kind: projection, source: Animal, properties: [id]}
            """

        // when
        val ir = build(yaml)

        // then
        val summary = ir.type("Summary") as TypeIr.Projection
        val city = summary.properties.getValue("city")
        val priceOf = summary.properties.getValue("priceOf")
        assertThat(summary.source).isEqualTo(TypeRef.Named("Item", TypeKind.ENTITY))
        assertThat(summary.paths).containsEntry("city", "address.city")
        assertThat(summary.properties.keys).containsExactly("id", "priceOf", "city", "cities")
        assertThat(priceOf.name).isEqualTo("price")
        assertThat(priceOf.owner).isEqualTo("Item")
        assertThat(city.owner).isEqualTo("Address")
        assertThat(city.type).isEqualTo(TypeRef.Scalar("string"))
        assertThat(summary.properties.getValue("cities").owner).isEqualTo("Address")

        val row = ir.type("Row") as TypeIr.Projection
        assertThat(row.properties.getValue("city")).isEqualTo(city)

        val animal = ir.type("Animal") as TypeIr.Union
        val animalRow = ir.type("AnimalRow") as TypeIr.Projection
        assertThat(animal.properties.keys).containsExactly("id")
        assertThat(animalRow.properties.getValue("id")).isEqualTo(animal.properties.getValue("id"))
        assertThat(animalRow.properties.getValue("id").owner).isEqualTo("Cat")
    }

    @Test
    fun `a shape property names the property of its source type, or none`() {
        // given
        val yaml =
            """
            types:
              Item: {kind: entity, identity: [id], properties: {id: {type: uuid}, name: {type: string}}}
              Summary: {kind: projection, source: Item, properties: {title: name}}
              Cat: {kind: entity, identity: [id], properties: {id: {type: uuid}}}
              Pet: {kind: union, discriminator: kind, variants: {cat: Cat}}
              Size: {kind: value, properties: {width: {type: int32}}}
            shapes:
              Rename:
                source: Item
                properties:
                  name: {role: caller}
                  reason: {role: caller}
                  nested: {role: caller, shape: Rename}
              Retitle: {source: Summary, properties: {title: {role: caller}}}
              PetRef: {source: Pet, properties: {id: {role: caller}}}
              Resize: {source: Size, properties: {width: {role: caller}, depth: {role: caller}}}
            """

        // when
        val ir = build(yaml)

        // then
        val rename = ir.shape("Rename")
        val name = rename.properties.getValue("name")
        val reason = rename.properties.getValue("reason")
        val nested = rename.properties.getValue("nested")
        assertThat(rename.source).isEqualTo(TypeRef.Named("Item", TypeKind.ENTITY))
        assertThat(rename.properties.keys).containsExactly("name", "reason", "nested")
        assertThat(name.source?.name).isEqualTo("name")
        assertThat(reason.source).isNull()
        assertThat(reason.shape).isNull()
        assertThat(nested.shape).isEqualTo("Rename")

        val title = ir.shape("Retitle").properties.getValue("title")
        assertThat(title.source?.name).isEqualTo("name")
        assertThat(title.source?.owner).isEqualTo("Item")

        val petId = ir.shape("PetRef").properties.getValue("id")
        assertThat(petId.source?.owner).isEqualTo("Cat")

        val resize = ir.shape("Resize").properties
        assertThat(resize.getValue("width").source?.owner).isEqualTo("Size")
        assertThat(resize.getValue("depth").source).isNull()
    }
}
