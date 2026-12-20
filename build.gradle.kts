plugins {
    base
    alias(libs.plugins.kover)
}

// Coverage of all the modules together: each module's tests also count for the code of the modules it uses.
dependencies {
    kover(project(":domain"))
    kover(project(":application"))
    kover(project(":infrastructure:persistence"))
    kover(project(":infrastructure:iso20022"))
    kover(project(":infrastructure:assistant"))
    kover(project(":mcp-server"))
}

kover {
    reports {
        verify {
            rule("Line coverage of the whole project") {
                minBound(95)
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.koverVerify)
}
