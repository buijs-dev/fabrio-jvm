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
package dev.buijs.fabrio.codegen.api

/**
 * One generated file, whose [content] is written as UTF-8.
 *
 * [path] is relative to the output root on every platform, with `/` as separator. It has no leading `/`, no drive such
 * as `C:`, no `\` and no NUL.
 */
public data class GeneratedFile(
    public val path: String,
    public val content: String,
) {
    init {
        require(isRelative(path)) {
            "Not a relative path with '/': '$path'"
        }

        require(path.split('/').none { it in NOT_SEGMENTS }) {
            "Not a normalized path: '$path'"
        }
    }

    /** The content as it is written to the file. */
    public val bytes: ByteArray
        get() = content.toByteArray(Charsets.UTF_8)

    override fun toString(): String = path

    private companion object {
        val DRIVE = Regex("^[A-Za-z]:")

        /** The characters that no path may have, which are the separator of Windows and NUL. */
        const val FORBIDDEN = "\\\u0000"

        /** The segments that a normalized path does not have, which are an empty segment (`a//b`), `.` and `..`. */
        val NOT_SEGMENTS = setOf("", ".", "..")

        fun isRelative(path: String): Boolean =
            when {
                path.isEmpty() -> false
                path.startsWith('/') -> false
                DRIVE.containsMatchIn(path) -> false
                else -> path.none { it in FORBIDDEN }
            }
    }
}
