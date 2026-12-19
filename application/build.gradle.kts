plugins {
    id("sepaledger.kotlin-conventions")
    `java-test-fixtures`
}

// Use cases and the ports they need. Depends on the domain only; the adapters live in the infrastructure modules.
// The test fixtures hold in-memory adapters for the use-case tests.
dependencies {
    api(project(":domain"))

    testFixturesApi(testFixtures(project(":domain")))
    testFixturesImplementation(libs.kotest.assertions.core)
    // The repository contract tests live in the fixtures, so that every adapter runs the same tests.
    testFixturesImplementation(platform(libs.junit.bom))
    testFixturesImplementation(libs.junit.jupiter)

    testImplementation(testFixtures(project(":domain")))
}
