package io.github.dromero001.sepaledger.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.architecture.KoArchitectureCreator.assertArchitecture
import com.lemonappdev.konsist.api.architecture.Layer
import com.lemonappdev.konsist.api.verify.assertTrue
import io.kotest.matchers.shouldBe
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
        val domain = Layer("Domain", "$root.domain..")
        val application = Layer("Application", "$root.application..")
        val persistence = Layer("Persistence adapter", "$root.infrastructure.persistence..")
        val iso20022 = Layer("ISO 20022 adapter", "$root.infrastructure.iso20022..")
        val assistant = Layer("Assistant adapter", "$root.infrastructure.assistant..")
        val mcp = Layer("MCP server adapter", "$root.mcp..")
        val app = Layer("Desktop app", "$root.app..")
        val allowed =
            mapOf(
                domain to emptySet(),
                application to setOf(domain),
                persistence to setOf(application, domain),
                iso20022 to setOf(application, domain),
                assistant to setOf(application, domain),
                mcp to setOf(application, domain),
                app to setOf(application, domain, persistence, iso20022, assistant, mcp),
            )

        // Konsist's dependsOn only declares what a layer may use; it does not forbid the rest (checked on a planted
        // import of the MCP server in the persistence adapter, which passed). So every other layer is forbidden
        // explicitly with doesNotDependOn.
        Konsist.scopeFromProduction().assertArchitecture {
            allowed.forEach { (layer, uses) ->
                val forbidden = allowed.keys - uses - layer
                if (uses.isEmpty()) {
                    layer.dependsOnNothing()
                } else {
                    layer.dependsOn(uses)
                    if (forbidden.isNotEmpty()) layer.doesNotDependOn(forbidden)
                }
            }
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
        val adapters = listOf("persistence", "iso20022", "assistant")
        adapters.forEach { adapter ->
            val others = adapters.filter { it != adapter }.map { "$root.infrastructure.$it." } + "$root.app."
            Konsist.scopeFromProduction("infrastructure/$adapter").files.assertTrue { file ->
                file.imports.none { import -> others.any { import.name.startsWith(it) } }
            }
        }
    }

    @Test
    fun `the MCP server, a driving adapter, knows the application and no other adapter`() {
        val others = listOf("$root.infrastructure.", "$root.app.")

        Konsist.scopeFromProduction("mcp-server").files.assertTrue { file ->
            file.imports.none { import -> others.any { import.name.startsWith(it) } }
        }
    }

    @Test
    fun `the MCP server uses the official MCP SDK, kotlinx and the JDK, and nothing else`() {
        val allowed =
            listOf(
                "$root.domain.",
                "$root.application.",
                "$root.mcp.",
                "kotlin.",
                "kotlinx.",
                "io.modelcontextprotocol.kotlin.sdk.",
                "java.",
            )

        Konsist.scopeFromProduction("mcp-server").files.assertTrue { file ->
            file.imports.all { import -> allowed.any { import.name.startsWith(it) } }
        }
    }

    @Test
    fun `the MCP server reaches no command that moves money, only the one that creates drafts`() {
        val commands =
            Konsist
                .scopeFromProduction("mcp-server")
                .files
                .flatMap { file -> file.imports.map { it.name } }
                .filter { it.startsWith("$root.application.") && it.endsWith("UseCase") }
                .toSet()

        commands shouldBe setOf("$root.application.CreateTransferUseCase")
    }

    @Test
    fun `the language model adapters use the JDK's HTTP client and plain JSON, never a vendor SDK`() {
        val allowed =
            listOf(
                "$root.domain.",
                "$root.application.",
                "$root.infrastructure.assistant.",
                "kotlin.",
                "kotlinx.serialization.",
                "java.",
            )

        Konsist.scopeFromProduction("infrastructure/assistant").files.assertTrue { file ->
            file.imports.all { import -> allowed.any { import.name.startsWith(it) } }
        }
    }

    @Test
    fun `only the composition root of the app wires the adapters`() {
        val wiring = "$root.app.wiring"
        val adapters = listOf("$root.infrastructure.", "$root.mcp.")
        val wiresAdapters =
            Konsist
                .scopeFromProduction()
                .files
                .filter { file -> file.imports.any { import -> adapters.any { import.name.startsWith(it) } } }
                .filterNot { file -> adapters.any { file.packagee?.name?.startsWith(it.removeSuffix(".")) == true } }

        wiresAdapters.assertTrue { it.packagee?.name == wiring }
    }
}
