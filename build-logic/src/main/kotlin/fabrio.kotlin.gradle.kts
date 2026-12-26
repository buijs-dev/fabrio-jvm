import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_25
        javaParameters = true
        // Kotlin reads the nullability annotations of Java libraries as strictly as its own types.
        freeCompilerArgs.set(
            listOf("-Xjsr305=strict"),
        )
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    // A test JUnit cannot run, such as an expression-bodied `fun x() = runBlocking { … }` whose
    // last expression is not Unit, is a discovery issue: fail on it instead of skipping the test.
    systemProperty("junit.platform.discovery.issue.severity.critical", "WARNING")
    jvmArgs(
        "-XX:+EnableDynamicAgentLoading",
        "-Xshare:off",
        "--add-opens=java.base/java.lang.invoke=ALL-UNNAMED",
    )
}
