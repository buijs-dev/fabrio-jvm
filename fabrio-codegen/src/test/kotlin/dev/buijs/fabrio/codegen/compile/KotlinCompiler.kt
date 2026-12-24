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
package dev.buijs.fabrio.codegen.compile

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.walk

/**
 * Runs the Kotlin compiler with the class path of the tests, which has `fabrio-foundation` and the jakarta APIs.
 *
 * The runtime modules of later slices are [stubs], which only declare what the generated code calls.
 */
object KotlinCompiler {
    private const val STUBS = "/compile/stubs"

    /**
     * Returns the sources that stand in for the runtime modules of later slices.
     *
     * They are in `src/test/resources/compile/stubs`.
     */
    fun stubs(): List<Path> {
        val stubs = Path.of(requireNotNull(javaClass.getResource(STUBS)).toURI())
        return stubs.walk().filter { it.isRegularFile() }.toList()
    }

    /** Compiles [sources] into [classes] and returns the errors, which are none when the sources compile. */
    fun compile(
        sources: List<Path>,
        classes: Path,
    ): List<String> {
        val errors = mutableListOf<String>()
        val collector =
            object : MessageCollector {
                override fun clear() = errors.clear()

                override fun hasErrors(): Boolean = errors.isNotEmpty()

                override fun report(
                    severity: CompilerMessageSeverity,
                    message: String,
                    location: CompilerMessageSourceLocation?,
                ) {
                    if (severity.isError) {
                        val at = location?.let { "${Path.of(it.path).fileName}:${it.line}: " }.orEmpty()
                        errors += at + message
                    }
                }
            }

        val arguments =
            K2JVMCompilerArguments().apply {
                freeArgs = sources.map { it.toString() }
                destination = classes.toString()
                classpath = System.getProperty("java.class.path")
                noStdlib = true
                noReflect = true
                jvmTarget = "25"
                moduleName = "compiled"
            }

        val exitCode = K2JVMCompiler().exec(collector, Services.EMPTY, arguments)
        return if (exitCode == ExitCode.OK) errors else errors.ifEmpty { listOf("The compiler ended with $exitCode") }
    }
}
