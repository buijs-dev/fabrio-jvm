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
package dev.buijs.fabrio.codegen

import dev.buijs.fabrio.codegen.domain.DomainEmitter
import dev.buijs.fabrio.codegen.domain.DomainPass
import dev.buijs.fabrio.codegen.domain.DomainSupportCheck
import dev.buijs.fabrio.codegen.domain.UnionTypeCheck
import dev.buijs.fabrio.codegen.mapping.MapperEmitter
import dev.buijs.fabrio.codegen.mapping.MapperPass
import dev.buijs.fabrio.codegen.mapping.MappingSupportCheck
import dev.buijs.fabrio.codegen.mapping.MappingsEmitter
import dev.buijs.fabrio.codegen.mapping.PropertyConstantsEmitter
import dev.buijs.fabrio.codegen.mapping.PropertyConstantsPass
import dev.buijs.fabrio.codegen.mapping.WireNameCheck
import dev.buijs.fabrio.codegen.pipeline.CapabilityCheck
import dev.buijs.fabrio.codegen.pipeline.FabrioOptions
import dev.buijs.fabrio.codegen.pipeline.OptionsCheck
import dev.buijs.fabrio.codegen.pipeline.Pipeline

/**
 * Returns the pipeline with the checks, passes and emitters of Fabrio, each with the [options] that it needs.
 *
 * Each slice adds the checks and passes of its profile, and the emitters of its files. See `docs/architecture.md`.
 */
fun Pipeline.Companion.fabrio(options: FabrioOptions): Pipeline {
    val passes = listOf(DomainPass(options), PropertyConstantsPass(options), MapperPass(options))
    val capabilities = passes.flatMap { it.capabilities }.toSet()
    return Pipeline(
        checks =
            listOf(
                // A reference linked or created (L1.7) would map as one of its forms only (scenario S72).
                CapabilityCheck(
                    options,
                    setOf("mapping"),
                    capabilities,
                    setOf("lifecycle.reference-or-create"),
                ),
                OptionsCheck(options),
                WireNameCheck(options),
                MappingSupportCheck(options),
                UnionTypeCheck(options),
                DomainSupportCheck(options),
            ),
        passes = passes,
        emitters = listOf(DomainEmitter, PropertyConstantsEmitter, MapperEmitter, MappingsEmitter),
    )
}
