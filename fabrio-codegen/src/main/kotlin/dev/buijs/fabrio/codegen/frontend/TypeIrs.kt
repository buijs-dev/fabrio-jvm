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
import dev.buijs.rialto.core.model.api.Property
import dev.buijs.rialto.core.model.api.TypeDecl

/** Returns every type of the contract, by name. */
internal fun ContractResolver.types(): Map<String, TypeIr> =
    contract.types.mapValues { (name, type) -> type(name, type) }

/**
 * Returns every shape of the contract, by name.
 *
 * Each property has the property of its source type in [types], when that type has one.
 */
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
 * Returns the property [name] of the type [owner], as the validation of rialto-core reads it.
 *
 * For a projection this is the property at the end of its path. For a union it is the identity property that its
 * variants share.
 *
 * [open] has the projection properties whose path is being followed, in the form `Type.property`. A path that leads
 * back to itself therefore ends.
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
    } ?: throw unresolved("no property '$name' on '$owner'")

/**
 * Returns the identity properties that every entity variant of [union] has with the same type.
 *
 * They are the properties as the first entity variant declares them. A variant that is no entity does not count, as in
 * the validation of rialto-core.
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
                // An identity names properties of its entity (D2.2).
                property in entity.identity && entity.properties.getValue(property).type == declaration.type
            }
        }

    return properties(owner, shared)
}

/**
 * Returns the property at the end of the dotted [path] from [owner], such as `destination.city`.
 *
 * The path goes through named types and through the elements of collections.
 */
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
            ?: throw unresolved("'$path' steps into '${property.name}', which has no properties")

    return propertyAt(next.name, path.substringAfter('.'), open)
}
