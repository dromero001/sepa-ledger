import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("sepaledger.compose-conventions")
}

// The desktop application: Compose Multiplatform Desktop UI, view models, and the wiring of the real adapters.
// It is the only module that knows every other one.

/** The Compose Desktop artifact with the Skia binaries for the machine that runs the build. */
val composeDesktopForThisMachine: String =
    run {
        val os = System.getProperty("os.name").lowercase()
        val system =
            when {
                os.startsWith("windows") -> "windows"
                os.startsWith("mac") -> "macos"
                else -> "linux"
            }
        val arm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
        "org.jetbrains.compose.desktop:desktop-jvm-$system-${if (arm) "arm64" else "x64"}:" +
            libs.versions.compose.multiplatform
                .get()
    }

dependencies {
    implementation(project(":application"))
    implementation(project(":infrastructure:persistence"))
    implementation(project(":infrastructure:iso20022"))
    implementation(project(":infrastructure:assistant"))
    implementation(project(":mcp-server"))

    implementation(composeDesktopForThisMachine)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.kotlinx.coroutines.swing)

    testImplementation(testFixtures(project(":application")))
    testImplementation(testFixtures(project(":domain")))
    testImplementation(testFixtures(project(":mcp-server")))
    testImplementation(testFixtures(project(":infrastructure:iso20022")))
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.compose.ui.test)
}

compose.desktop {
    application {
        mainClass = "io.github.dromero001.sepaledger.app.MainKt"
        // SQLite's JDBC driver loads its native library; Java 25 asks for that to be allowed explicitly.
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED")

        // Installers built by jpackage: run `./gradlew packageDistributionForCurrentOS` on each operating system.
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "SEPA Ledger"
            packageVersion = project.version.toString()
            description = "Double-entry ledger and SEPA credit transfers (ISO 20022 pain.001)"
            vendor = "David Romero"
            copyright = "Copyright 2026 David Romero"
            // The JDK modules the application needs: those suggestRuntimeModules reports, and java.naming for Flyway.
            modules("java.instrument", "java.naming", "java.sql", "jdk.unsupported")

            val icons = layout.projectDirectory.dir("packaging/icons")
            windows {
                iconFile = icons.file("sepa-ledger.ico")
                menuGroup = "SEPA Ledger"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // Fixed for ever, so that each new version upgrades the installed one instead of sitting beside it.
                upgradeUuid = "5f0b6e2a-3c7d-4b8e-9a51-2d6f0c4e8b17"
            }
            macOS {
                iconFile = icons.file("sepa-ledger.icns")
                bundleID = "io.github.dromero001.sepaledger"
            }
            linux {
                iconFile = icons.file("sepa-ledger.png")
                packageName = "sepa-ledger"
                menuGroup = "Office;Finance"
                shortcut = true
            }
        }
    }
}

detekt {
    config.from(rootProject.file("config/detekt/detekt-compose.yml"))
}

// Rendering tasks: they run tagged tests that draw with the real composables and write the files that are committed.

tasks.withType<Test>().configureEach {
    // The UI tests render off screen, so they run on build servers without a display.
    systemProperty("java.awt.headless", "true")
}

tasks.test {
    useJUnitPlatform { excludeTags("icons", "screenshots") }
}

val renderIcons by tasks.registering(Test::class) {
    description = "Draws the application icon into src/main/resources and packaging/icons (png, ico, icns)."
    group = "documentation"
    testClassesDirs =
        sourceSets.test
            .get()
            .output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("icons") }
    systemProperty(
        "icons.dir",
        layout.projectDirectory
            .dir("packaging/icons")
            .asFile.absolutePath,
    )
    systemProperty(
        "resources.dir",
        layout.projectDirectory
            .dir("src/main/resources")
            .asFile.absolutePath,
    )
    outputs.upToDateWhen { false }
}

val renderScreenshots by tasks.registering(Test::class) {
    description = "Renders the README screenshots, light and dark, into docs/screenshots."
    group = "documentation"
    testClassesDirs =
        sourceSets.test
            .get()
            .output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("screenshots") }
    systemProperty(
        "screenshots.dir",
        rootProject.layout.projectDirectory
            .dir("docs/screenshots")
            .asFile.absolutePath,
    )
    outputs.upToDateWhen { false }
}

// The UI module has its own coverage rule. Its view models and wiring are tested like the core, and the screens through
// Compose UI tests of the main flows, but a composable has many small branches (optional texts, colours per status)
// that a flow does not walk through; 90% leaves room for those without letting whole screens go untested. The entry
// point and the Swing file dialogs need a real display and a person to answer them, so they are left out.
kover {
    currentProject {
        // The rendering tasks draw files; they are not tests, so they neither count for coverage nor run with check.
        instrumentation {
            disabledForTestTasks.addAll("renderIcons", "renderScreenshots")
        }
    }
    reports {
        filters {
            excludes {
                classes(
                    "io.github.dromero001.sepaledger.app.MainKt*",
                    "io.github.dromero001.sepaledger.app.ui.SwingFileDialogs",
                )
            }
        }
        verify {
            rule("Line coverage of the desktop UI module") {
                minBound(90)
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.koverVerify)
}
