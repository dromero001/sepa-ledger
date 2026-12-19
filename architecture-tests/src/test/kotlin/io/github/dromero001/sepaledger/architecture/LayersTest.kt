package io.github.dromero001.sepaledger.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.architecture.KoArchitectureCreator.assertArchitecture
import com.lemonappdev.konsist.api.architecture.Layer
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.jupiter.api.Test

/**
 * The dependency rules of the hexagonal architecture (ADR 1 and ADR 9). The Gradle modules already stop a module from
 * using one it does not declare; these tests state the rules themselves, including the ones a module declaration
 * cannot express, such as which JDK packages the domain may use.
 */
class LayersTest {
    private val root = "io.github.dromero001.sepaledger"

    @Test
    fun `dependencies point inwards, towards the domain`() {
        Konsist.scopeFromProduction().assertArchitecture {
            val domain = Layer("Domain", "$root.domain..")
            val application = Layer("Application", "$root.application..")
            val persistence = Layer("Persistence adapter", "$root.infrastructure.persistence..")
            val iso20022 = Layer("ISO 20022 adapter", "$root.infrastructure.iso20022..")
            val app = Layer("Desktop app", "$root.app..")

            domain.dependsOnNothing()
            application.dependsOn(domain)
            persistence.dependsOn(application, domain)
            iso20022.dependsOn(application, domain)
            app.dependsOn(application, domain, persistence, iso20022)
        }
    }

    @Test
    fun `the domain uses nothing but the Kotlin standard library and the JDK's numbers, time and identifiers`() {
        val allowed = listOf("$root.domain.", "kotlin.", "java.math.", "java.time.")
        val allowedClasses = setOf("java.util.UUID", "java.util.Currency")

        Konsist.scopeFromProduction("domain").files.assertTrue { file ->
            file.imports.all { import -> allowed.any { import.name.startsWith(it) } || import.name in allowedClasses }
        }
    }

    @Test
    fun `the application uses only the domain, the standard library and the JDK, never a framework`() {
        val allowed =
            listOf("$root.domain.", "$root.application.", "kotlin.", "java.math.", "java.time.", "java.nio.file.")
        val allowedClasses = setOf("java.util.UUID", "java.util.Currency")

        Konsist.scopeFromProduction("application").files.assertTrue { file ->
            file.imports.all { import -> allowed.any { import.name.startsWith(it) } || import.name in allowedClasses }
        }
    }

    @Test
    fun `the adapters do not know each other`() {
        Konsist.scopeFromProduction("infrastructure/persistence").files.assertTrue { file ->
            file.imports.none {
                it.name.startsWith(
                    "$root.infrastructure.iso20022.",
                ) || it.name.startsWith("$root.app.")
            }
        }
        Konsist.scopeFromProduction("infrastructure/iso20022").files.assertTrue { file ->
            file.imports.none {
                it.name.startsWith("$root.infrastructure.persistence.") ||
                    it.name.startsWith("$root.app.")
            }
        }
    }

    @Test
    fun `only the composition root of the app wires the adapters`() {
        val wiring = "$root.app.wiring"
        val wiresAdapters =
            Konsist
                .scopeFromProduction()
                .files
                .filter { file -> file.imports.any { it.name.startsWith("$root.infrastructure.") } }
                .filterNot { it.packagee?.name?.startsWith("$root.infrastructure.") == true }

        wiresAdapters.assertTrue { it.packagee?.name == wiring }
    }
}
