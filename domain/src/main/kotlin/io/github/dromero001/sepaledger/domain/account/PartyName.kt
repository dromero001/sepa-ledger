package io.github.dromero001.sepaledger.domain.account

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.sepa.TextError
import io.github.dromero001.sepaledger.domain.sepa.sepaText

/** The name of an account holder, as it travels in a SEPA message (Debtor or Creditor name). */
@ConsistentCopyVisibility
data class PartyName private constructor(
    val value: String,
) {
    override fun toString(): String = value

    /**
     * Whether both names name the same company, as far as a name can say: the same words once case, punctuation and
     * the legal forms at the end (SL, SARL, GmbH, Ltd...) are set aside. Any other difference counts.
     */
    fun isSameCompanyAs(other: PartyName): Boolean = companyWords() == other.companyWords()

    private fun companyWords(): List<String> {
        val words =
            value
                .uppercase()
                .replace(".", "")
                .split(nonWord)
                .filter { it.isNotEmpty() }
                .toMutableList()
        while (words.size > 1 && words.last() in legalForms) words.removeAt(words.lastIndex)
        return words
    }

    companion object {
        /** ISO 20022 allows 140 characters, but the SEPA rulebook limits names to 70. */
        const val MAX_LENGTH = 70

        private val nonWord = Regex("[^A-Z0-9]+")

        /** Legal forms of companies in SEPA countries, without their dots (S.L. is SL), as they end a name. */
        private val legalForms =
            setOf(
                // Spain, Portugal, France, Belgium, Luxembourg
                "SL",
                "SLU",
                "SLL",
                "SA",
                "SAU",
                "LDA",
                "SARL",
                "SAS",
                "SASU",
                "SNC",
                "EURL",
                "SCS",
                "SPRL",
                "SRL",
                // Germany, Austria, Switzerland, the Netherlands
                "GMBH",
                "AG",
                "KG",
                "OHG",
                "UG",
                "CO",
                "BV",
                "NV",
                "VOF",
                // Italy, the Nordic countries, central Europe
                "SPA",
                "SAPA",
                "SNC",
                "OY",
                "OYJ",
                "AB",
                "AS",
                "ASA",
                "APS",
                "SE",
                "SRO",
                "KFT",
                "ZRT",
                "SPZOO",
                // The United Kingdom and Ireland, and the forms used for American companies
                "LTD",
                "LIMITED",
                "PLC",
                "LLP",
                "LLC",
                "INC",
                "CORP",
            )

        fun parse(text: String): Outcome<TextError, PartyName> = sepaText("Name", text, MAX_LENGTH).map(::PartyName)
    }
}
