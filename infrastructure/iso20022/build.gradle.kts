plugins {
    id("sepaledger.kotlin-conventions")
    `java-test-fixtures`
}

// Writes payment batches as ISO 20022 pain.001.001.09 files and reads camt.053.001.08 bank statements, each validated
// against its official schema. Uses only the JDK's XML APIs (StAX, DOM and javax.xml.validation). The test fixtures
// build camt.053 documents for the tests of this module and of the app.
dependencies {
    api(project(":application"))

    testImplementation(testFixtures(project(":application")))
}
