package io.github.dromero001.sepaledger.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.ext.list.withNameEndingWith
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.jupiter.api.Test

/** The naming and structure conventions the code follows, so that a reader can rely on them. */
class ConventionsTest {
    private val root = "io.github.dromero001.sepaledger"
    private val production = Konsist.scopeFromProduction()

    @Test
    fun `use cases live in the application, take a CommandExecutor and have one public execute function`() {
        production.classes().withNameEndingWith("UseCase").assertTrue { useCase ->
            useCase.resideInPackage("$root.application") &&
                useCase.primaryConstructor?.parameters?.any { it.type.name == "CommandExecutor" } == true &&
                useCase.functions().filter { it.hasPublicOrDefaultModifier }.map { it.name } == listOf("execute")
        }
    }

    @Test
    fun `queries live in the application, read in a transaction and are not audited`() {
        production.classes().withNameEndingWith("Query").assertTrue { query ->
            val parameters =
                query.primaryConstructor
                    ?.parameters
                    .orEmpty()
                    .map { it.type.name }
            query.resideInPackage("$root.application") &&
                "TransactionRunner" in parameters &&
                "CommandExecutor" !in parameters &&
                query.functions().filter { it.hasPublicOrDefaultModifier }.map { it.name } == listOf("execute")
        }
    }

    @Test
    fun `ports are interfaces in the application's port package`() {
        Konsist
            .scopeFromPackage("$root.application.port..", "application", "main")
            .classesAndInterfacesAndObjects()
            .filter { declaration -> declaration.name.endsWith("Repository") || declaration.name in portNames }
            .assertTrue { it.resideInPackage("$root.application.port") }
        Konsist.scopeFromPackage("$root.application.port..", "application", "main").classes().assertTrue {
            it.hasDataModifier || it.hasEnumModifier
        }
    }

    @Test
    fun `the SQLite adapters are named after SQLite and implement a port`() {
        Konsist
            .scopeFromProduction(
                "infrastructure/persistence",
            ).classes()
            .withNameEndingWith("Repository", "AuditLog")
            .assertTrue {
                it.name.startsWith("Sqlite") && it.hasParentWithName(it.name.removePrefix("Sqlite"))
            }
    }

    @Test
    fun `the language model adapters are named after the API they speak and implement the port`() {
        Konsist
            .scopeFromProduction("infrastructure/assistant")
            .classes()
            .filter { it.hasPublicOrDefaultModifier }
            .withNameEndingWith("Model")
            .assertTrue { it.hasParentWithName("LanguageModel") }
    }

    @Test
    fun `business rule errors are sealed types or data objects named after what went wrong`() {
        production.interfaces().withNameEndingWith("Error").assertTrue { error ->
            error.hasSealedModifier || error.name == "DomainError"
        }
    }

    @Test
    fun `view models hold no UI framework and no adapter, so they can be tested as plain objects`() {
        production.classes().withNameEndingWith("ViewModel").assertTrue { viewModel ->
            viewModel.resideInPackage("$root.app.ui..") &&
                viewModel.containingFile.imports.none {
                    it.name.startsWith("androidx.") || it.name.startsWith("$root.infrastructure.")
                }
        }
    }

    @Test
    fun `money is never a floating-point number`() {
        production.properties().assertFalse { property ->
            property.type?.name in setOf("Double", "Float") && property.resideInPackage("$root..")
        }
    }

    private companion object {
        val portNames =
            setOf(
                "AssistantSettingsSource",
                "AssistantSettingsStore",
                "LanguageModel",
                "AuditLog",
                "BankStatementReader",
                "CurrentUser",
                "IdGenerator",
                "PaymentFileRenderer",
                "PaymentFileWriter",
                "ReportWriter",
                "TransactionRunner",
            )
    }
}
