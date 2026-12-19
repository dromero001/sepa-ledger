plugins {
    id("sepaledger.kotlin-conventions")
}

// Writes payment batches as ISO 20022 pain.001.001.09 files, validated against the official schema.
// Uses only the JDK's XML APIs (StAX and javax.xml.validation).
dependencies {
    api(project(":application"))

    testImplementation(testFixtures(project(":application")))
}
