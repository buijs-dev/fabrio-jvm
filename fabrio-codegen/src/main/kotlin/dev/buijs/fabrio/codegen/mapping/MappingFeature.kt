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

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.pipeline.CapabilityCheck
import dev.buijs.fabrio.codegen.pipeline.Feature

/** Returns the feature that generates the mappers between the wire models and the domain classes. */
internal fun mappingFeature(options: FabrioOptions): Feature {
    val passes = listOf(PropertyConstantsPass(options), MapperPass(options))
    val capabilities =
        CapabilityCheck(
            options = options,
            profile = "mapping",
            capabilities = passes.flatMap { it.capabilities }.toSet(),
            // A reference linked or created (L1.7) would map as one of its forms only (scenario S72).
            unsupported = setOf("lifecycle.reference-or-create"),
        )

    return Feature(
        checks = listOf(capabilities, WireNameCheck(options), MappingSupportCheck(options)),
        passes = passes,
        emitters = listOf(PropertyConstantsEmitter, MapperEmitter, MappingsEmitter),
    )
}
