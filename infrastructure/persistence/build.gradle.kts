plugins {
    id("sepaledger.kotlin-conventions")
}

// SQLite adapters for the application's repository and transaction ports, with Flyway migrations.
dependencies {
    api(project(":application"))
    implementation(libs.flyway.core)
    implementation(libs.sqlite.jdbc)

    testImplementation(testFixtures(project(":application")))
}
