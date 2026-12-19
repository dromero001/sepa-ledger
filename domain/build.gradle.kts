plugins {
    id("sepaledger.kotlin-conventions")
    `java-test-fixtures`
}

// The domain is pure Kotlin: no dependencies besides the standard library.
// Its test fixtures (assertion helpers and sample values) are shared with the other modules' tests.
dependencies {
    testFixturesImplementation(libs.kotest.assertions.core)
    testFixturesImplementation(libs.kotest.property)
    testFixturesImplementation(libs.kotlinx.coroutines.core)
}
