plugins {
    `kotlin-dsl`
}

dependencies {
    // The Kotlin DSL of fabrio-api; the build applies the Kotlin plugin itself, through dev.buijs.conventions.
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
}
