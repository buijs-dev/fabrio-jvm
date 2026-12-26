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

import dev.buijs.fabrio.codegen.ir.AuthIr

/** Returns the auth of the contract with the security scheme of every scope and API key, or `null` without auth. */
internal fun ContractResolver.auth(): AuthIr? =
    contract.auth?.let { auth ->
        AuthIr(
            declaration = auth,
            scopeSchemes = auth.scopes.mapValues { (_, scope) -> document(scope.scheme) },
            apiKeySchemes = auth.apiKeys.mapValues { (_, key) -> document(key.scheme) },
        )
    }
