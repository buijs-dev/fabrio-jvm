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
package dev.buijs.fabrio.codegen.emit

// The qualified names of the Fabrio runtime that the generated code uses. A package of the runtime is only named here.

private const val ENTITY = "dev.buijs.fabrio.entity.core.api"
private const val MAPPING = "dev.buijs.fabrio.mapping"
private const val WIRE = "dev.buijs.fabrio.http.wire"

/** The package of the constraints, which has the classes `Constraint` and `NumberConstraint`. */
internal const val VALIDATION = "dev.buijs.fabrio.validation.api"

internal const val CONSTRAINTS = "$VALIDATION.Constraints"
internal const val FIELD_ERROR = "$VALIDATION.FieldError"
internal const val VALIDATION_EXCEPTION = "$VALIDATION.ValidationException"

internal const val CONVERTERS = "$MAPPING.Converters"
internal const val REQUIRE_MAPPED = "$MAPPING.requireMapped"
internal const val REQUIRE_DISTINCT = "$MAPPING.requireDistinct"
internal const val REQUIRE_DISTINCT_KEYS = "$MAPPING.requireDistinctKeys"
internal const val MAPPING_EXCEPTION = "$MAPPING.MappingException"

/** The runtime class of a field of a patch, which tells an absent property from a null one. */
internal const val PATCH_FIELD = "$ENTITY.PatchField"

/** The runtime class of a wire property that tells an absent property from a null one. */
internal const val PRESENCE = "$WIRE.Presence"

/** The functions of [PRESENCE] for a wire property that does not take null. */
internal const val PRESENCE_NON_NULL = "$PRESENCE.NonNull"
