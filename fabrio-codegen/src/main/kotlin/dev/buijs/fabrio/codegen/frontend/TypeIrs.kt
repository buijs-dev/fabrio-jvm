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

import dev.buijs.fabrio.codegen.ir.PropertyIr
import dev.buijs.fabrio.codegen.ir.ShapeIr
import dev.buijs.fabrio.codegen.ir.ShapePropertyIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.rialto.core.model.Property
import dev.buijs.rialto.core.model.TypeDecl

/** Every type of the contract, by name. */
internal fun ContractResolver.types(): Map<String, TypeIr> =
    contract.types.mapValues { (name, type) -> type(name, type) }

/** Every shape of the contract, by name; each property names the property of its source type in [types], or none. */
internal fun ContractResolver.shapes(types: Map<String, TypeIr>): Map<String, ShapeIr> =
    contract.shapes.mapValues { (name, shape) ->
        val source = named(shape.source)
        val sourceProperties = types.getValue(source.name).properties
        val properties =
            shape.properties.mapValues { (property, declaration) ->
                ShapePropertyIr(property, declaration, sourceProperties[property])
            }

        ShapeIr(name, shape, source, properties)
    }

private fun ContractResolver.type(
    name: String,
    type: TypeDecl,
): TypeIr =
    when (type) {
        is TypeDecl.Entity -> {
            TypeIr.Entity(name, type, properties(name, type.properties))
        }
        is TypeDecl.Value -> {
            TypeIr.Value(name, type, properties(name, type.properties), type.wraps?.let(::typeRef))
        }
        is TypeDecl.Enum -> {
            TypeIr.Enum(name, type)
        }
        is TypeDecl.Union -> {
            val variants = type.variants.mapValues { (_, variant) -> named(variant) }
            TypeIr.Union(name, type, variants, sharedIdentity(type))
        }
        is TypeDecl.Projection -> {
            val properties = type.paths.keys.associateWith { property -> propertyOf(name, property, emptySet()) }
            TypeIr.Projection(name, type, named(type.source), properties)
        }
    }

private fun ContractResolver.properties(
    owner: String,
    properties: Map<String, Property>,
): Map<String, PropertyIr> = properties.mapValues { (name, property) -> property(owner, name, property) }

private fun ContractResolver.property(
    owner: String,
    name: String,
    property: Property,
): PropertyIr = PropertyIr(name, owner, property, typeRef(property.type))

/**
 * The property [name] of the type [owner], as rialto-core's validation reads it: for a projection the property
 * its path ends in, for a union the identity property its variants share. [open] holds the projection properties
 * whose path is being followed (`Type.property`), so a path that leads back to itself ends.
 */
private fun ContractResolver.propertyOf(
    owner: String,
    name: String,
    open: Set<String>,
): PropertyIr =
    when (val type = contract.types[owner]) {
        is TypeDecl.Entity -> {
            type.properties[name]?.let { property(owner, name, it) }
        }
        is TypeDecl.Value -> {
            type.properties[name]?.let { property(owner, name, it) }
        }
        is TypeDecl.Union -> {
            sharedIdentity(type)[name]
        }
        is TypeDecl.Projection -> {
            val key = "$owner.$name"
            type.paths[name]
                ?.takeIf { key !in open }
                ?.let { path -> propertyAt(type.source, path, open + key) }
        }
        else -> {
            null
        }
    } ?: unresolved("no property '$name' on '$owner'")

/**
 * The identity properties that every entity variant of [union] has, with the same type, as the first entity
 * variant declares them; variants that are no entity are left out, as rialto-core's validation does.
 */
private fun ContractResolver.sharedIdentity(union: TypeDecl.Union): Map<String, PropertyIr> {
    val entities =
        union.variants.values.mapNotNull { variant ->
            val entity = contract.types[variant] as? TypeDecl.Entity
            entity?.let { variant to it }
        }

    val (owner, first) = entities.firstOrNull() ?: return emptyMap()
    val shared =
        first.properties.filter { (property, declaration) ->
            entities.all { (_, entity) ->
                property in entity.identity && entity.properties[property]?.type == declaration.type
            }
        }

    return properties(owner, shared)
}

/** The property the dotted [path] (`destination.city`) ends in, from [owner], through named types and elements. */
private fun ContractResolver.propertyAt(
    owner: String,
    path: String,
    open: Set<String>,
): PropertyIr {
    val property = propertyOf(owner, path.substringBefore('.'), open)
    if ('.' !in path) {
        return property
    }

    val element =
        when (val type = property.type) {
            is TypeRef.ListOf -> type.element
            is TypeRef.SetOf -> type.element
            else -> type
        }

    val next =
        element as? TypeRef.Named
            ?: unresolved("'$path' steps into '${property.name}', which has no properties")

    return propertyAt(next.name, path.substringAfter('.'), open)
}
