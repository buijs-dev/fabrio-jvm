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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The auth of the IR, built in `AuthIrs.kt`. */
class AuthIrsTest : FrontendFixture() {
    @Test
    fun `auth resolves the security scheme of every scope and API key`() {
        // given
        val yaml =
            """
            auth:
              providers: {main: {issuer: https://auth.example.invalid}}
              scopes: {read: {scheme: api#/components/securitySchemes/oauth}}
              apiKeys: {partner: {scheme: api#/components/securitySchemes/key, lookup: lookupKey}}
            """

        // when
        val auth = requireNotNull(build(yaml).auth)

        // then
        val read = auth.scopeSchemes.getValue("read").element
        val partner = auth.apiKeySchemes.getValue("partner").element
        assertThat(read.path("type").asString()).isEqualTo("oauth2")
        assertThat(partner.path("type").asString()).isEqualTo("apiKey")
    }
}
