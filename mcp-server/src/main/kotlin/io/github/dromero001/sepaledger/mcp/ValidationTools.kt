package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.success
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The tools that check an IBAN or a BIC with the domain's own parsers; they read nothing from the ledger. */
internal object ValidationTools {
    val all: List<LedgerTool> get() = listOf(validateIban(), validateBic())

    private fun validateIban() =
        LedgerTool(
            name = "validate_iban",
            title = "Validate an IBAN",
            description =
                "Checks an IBAN (ISO 13616) with the application's own rules: a SEPA country, the length of that " +
                    "country and the MOD 97-10 check digits. Spaces and lower case are accepted. Answers valid: " +
                    "false with the problem when it is not valid; it does not say whether the account exists.",
            parameters = listOf(Parameter("iban", ParameterType.TEXT, "The IBAN to check", true)),
        ) {
            success(
                when (val iban = Iban.parse(text("iban"))) {
                    is Outcome.Failure -> {
                        invalid(iban.error)
                    }

                    is Outcome.Success -> {
                        buildJsonObject {
                            put("valid", true)
                            put("iban", iban.value.value)
                            put("formatted", iban.value.formatted())
                            put("country_code", iban.value.countryCode)
                            put("in_eea", iban.value.isInEea)
                        }
                    }
                },
            )
        }

    private fun validateBic() =
        LedgerTool(
            name = "validate_bic",
            title = "Validate a BIC",
            description =
                "Checks the format of a BIC (ISO 9362): 8 or 11 characters, a known country. Answers valid: false " +
                    "with the problem when it is not valid; it does not say whether the bank exists.",
            parameters = listOf(Parameter("bic", ParameterType.TEXT, "The BIC to check", true)),
        ) {
            success(
                when (val bic = Bic.parse(text("bic"))) {
                    is Outcome.Failure -> {
                        invalid(bic.error)
                    }

                    is Outcome.Success -> {
                        buildJsonObject {
                            put("valid", true)
                            put("bic", bic.value.value)
                            put("institution_code", bic.value.institutionCode)
                            put("country_code", bic.value.countryCode)
                            put("location_code", bic.value.locationCode)
                            bic.value.branchCode?.let { put("branch_code", it) }
                        }
                    }
                },
            )
        }

    private fun invalid(problem: DomainError) =
        buildJsonObject {
            put("valid", false)
            put("problem", problem.message)
        }
}
