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

package dev.buijs.fabrio.codegen.pipeline

import dev.buijs.fabrio.codegen.fabrio
import dev.buijs.fabrio.codegen.frontend.ContractFrontend
import dev.buijs.fabrio.codegen.frontend.ContractLoadException
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.reference.Reference
import dev.buijs.rialto.core.contract.api.ContractValidator
import dev.buijs.rialto.core.diagnostics.api.Code
import dev.buijs.rialto.core.diagnostics.api.Diagnostic
import dev.buijs.rialto.core.diagnostics.api.Location
import dev.buijs.rialto.core.diagnostics.api.Outcome
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.sources.api.RemoteMode
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Tests the whole pipeline on the backend test contract of rialto-spec, with passes and emitters of the test. */
class PipelineTest {
    private val contract = Reference.root.resolve("inputs/contracts/valid/backend.yaml")

    private val ir: ContractIr by lazy { ContractFrontend.load(contract) }

    private val options = FabrioOptions(api = ApiOptions("com.example.api", "com.example.api.model"))

    /** The names of the properties of each entity. */
    private val entityProperties = ContributionKey.of<Map<String, List<String>>>("test.entity-properties")

    private val entityPass =
        pass("test.entities", setOf("domain.entity")) { ir, contributions ->
            val properties =
                ir.types.values.filterIsInstance<TypeIr.Entity>().associate {
                    it.name to
                        it.properties.keys.toList()
                }

            contributions.put(entityProperties, properties)
        }

    /** Writes one file for each entity in reverse order, to show that the pipeline sorts them. */
    private val entityEmitter =
        emitter("test.entity-files") { contributions ->
            val entities = contributions.getValue(entityProperties)
            val files = entities.map { (entity, properties) -> GeneratedFile("domain/$entity.txt", properties.text()) }
            files.reversed()
        }

    @Test
    fun `a contract runs through the frontend, the passes and the emitters`() {
        // given
        val pipeline = Pipeline(passes = listOf(entityPass), emitters = listOf(entityEmitter))

        // when
        val result = pipeline.run(contract)

        // then
        assertThat(result.files.map { it.path }).containsExactly("domain/Order.txt")
        assertThat(result.files.single().content).isEqualTo("id\nstatus\ntotal\nnote\n")
        assertThat(result.contributions[entityProperties]).containsKey("Order")
        assertThat(result.rejected).isFalse()
        assertThat(result.diagnostics).isEmpty()
        assertThat(result.warnings).isEmpty()
    }

    @Test
    fun `the same contract gives the same files`() {
        // given
        val pipeline = Pipeline(passes = listOf(entityPass), emitters = listOf(entityEmitter))

        // when
        val first = pipeline.run(contract).files
        val second = pipeline.run(contract).files

        // then
        assertThat(first).isEqualTo(second)
    }

    @Test
    fun `the capabilities are those of the passes, sorted`() {
        // given
        val passes = listOf(entityPass, pass("test.other", setOf("b.cap", "a.cap")))

        // expect
        assertThat(Pipeline(passes = passes).capabilities).containsExactly("a.cap", "b.cap", "domain.entity")
        assertThat(Pipeline.fabrio(options).capabilities).containsExactly(
            "domain.entity",
            "domain.projection",
            "domain.relationship",
            "domain.union",
            "domain.value-object",
            "mapping.collection",
            "mapping.collection.set",
            "mapping.converter.external",
            "mapping.custom",
            "mapping.direction.reverse",
            "mapping.enum",
            "mapping.nested",
            "mapping.partial",
            "mapping.union",
            "mapping.wrapper",
        )
    }

    @Test
    fun `a contribution has one writer`() {
        // given
        val second = pass("test.second") { ir, contributions -> entityPass.contribute(ir, contributions) }
        val pipeline = Pipeline(passes = listOf(entityPass, second))

        // expect
        assertThatThrownBy { pipeline.run(ir) }
            .hasMessage("Pass 'test.second' writes 'test.entity-properties', which pass 'test.entities' already wrote")
    }

    @Test
    fun `passes run in the order given, each reading what the passes before it wrote`() {
        // given
        val order = mutableListOf<String>()
        val first = ContributionKey.of<String>("test.first")
        val second = ContributionKey.of<String>("test.second")
        val writing =
            pass("test.write") { _, contributions ->
                order += "test.write"
                contributions.put(first, "1")
            }

        val reading =
            pass("test.read") { _, contributions ->
                order += "test.read"
                contributions.put(second, contributions.getValue(first) + "2")
            }

        // when
        val result = Pipeline(passes = listOf(writing, reading)).run(ir)

        // then
        assertThat(order).containsExactly("test.write", "test.read")
        assertThat(result.contributions[second]).isEqualTo("12")
        assertThat(result.files).isEmpty()
    }

    @Test
    fun `a pass that reads what no earlier pass wrote fails`() {
        // given
        val missing = ContributionKey.of<String>("test.missing")
        val reading = pass("test.read") { _, contributions -> contributions.getValue(missing) }

        // expect
        assertThatThrownBy { Pipeline(passes = listOf(reading)).run(ir) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("No pass contributed 'test.missing'")
    }

    @Test
    fun `emitters run after every pass and their files come out sorted by path`() {
        // given
        val events = mutableListOf<String>()
        val first = pass("test.pass") { _, _ -> events += "test.pass" }

        fun emitter(
            name: String,
            vararg paths: String,
        ) = emitter(name) { _ ->
            events += name
            paths.map { GeneratedFile(it, name) }
        }

        val emitters = listOf(emitter("test.z", "z/b.kt", "a/z.kt"), emitter("test.a", "m.kt", "a/a.kt"))
        val pipeline = Pipeline(passes = listOf(first), emitters = emitters)

        // when
        val result = pipeline.run(ir)

        // then
        val contents = result.files.associate { it.path to it.content }
        assertThat(events).containsExactly("test.pass", "test.z", "test.a")
        assertThat(result.files.map { it.path }).containsExactly("a/a.kt", "a/z.kt", "m.kt", "z/b.kt")
        assertThat(contents).containsEntry("a/z.kt", "test.z").containsEntry("m.kt", "test.a")
        assertThat(pipeline.passes).containsExactly(first)
        assertThat(pipeline.emitters).hasSize(2)
    }

    @Test
    fun `two emitters cannot write the same file`() {
        // given
        val twin = emitter("test.twin") { contributions -> entityEmitter.emit(ir, contributions) }
        val pipeline = Pipeline(passes = listOf(entityPass), emitters = listOf(entityEmitter, twin))

        // expect
        assertThatThrownBy { pipeline.run(ir) }
            .hasMessage("Emitters 'test.entity-files' and 'test.twin' both write domain/Order.txt")
    }

    @Test
    fun `one emitter cannot write a path twice`() {
        // given
        val twice = emitter("test.twice") { _ -> listOf(GeneratedFile("a.kt", "1"), GeneratedFile("a.kt", "2")) }

        // expect
        assertThatThrownBy { Pipeline(emitters = listOf(twice)).run(ir) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Emitters 'test.twice' and 'test.twice' both write a.kt")
    }

    @TestFactory
    fun `passes, emitters and checks have unique names`(): List<DynamicTest> =
        listOf<Pair<String, () -> Pipeline>>(
            "Two passes are named 'test.entities'" to { Pipeline(passes = listOf(entityPass, entityPass)) },
            "Two emitters are named 'test.entity-files'" to
                { Pipeline(emitters = listOf(entityEmitter, entityEmitter)) },
            "Two checks are named 'test.twice'" to
                { Pipeline(checks = listOf(check("test.twice"), check("test.twice"))) },
        ).map { (message, create) ->
            dynamicTest(message) {
                assertThatThrownBy { create() }
                    .isInstanceOf(IllegalStateException::class.java)
                    .hasMessage(message)
            }
        }

    @Test
    fun `Fabrio's pipeline runs the passes and emitters of the profiles so far`() {
        // given
        val fabrio = Pipeline.fabrio(options)

        // when
        val result = fabrio.run(contract)

        // then
        assertThat(
            fabrio.checks.map { it.name },
        ).containsExactly(
            "pipeline.capabilities",
            "options",
            "mapping.names",
            "mapping.support",
            "domain.union-type",
            "domain.support",
        )
        assertThat(fabrio.passes.map { it.name })
            .containsExactly("domain.types", "mapping.property-constants", "mapping.mappers")
        assertThat(fabrio.emitters.map { it.name })
            .containsExactly("domain.types", "mapping.property-constants", "mapping.mappers", "mapping.mappings")
        assertThat(result.files.map { it.path }).contains("com/example/api/model/properties/OrderProperties.kt")
        assertThat(result.diagnostics).isEmpty()
    }

    @Test
    fun `a pass that rejects the contract stops the run before later passes and the emitters`() {
        // given
        val ran = mutableListOf<String>()
        val rejecting =
            pass("test.reject") { _, contributions ->
                ran += "test.reject"
                contributions.report(Severity.WARNING, "TEST-1", "a warning", "")
                contributions.report(Severity.ERROR, "TEST-2", "not generated", "/types/Order")
            }

        val later =
            pass("test.later") { _, contributions ->
                contributions.getValue(entityProperties)
                ran += "test.later"
            }

        val emitter = emitter("test.emitter") { _ -> listOf<GeneratedFile>().also { ran += "test.emitter" } }

        // when
        val result = Pipeline(passes = listOf(rejecting, later), emitters = listOf(emitter)).run(ir)

        // then
        val (warning, error) = result.diagnostics
        assertThat(ran).containsExactly("test.reject")
        assertThat(result.rejected).isTrue()
        assertThat(result.files).isEmpty()
        assertThat(warning.severity).isEqualTo(Severity.WARNING)
        assertThat(error.toString()).startsWith("TEST-2 not generated (backend.yaml:")
        assertThat(error.location).isEqualTo(ir.locate("/types/Order"))
        assertThat(error.reporter).isEqualTo("test.reject")
    }

    @Test
    fun `every check runs, and a rejected contract comes back with all their errors and no pass runs`() {
        // given
        val ran = mutableListOf<String>()
        val errors = rejecting("test.errors", "TEST-1")
        val storage = rejecting("test.storage", "TEST-2")
        val pass = pass("test.pass") { _, _ -> ran += "test.pass" }
        val emitter =
            emitter("test.emitter") { _ ->
                ran += "test.emitter"
                emptyList()
            }

        val pipeline = Pipeline(checks = listOf(errors, storage), passes = listOf(pass), emitters = listOf(emitter))

        // when
        val result = pipeline.run(ir)

        // then
        assertThat(result.rejected).isTrue()
        assertThat(result.diagnostics.map { it.id }).containsExactly("TEST-1", "TEST-2")
        assertThat(result.diagnostics.map { it.reporter }).containsExactly("test.errors", "test.storage")
        assertThat(ran).isEmpty()
        assertThat(result.files).isEmpty()
    }

    @Test
    fun `a check that warns does not stop the passes`() {
        // given
        val warning = check("test.warn") { _, reporter -> reporter.report(Severity.WARNING, "TEST-1", "a warning", "") }
        val pipeline = Pipeline(checks = listOf(warning), passes = listOf(entityPass), emitters = listOf(entityEmitter))

        // when
        val result = pipeline.run(ir)

        // then
        assertThat(result.rejected).isFalse()
        assertThat(result.diagnostics.map { it.id }).containsExactly("TEST-1")
        assertThat(result.files).hasSize(1)
    }

    @Test
    fun `a finding is located in the fragment that declares its element`() {
        // given
        val fragments = Reference.cases.single { it.name == "contract-fragments" }.contract
        val reporting =
            pass("test.report") { _, contributions ->
                contributions.report(Severity.WARNING, "TEST-1", "a warning", "/types/Thing/properties/size")
            }

        // when
        val result = Pipeline(passes = listOf(reporting)).run(fragments)

        // then
        val location = result.diagnostics.single().location
        assertThat(location.file).isEqualTo(fragments.resolveSibling("parts/thing.rialto.yaml"))
        assertThat(location.line).isEqualTo(8)
        assertThat(location.pointer).isEqualTo("/types/Thing/properties/size")
    }

    @Test
    fun `a warning of a pass does not stop the run`() {
        // given
        val warning =
            pass("test.warn") { ir, contributions ->
                entityPass.contribute(ir, contributions)
                contributions.report(Severity.WARNING, "TEST-1", "a warning", "")
            }

        // when
        val result = Pipeline(passes = listOf(warning), emitters = listOf(entityEmitter)).run(ir)

        // then
        assertThat(result.rejected).isFalse()
        assertThat(result.diagnostics.map { it.id }).containsExactly("TEST-1")
        assertThat(result.files).hasSize(1)
    }

    @Test
    fun `a rejected run has no files`() {
        // given
        val error = GenerationDiagnostic(Severity.ERROR, "TEST-2", "not generated", Location(contract), "test.pass")
        val files = listOf(GeneratedFile("a.kt", ""))
        val store = ContributionStore(ir.document)

        // expect
        assertThatThrownBy { PipelineResult(files, store, emptyList(), listOf(error)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("A rejected run has no files")
    }

    @Test
    fun `the warnings of validation come with the result`() {
        // given
        val warning = Diagnostic(Severity.WARNING, Code.SCHEMA, "a warning", Location(contract))
        val valid = (ContractValidator.validate(contract, RemoteMode.OFFLINE) as Outcome.Ok).value

        // when
        val warned = ContractFrontend.build(valid.contract, valid.document, valid.sources, listOf(warning))

        // then
        assertThat(warned.warnings).containsExactly(warning)
        assertThat(Pipeline.fabrio(options).run(warned).warnings).containsExactly(warning)
    }

    @Test
    fun `an invalid contract stops the run before any pass`() {
        // given
        var ran = false
        val pipeline = Pipeline(passes = listOf(pass("test.pass") { _, _ -> ran = true }))

        // expect
        assertThatThrownBy { pipeline.run(contract.resolveSibling("missing.yaml")) }
            .isInstanceOf(ContractLoadException::class.java)
        assertThat(ran).isFalse()
    }

    private fun List<String>.text(): String = joinToString("\n", postfix = "\n")

    private fun pass(
        name: String,
        capabilities: Set<String> = emptySet(),
        body: (ContractIr, ContributionWriter) -> Unit = { _, _ -> },
    ): Pass =
        object : Pass {
            override val name = name
            override val capabilities = capabilities

            override fun contribute(
                ir: ContractIr,
                contributions: ContributionWriter,
            ) = body(ir, contributions)
        }

    private fun check(
        name: String,
        body: (ContractIr, Reporter) -> Unit = { _, _ -> },
    ): Check =
        object : Check {
            override val name = name

            override fun check(
                ir: ContractIr,
                reporter: Reporter,
            ) = body(ir, reporter)
        }

    private fun rejecting(
        name: String,
        id: String,
    ): Check = check(name) { _, reporter -> reporter.report(Severity.ERROR, id, "not generated", "") }

    private fun emitter(
        name: String,
        body: (Contributions) -> List<GeneratedFile>,
    ): Emitter =
        object : Emitter {
            override val name = name

            override fun emit(
                ir: ContractIr,
                contributions: Contributions,
            ) = body(contributions)
        }
}
